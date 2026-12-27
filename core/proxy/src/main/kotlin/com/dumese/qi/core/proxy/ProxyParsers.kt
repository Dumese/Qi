package com.dumese.qi.core.proxy

import com.dumese.qi.core.model.ProxyDomainPolicy
import com.dumese.qi.core.model.ProxyMode
import com.dumese.qi.core.model.ProxyNode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.yaml.snakeyaml.Yaml
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Base64

object ProxyShareLinkParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun parseSubscription(raw: String): List<ProxyNode> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()

        // 1. sing-box JSON
        if (trimmed.startsWith("{")) {
            return parseSingBoxJson(trimmed)
        }

        // 2. Clash YAML
        if (trimmed.contains("proxies:")) {
            val fromYaml = parseClashYaml(trimmed)
            if (fromYaml.isNotEmpty()) return fromYaml
        }

        // 3. Raw or Base64-encoded share links
        val directLinks = parseShareLinksText(trimmed)
        if (directLinks.isNotEmpty()) return directLinks

        val decoded = decodeBase64Flexible(trimmed) ?: return emptyList()
        return parseShareLinksText(decoded)
    }

    fun parseShareLinksText(text: String): List<ProxyNode> {
        return text.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapNotNull { parseSingleLink(it) }
    }

    fun parseSingleLink(link: String): ProxyNode? {
        val scheme = link.substringBefore("://", "").lowercase()
        return when (scheme) {
            "ss" -> parseShadowsocks(link)
            "vmess" -> parseVmess(link)
            "vless" -> parseVless(link)
            "trojan" -> parseTrojan(link)
            "hy2", "hysteria2" -> parseHysteria2(link)
            "tuic" -> parseTuic(link)
            "socks", "socks5" -> parseSocks(link)
            "http", "https" -> parseHttp(link)
            else -> null
        }
    }

    private fun parseShadowsocks(link: String): ProxyNode? {
        val withoutScheme = link.removePrefix("ss://").removePrefix("SS://")
        val tag = withoutScheme.substringAfter('#', "").let(::urlDecode)
        val body = withoutScheme.substringBefore('#')
        val userAndHost = if (body.contains('@')) {
            val userPart = body.substringBefore('@').let { decodeBase64Flexible(it) ?: it }
            val hostPart = body.substringAfter('@')
            "$userPart@$hostPart"
        } else {
            decodeBase64Flexible(body) ?: return null
        }
        val methodPass = userAndHost.substringBefore('@')
        val serverPort = userAndHost.substringAfter('@').substringBefore('/')
        val method = methodPass.substringBefore(':')
        val password = methodPass.substringAfter(':')
        val server = serverPort.substringBeforeLast(':')
        val port = serverPort.substringAfterLast(':').toIntOrNull() ?: return null
        val name = tag.ifBlank { "$server:$port" }
        val outbound = buildJsonObject {
            put("type", "shadowsocks")
            put("tag", name)
            put("server", server)
            put("server_port", port)
            put("method", method)
            put("password", password)
        }
        return ProxyNode(name = name, protocol = "SS", outboundJson = outbound.toString())
    }

    private fun parseVmess(link: String): ProxyNode? {
        val decoded = decodeBase64Flexible(link.removePrefix("vmess://")) ?: return null
        val obj = runCatching { json.parseToJsonElement(decoded).jsonObject }.getOrNull() ?: return null
        val server = obj["add"]?.jsonPrimitive?.contentOrNull ?: return null
        val port = obj["port"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: return null
        val uuid = obj["id"]?.jsonPrimitive?.contentOrNull ?: return null
        val name = obj["ps"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "$server:$port"
        val tls = obj["tls"]?.jsonPrimitive?.contentOrNull == "tls"
        val outbound = buildJsonObject {
            put("type", "vmess")
            put("tag", name)
            put("server", server)
            put("server_port", port)
            put("uuid", uuid)
            put("alter_id", obj["aid"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0)
            put("security", obj["scy"]?.jsonPrimitive?.contentOrNull ?: "auto")
            if (tls) {
                put("tls", buildJsonObject {
                    put("enabled", true)
                    obj["sni"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let {
                        put("server_name", it)
                    }
                })
            }
        }
        return ProxyNode(name = name, protocol = "VMess", outboundJson = outbound.toString())
    }

    private fun parseVless(link: String): ProxyNode? {
        val uri = runCatching { URI(link) }.getOrNull() ?: return null
        val server = uri.host ?: return null
        val port = uri.port.takeIf { it > 0 } ?: 443
        val uuid = uri.userInfo ?: return null
        val params = parseQueryParams(uri.rawQuery)
        val name = uri.fragment?.let(::urlDecode)?.ifBlank { "$server:$port" } ?: "$server:$port"
        val security = params["security"].orEmpty().lowercase()
        val fp = params["fp"].orEmpty().trim()
        val outbound = buildJsonObject {
            put("type", "vless")
            put("tag", name)
            put("server", server)
            put("server_port", port)
            put("uuid", uuid)
            params["flow"]?.takeIf { it.isNotBlank() }?.let { put("flow", it) }
            if (security == "tls" || security == "reality") {
                put("tls", buildJsonObject {
                    put("enabled", true)
                    params["sni"]?.takeIf { it.isNotBlank() }?.let { put("server_name", it) }
                    if (isTruthyParam(params["insecure"])) put("insecure", true)
                    // sing-box 要求 reality 客户端必须启用 uTLS，缺少 fp 时默认使用 chrome
                    if (security == "reality" || fp.isNotEmpty()) {
                        put("utls", buildJsonObject {
                            put("enabled", true)
                            put("fingerprint", fp.ifEmpty { "chrome" })
                        })
                    }
                    if (security == "reality") {
                        put("reality", buildJsonObject {
                            put("enabled", true)
                            params["pbk"]?.let { put("public_key", it) }
                            params["sid"]?.let { put("short_id", it) }
                        })
                    }
                })
            }
            buildTransportJson(params)?.let { put("transport", it) }
        }
        return ProxyNode(name = name, protocol = "VLESS", outboundJson = outbound.toString())
    }

    private fun parseTrojan(link: String): ProxyNode? {
        val uri = runCatching { URI(link) }.getOrNull() ?: return null
        val server = uri.host ?: return null
        val port = uri.port.takeIf { it > 0 } ?: 443
        val password = uri.userInfo ?: return null
        val params = parseQueryParams(uri.rawQuery)
        val name = uri.fragment?.let(::urlDecode)?.ifBlank { "$server:$port" } ?: "$server:$port"
        val outbound = buildJsonObject {
            put("type", "trojan")
            put("tag", name)
            put("server", server)
            put("server_port", port)
            put("password", password)
            put("tls", buildJsonObject {
                put("enabled", true)
                params["sni"]?.takeIf { it.isNotBlank() }?.let { put("server_name", it) }
            })
        }
        return ProxyNode(name = name, protocol = "Trojan", outboundJson = outbound.toString())
    }

    private fun parseHysteria2(link: String): ProxyNode? {
        val normalized = link.replaceFirst(Regex("^hy2://", RegexOption.IGNORE_CASE), "hysteria2://")
        val uri = runCatching { URI(normalized) }.getOrNull() ?: return null
        val server = uri.host ?: return null
        val port = uri.port.takeIf { it > 0 } ?: 443
        val password = uri.userInfo ?: return null
        val params = parseQueryParams(uri.rawQuery)
        val name = uri.fragment?.let(::urlDecode)?.ifBlank { "$server:$port" } ?: "$server:$port"
        val pinSha256 = normalizePinSha256(params["pinsha256"])
        val outbound = buildJsonObject {
            put("type", "hysteria2")
            put("tag", name)
            put("server", server)
            put("server_port", port)
            put("password", password)
            put("tls", buildJsonObject {
                put("enabled", true)
                params["sni"]?.takeIf { it.isNotBlank() }?.let { put("server_name", it) }
                if (isTruthyParam(params["insecure"])) put("insecure", true)
                // 记录 pinSHA256 供配置生成阶段按用户显式开关决定是否放行自签证书，传给 sing-box 前会被剥离
                if (pinSha256 != null) put(PIN_SHA256_META_KEY, pinSha256)
            })
        }
        return ProxyNode(name = name, protocol = "Hysteria2", outboundJson = outbound.toString())
    }

    private fun parseTuic(link: String): ProxyNode? {
        val uri = runCatching { URI(link) }.getOrNull() ?: return null
        val server = uri.host ?: return null
        val port = uri.port.takeIf { it > 0 } ?: 443
        val userInfo = uri.userInfo ?: return null
        val uuid = userInfo.substringBefore(':')
        val password = userInfo.substringAfter(':', "")
        val params = parseQueryParams(uri.rawQuery)
        val name = uri.fragment?.let(::urlDecode)?.ifBlank { "$server:$port" } ?: "$server:$port"
        val outbound = buildJsonObject {
            put("type", "tuic")
            put("tag", name)
            put("server", server)
            put("server_port", port)
            put("uuid", uuid)
            put("password", password)
            params["congestion_control"]?.let { put("congestion_control", it) }
            put("tls", buildJsonObject {
                put("enabled", true)
                params["sni"]?.takeIf { it.isNotBlank() }?.let { put("server_name", it) }
            })
        }
        return ProxyNode(name = name, protocol = "TUIC", outboundJson = outbound.toString())
    }

    private fun parseSocks(link: String): ProxyNode? {
        val uri = runCatching { URI(link) }.getOrNull() ?: return null
        val server = uri.host ?: return null
        val port = uri.port.takeIf { it > 0 } ?: 1080
        val name = uri.fragment?.let(::urlDecode)?.ifBlank { "$server:$port" } ?: "$server:$port"
        val (username, password) = parseCredentials(uri.rawUserInfo)
        val outbound = buildJsonObject {
            put("type", "socks")
            put("tag", name)
            put("server", server)
            put("server_port", port)
            username?.takeIf { it.isNotBlank() }?.let { put("username", it) }
            password?.takeIf { it.isNotBlank() }?.let { put("password", it) }
        }
        return ProxyNode(name = name, protocol = "SOCKS5", outboundJson = outbound.toString())
    }

    private fun parseHttp(link: String): ProxyNode? {
        val uri = runCatching { URI(link) }.getOrNull() ?: return null
        val server = uri.host ?: return null
        val isTls = uri.scheme.equals("https", ignoreCase = true)
        val port = uri.port.takeIf { it > 0 } ?: if (isTls) 443 else 80
        val name = uri.fragment?.let(::urlDecode)?.ifBlank { "$server:$port" } ?: "$server:$port"
        val (username, password) = parseCredentials(uri.rawUserInfo)
        val outbound = buildJsonObject {
            put("type", "http")
            put("tag", name)
            put("server", server)
            put("server_port", port)
            username?.takeIf { it.isNotBlank() }?.let { put("username", it) }
            password?.takeIf { it.isNotBlank() }?.let { put("password", it) }
            if (isTls) put("tls", buildJsonObject { put("enabled", true) })
        }
        return ProxyNode(name = name, protocol = if (isTls) "HTTPS" else "HTTP", outboundJson = outbound.toString())
    }

    private fun parseSingBoxJson(raw: String): List<ProxyNode> {
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return emptyList()
        val outbounds = root["outbounds"]?.jsonArray ?: return emptyList()
        val ignoredTypes = setOf("direct", "block", "dns", "selector", "urltest")
        return outbounds.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val type = obj["type"]?.jsonPrimitive?.contentOrNull?.lowercase() ?: return@mapNotNull null
            if (type in ignoredTypes) return@mapNotNull null
            val tag = obj["tag"]?.jsonPrimitive?.contentOrNull ?: "$type-node"
            ProxyNode(name = tag, protocol = type.uppercase(), outboundJson = obj.toString())
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseClashYaml(raw: String): List<ProxyNode> {
        val root = runCatching { Yaml().load<Map<String, Any?>>(raw) }.getOrNull() ?: return emptyList()
        val proxies = root["proxies"] as? List<Map<String, Any?>> ?: return emptyList()
        return proxies.mapNotNull { p ->
            val type = (p["type"] as? String)?.lowercase() ?: return@mapNotNull null
            val name = (p["name"] as? String)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val server = (p["server"] as? String) ?: return@mapNotNull null
            val port = (p["port"] as? Number)?.toInt() ?: return@mapNotNull null
            val outbound = buildJsonObject {
                put("type", if (type == "ss") "shadowsocks" else type)
                put("tag", name)
                put("server", server)
                put("server_port", port)
                (p["password"] as? String)?.let { put("password", it) }
                (p["uuid"] as? String)?.let { put("uuid", it) }
                (p["cipher"] as? String)?.let { put("method", it) }
            }
            ProxyNode(name = name, protocol = type.uppercase(), outboundJson = outbound.toString())
        }
    }

    private fun buildTransportJson(params: Map<String, String>): JsonObject? {
        return when (params["type"]?.lowercase()) {
            "ws" -> buildJsonObject {
                put("type", "ws")
                params["path"]?.takeIf { it.isNotBlank() }?.let { put("path", it) }
                params["host"]?.takeIf { it.isNotBlank() }?.let { host ->
                    put("headers", buildJsonObject { put("Host", host) })
                }
            }
            "grpc" -> buildJsonObject {
                put("type", "grpc")
                params["servicename"]?.takeIf { it.isNotBlank() }?.let { put("service_name", it) }
            }
            else -> null
        }
    }

    private fun isTruthyParam(value: String?): Boolean {
        val v = value?.trim()?.lowercase() ?: return false
        return v == "1" || v == "true"
    }

    /** 检查节点配置中是否携带 Hysteria2 pinSHA256 证书指纹元数据。 */
    fun hasPinSha256(outboundJson: String): Boolean {
        val obj = runCatching { json.parseToJsonElement(outboundJson).jsonObject }.getOrNull() ?: return false
        val tls = obj["tls"] as? JsonObject ?: return false
        return !tls[PIN_SHA256_META_KEY]?.jsonPrimitive?.contentOrNull.isNullOrBlank()
    }

    internal const val PIN_SHA256_META_KEY = "qi_pin_sha256"

    private fun normalizePinSha256(raw: String?): String? {
        val cleaned = raw?.replace(":", "")?.replace(" ", "")?.trim()?.lowercase() ?: return null
        return cleaned.takeIf { it.length == 64 && it.all { ch -> ch in '0'..'9' || ch in 'a'..'f' } }
    }

    /** 判断节点名称是否为机场订阅附带的流量/到期提示占位节点。 */
    fun isInfoPlaceholderNode(name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return false
        return INFO_NODE_REGEX.containsMatchIn(trimmed)
    }

    private val INFO_NODE_REGEX = Regex(
        "(剩余流量|套餐到期|到期时间|过期时间|距离下次重置|下次重置|官网|最新网址|备用网址|\\b(traffic|expire|reset|website)\\b)",
        RegexOption.IGNORE_CASE,
    )

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        return rawQuery.split('&').mapNotNull { pair ->
            val k = pair.substringBefore('=').takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val v = pair.substringAfter('=', "")
            k.lowercase() to urlDecode(v)
        }.toMap()
    }

    private fun parseCredentials(rawUserInfo: String?): Pair<String?, String?> {
        if (rawUserInfo.isNullOrBlank()) return null to null
        val separator = rawUserInfo.indexOf(':')
        return if (separator < 0) {
            urlDecode(rawUserInfo).takeIf { it.isNotEmpty() } to null
        } else {
            urlDecode(rawUserInfo.substring(0, separator)).takeIf { it.isNotEmpty() } to
                urlDecode(rawUserInfo.substring(separator + 1))
        }
    }

    fun rewriteOutboundTag(outboundJson: String, newTag: String): String {
        val tag = newTag.trim()
        if (tag.isEmpty()) return outboundJson
        return runCatching {
            val obj = json.parseToJsonElement(outboundJson).jsonObject
            JsonObject(obj + ("tag" to JsonPrimitive(tag))).toString()
        }.getOrDefault(outboundJson)
    }

    private fun urlDecode(s: String): String = runCatching {
        URLDecoder.decode(s, StandardCharsets.UTF_8.name())
    }.getOrDefault(s)

    private fun decodeBase64Flexible(input: String): String? {
        val clean = input.trim().replace("\n", "").replace("\r", "")
            .replace('-', '+').replace('_', '/')
        val padded = when (clean.length % 4) {
            2 -> "$clean=="
            3 -> "$clean="
            else -> clean
        }
        return runCatching {
            String(Base64.getDecoder().decode(padded), StandardCharsets.UTF_8)
        }.getOrNull()
    }
}

object SingBoxConfigGenerator {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }
    private val reservedTags = setOf("proxy", "auto", "direct", "block", "dns", "dns-out")

    fun generate(
        nodes: List<ProxyNode>,
        mode: ProxyMode,
        inboundPort: Int,
        username: String = "",
        password: String = "",
        preferredNodeTag: String? = null,
        allowPinSha256Insecure: Boolean = false,
        domainRules: Map<String, ProxyDomainPolicy> = emptyMap(),
    ): String {
        val usedTags = reservedTags.toMutableSet()
        val validNodes = nodes.mapNotNull { node ->
            val outbound = runCatching {
                json.parseToJsonElement(node.outboundJson).jsonObject
            }.getOrNull() ?: return@mapNotNull null
            if (outbound["type"]?.jsonPrimitive?.contentOrNull.isNullOrBlank()) {
                return@mapNotNull null
            }
            val baseTag = node.name.trim().take(120).ifBlank {
                "node-${node.id}".takeIf { node.id > 0L } ?: "node"
            }
            val tag = allocateTag(baseTag, usedTags)
            Triple(node, outbound, tag)
        }
        val nodeTags = validNodes.map { it.third }
        val preferred = preferredNodeTag?.let { wanted ->
            validNodes.firstOrNull { it.first.name == wanted }?.third
                ?: validNodes.firstOrNull { it.third == wanted }?.third
        }?.takeIf { it in nodeTags }
        val nodeOutbounds = validNodes.map { (_, outbound, tag) ->
            sanitizeOutboundForSingBox(outbound, tag, allowPinSha256Insecure)
        }

        val outbounds = buildJsonArray {
            add(
                buildJsonObject {
                    put("type", "selector")
                    put("tag", "proxy")
                    put("outbounds", buildJsonArray {
                        if (nodeTags.isNotEmpty()) {
                            // 若用户显式选中了节点，则置顶以优先命中该节点而非默认 auto
                            if (preferred != null) {
                                add(JsonPrimitive(preferred))
                            }
                            add(JsonPrimitive("auto"))
                            nodeTags.filterNot { it == preferred }.forEach { add(JsonPrimitive(it)) }
                        }
                        add(JsonPrimitive("direct"))
                    })
                },
            )
            if (nodeTags.isNotEmpty()) {
                val realNodeTags = validNodes
                    .filterNot { ProxyShareLinkParser.isInfoPlaceholderNode(it.first.name) }
                    .map { it.third }
                    .ifEmpty { nodeTags }
                add(
                    buildJsonObject {
                        put("type", "urltest")
                        put("tag", "auto")
                        put("outbounds", buildJsonArray { realNodeTags.forEach { add(JsonPrimitive(it)) } })
                        put("url", "https://www.gstatic.com/generate_204")
                        put("interval", "5m")
                    },
                )
            }
            nodeOutbounds.forEach { add(it) }
            add(buildJsonObject { put("type", "direct"); put("tag", "direct") })
        }

        val normalizedDomainRules = domainRules.entries
            .mapNotNull { (rawHost, policy) ->
                val host = rawHost.trim().lowercase().trimEnd('.')
                if (host.isNotEmpty() && '.' in host && !host.any { it.isWhitespace() }) {
                    host to policy
                } else {
                    null
                }
            }
            .toMap()
        val customProxyDomains = normalizedDomainRules.filterValues { it == ProxyDomainPolicy.Proxy }.keys.sorted()
        val customDirectDomains = normalizedDomainRules.filterValues { it == ProxyDomainPolicy.Direct }.keys.sorted()

        val routeRules = buildJsonArray {
            add(
                buildJsonObject {
                    put("ip_is_private", true)
                    put("outbound", "direct")
                },
            )
            if (mode != ProxyMode.Direct && customDirectDomains.isNotEmpty()) {
                add(
                    buildJsonObject {
                        put("domain_suffix", buildJsonArray {
                            customDirectDomains.forEach { add(JsonPrimitive(it)) }
                        })
                        put("outbound", "direct")
                    },
                )
            }
            if (mode == ProxyMode.Rule && customProxyDomains.isNotEmpty()) {
                add(
                    buildJsonObject {
                        put("domain_suffix", buildJsonArray {
                            customProxyDomains.forEach { add(JsonPrimitive(it)) }
                        })
                        put("outbound", "proxy")
                    },
                )
            }
            when (mode) {
                ProxyMode.Rule -> {
                    add(
                        buildJsonObject {
                            put("rule_set", "geosite-category-ads-all")
                            put("action", "reject")
                        },
                    )
                    add(
                        buildJsonObject {
                            put("rule_set", buildJsonArray {
                                add(JsonPrimitive("geosite-cn"))
                                add(JsonPrimitive("geoip-cn"))
                            })
                            put("outbound", "direct")
                        },
                    )
                }
                ProxyMode.Global -> Unit
                ProxyMode.Direct -> {
                    add(buildJsonObject { put("outbound", "direct") })
                }
            }
        }

        val dnsConfig = buildJsonObject {
            put("servers", buildJsonArray {
                add(
                    buildJsonObject {
                        put("type", "https")
                        put("tag", "remote")
                        put("server", "1.1.1.1")
                        if (mode != ProxyMode.Direct) {
                            put("detour", "proxy")
                        }
                    },
                )
                add(
                    buildJsonObject {
                        put("type", "udp")
                        put("tag", "local")
                        put("server", "223.5.5.5")
                    },
                )
            })
            val includeCustomDnsRules =
                (mode != ProxyMode.Direct && customDirectDomains.isNotEmpty()) ||
                    (mode == ProxyMode.Rule && customProxyDomains.isNotEmpty())
            if (includeCustomDnsRules) {
                put("rules", buildJsonArray {
                    if (customDirectDomains.isNotEmpty()) {
                        add(
                            buildJsonObject {
                                put("domain_suffix", buildJsonArray {
                                    customDirectDomains.forEach { add(JsonPrimitive(it)) }
                                })
                                put("server", "local")
                            },
                        )
                    }
                    if (mode == ProxyMode.Rule && customProxyDomains.isNotEmpty()) {
                        add(
                            buildJsonObject {
                                put("domain_suffix", buildJsonArray {
                                    customProxyDomains.forEach { add(JsonPrimitive(it)) }
                                })
                                put("server", "remote")
                            },
                        )
                    }
                    if (mode == ProxyMode.Rule) {
                        add(
                            buildJsonObject {
                                put("rule_set", "geosite-cn")
                                put("server", "local")
                            },
                        )
                    }
                })
            }
            put("final", if (mode == ProxyMode.Direct) "local" else "remote")
            put("strategy", "prefer_ipv4")
        }

        val ruleSets = if (mode == ProxyMode.Rule) {
            buildJsonArray {
                listOf("geosite-category-ads-all", "geosite-cn", "geoip-cn").forEach { tag ->
                    add(
                        buildJsonObject {
                            put("tag", tag)
                            put("type", "local")
                            put("format", "binary")
                            put("path", "$tag.srs")
                        },
                    )
                }
            }
        } else {
            null
        }

        val config = buildJsonObject {
            put("dns", dnsConfig)
            put("inbounds", buildJsonArray {
                add(
                    buildJsonObject {
                        put("type", "mixed")
                        put("tag", "mixed-in")
                        put("listen", "127.0.0.1")
                        put("listen_port", inboundPort)
                        if (username.isNotBlank() && password.isNotBlank()) {
                            put("users", buildJsonArray {
                                add(buildJsonObject {
                                    put("username", username)
                                    put("password", password)
                                })
                            })
                        }
                    },
                )
            })
            put("outbounds", outbounds)
            put("route", buildJsonObject {
                put("final", if (mode == ProxyMode.Direct) "direct" else "proxy")
                // 节点服务器域名必须通过直连 DNS 解析，避免走 detour="proxy" 造成循环依赖
                put("default_domain_resolver", "local")
                put("rules", routeRules)
                if (ruleSets != null) {
                    put("rule_set", ruleSets)
                }
            })
        }
        return json.encodeToString(JsonObject.serializer(), config)
    }

    private fun sanitizeOutboundForSingBox(
        outbound: JsonObject,
        tag: String,
        allowPinSha256Insecure: Boolean,
    ): JsonObject {
        val tls = outbound["tls"] as? JsonObject ?: return JsonObject(outbound + ("tag" to JsonPrimitive(tag)))
        val hasPin = !tls[ProxyShareLinkParser.PIN_SHA256_META_KEY]?.jsonPrimitive?.contentOrNull.isNullOrBlank()
        if (!hasPin) {
            return JsonObject(outbound + ("tag" to JsonPrimitive(tag)))
        }
        val cleanedTls = buildMap {
            tls.forEach { (k, v) ->
                if (k != ProxyShareLinkParser.PIN_SHA256_META_KEY) put(k, v)
            }
            if (allowPinSha256Insecure) {
                put("insecure", JsonPrimitive(true))
            }
        }
        return JsonObject(outbound + ("tag" to JsonPrimitive(tag)) + ("tls" to JsonObject(cleanedTls)))
    }

    private fun allocateTag(base: String, used: MutableSet<String>): String {
        var candidate = base
        var suffix = 2
        while (!used.add(candidate)) {
            candidate = "$base #$suffix"
            suffix++
        }
        return candidate
    }
}
