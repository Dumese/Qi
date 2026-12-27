package com.dumese.qi.core.common.url

import java.net.IDN
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

sealed interface ResolvedInput {
    data class Url(val url: String) : ResolvedInput
    data class Search(val query: String) : ResolvedInput
}

object UrlResolver {
    private val ALLOWED_EXPLICIT_SCHEMES = setOf(
        "http",
        "https",
        "about",
        "data",
    )

    private val BLOCKED_MAIN_FRAME_SCHEMES = setOf(
        "file",
        "javascript",
        "content",
    )

    private val SCHEME_REGEX = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):(.*)$", RegexOption.DOT_MATCHES_ALL)
    private val DISPLAY_SCHEME_REGEX = Regex("^(?i)https?://")
    private val IPV4_REGEX = Regex("^((25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d\\d?)$")
    private val DOMAIN_LABEL_REGEX = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$")
    private val HOST_PORT_PATH_REGEX = Regex("^([^/?#]+)(?:([/?#].*))?$")
    private val SPECIAL_USE_TLDS = setOf("localhost", "local", "test", "example", "invalid", "internal")
    private val AUTHORITY_TERMINATORS = charArrayOf('/', '?', '#')

    private data class HostPort(
        val host: String,
        val portSuffix: String,
    )

    private data class AuthorityParts(
        val userInfoPrefix: String,
        val host: String,
        val portSuffix: String,
    )

    fun resolve(rawInput: String): ResolvedInput {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return ResolvedInput.Search("")
        }

        // Reject inputs containing whitespace unless they are data:/about: URIs
        val schemeMatch = SCHEME_REGEX.matchEntire(trimmed)
        if (schemeMatch != null) {
            val scheme = schemeMatch.groupValues[1].lowercase()
            val rest = schemeMatch.groupValues[2]

            if (scheme in ALLOWED_EXPLICIT_SCHEMES) {
                return if (scheme == "http" || scheme == "https") {
                    normalizeExplicitHttpUrl(trimmed)?.let(ResolvedInput::Url)
                        ?: ResolvedInput.Search(trimmed)
                } else {
                    ResolvedInput.Url(trimmed)
                }
            }

            if (scheme in BLOCKED_MAIN_FRAME_SCHEMES) {
                return ResolvedInput.Search(trimmed)
            }

            // Might be "localhost:3000", "example.com:8080/path", or a bare domain containing a colon in its path.
            if (!trimmed.any { it.isWhitespace() }) {
                normalizeBareCandidate(trimmed)?.let { return ResolvedInput.Url("https://$it") }
            }

            return ResolvedInput.Search(trimmed)
        }

        if (trimmed.any { it.isWhitespace() }) {
            return ResolvedInput.Search(trimmed)
        }

        return normalizeBareCandidate(trimmed)?.let { ResolvedInput.Url("https://$it") }
            ?: ResolvedInput.Search(trimmed)
    }

    fun buildSearchUrl(template: String, query: String): String {
        val encoded = URLEncoder.encode(query.trim(), StandardCharsets.UTF_8.name())
        return if (template.contains("%s")) {
            template.replace("%s", encoded)
        } else {
            template + encoded
        }
    }

    fun isHttpOrHttpsUrl(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return false
        val lower = trimmed.lowercase()
        return (lower.startsWith("http://") || lower.startsWith("https://")) &&
            normalizeExplicitHttpUrl(trimmed) != null
    }

    fun isBlockedMainFrameScheme(url: String): Boolean {
        val match = SCHEME_REGEX.matchEntire(url.trim()) ?: return false
        return match.groupValues[1].lowercase() in BLOCKED_MAIN_FRAME_SCHEMES
    }

    fun extractHost(url: String): String {
        if (url.isBlank()) return ""
        val trimmed = url.trim()
        val separator = trimmed.indexOf("://")
        if (separator >= 0) {
            val authority = trimmed.substring(separator + 3).substringBeforeAny(AUTHORITY_TERMINATORS)
            val hostPort = authority.substringAfterLast('@')
            splitHostAndPort(hostPort)?.host?.let { host ->
                return host.removePrefix("www.")
            }
        }
        return runCatching { URI(trimmed).host?.removePrefix("www.") }.getOrNull() ?: url
    }

    /**
     * 列表副标题的降噪网址：去掉 https:// / http:// 与末尾斜杠，
     * 优先展示 host + 精简路径。仅地址编辑框、长按菜单与 SSL 详情保留完整 URL。
     */
    fun displayUrl(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return ""
        val withoutScheme = trimmed.replace(DISPLAY_SCHEME_REGEX, "")
        return withoutScheme.trimEnd('/').ifBlank { trimmed }
    }

    private fun normalizeExplicitHttpUrl(raw: String): String? {
        val separator = raw.indexOf("://")
        if (separator <= 0 || raw.any { it.isWhitespace() }) return null
        val scheme = raw.substring(0, separator).lowercase()
        if (scheme != "http" && scheme != "https") return null
        val rest = raw.substring(separator + 3)
        if (rest.isEmpty()) return null

        val authorityEnd = rest.indexOfAny(AUTHORITY_TERMINATORS)
            .let { if (it < 0) rest.length else it }
        val authority = rest.substring(0, authorityEnd)
        if (authority.isEmpty()) return null
        val suffix = rest.substring(authorityEnd)
        val parts = splitAuthority(authority) ?: return null
        val normalizedHost = normalizeExplicitHost(parts.host) ?: return null
        val normalizedAuthority = parts.userInfoPrefix + normalizedHost + parts.portSuffix
        return if (normalizedAuthority == authority) {
            raw
        } else {
            "$scheme://$normalizedAuthority$suffix"
        }
    }

    private fun normalizeBareCandidate(candidate: String): String? {
        val match = HOST_PORT_PATH_REGEX.matchEntire(candidate) ?: return null
        val authority = match.groupValues[1]
        val suffix = match.groupValues[2]
        val hostPort = splitHostAndPort(authority) ?: return null
        val normalizedHost = normalizeBareHost(hostPort.host) ?: return null
        return normalizedHost + hostPort.portSuffix + suffix
    }

    private fun splitAuthority(authority: String): AuthorityParts? {
        val at = authority.lastIndexOf('@')
        val userInfoPrefix = if (at >= 0) authority.substring(0, at + 1) else ""
        val hostPort = if (at >= 0) authority.substring(at + 1) else authority
        val parsed = splitHostAndPort(hostPort) ?: return null
        return AuthorityParts(
            userInfoPrefix = userInfoPrefix,
            host = parsed.host,
            portSuffix = parsed.portSuffix,
        )
    }

    private fun splitHostAndPort(hostPort: String): HostPort? {
        if (hostPort.isEmpty()) return null
        if (hostPort.startsWith("[")) {
            val closeBracket = hostPort.indexOf(']')
            if (closeBracket < 0) return null
            val host = hostPort.substring(0, closeBracket + 1)
            if (!isValidIpv6Bracket(host)) return null
            val tail = hostPort.substring(closeBracket + 1)
            if (tail.isEmpty()) return HostPort(host, "")
            if (!tail.startsWith(":") || !isValidPort(tail.substring(1))) return null
            return HostPort(host, tail)
        }
        val colon = hostPort.lastIndexOf(':')
        if (colon < 0) return HostPort(hostPort, "")
        if (colon == 0) return null
        val port = hostPort.substring(colon + 1)
        if (!isValidPort(port)) return null
        return HostPort(
            host = hostPort.substring(0, colon),
            portSuffix = hostPort.substring(colon),
        )
    }

    private fun isValidPort(rawPort: String): Boolean {
        if (rawPort.isEmpty() || rawPort.length > 5 || !rawPort.all { it in '0'..'9' }) return false
        return rawPort.toIntOrNull() in 1..65535
    }

    private fun isValidIpv6Bracket(raw: String): Boolean {
        if (!raw.startsWith("[") || !raw.endsWith("]")) return false
        val inner = raw.substring(1, raw.length - 1)
        if (inner.isEmpty() || !inner.contains(':') || inner.contains('%')) return false
        if (!inner.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }) {
            return false
        }
        return runCatching { InetAddress.getByName(inner) is Inet6Address }.getOrDefault(false)
    }

    private fun normalizeExplicitHost(rawHost: String): String? {
        if (rawHost.startsWith("[")) {
            return rawHost.takeIf(::isValidIpv6Bracket)
        }
        if (rawHost.isEmpty()) return null
        val trailingDot = rawHost.endsWith('.')
        val core = rawHost.removeSuffix(".")
        if (core.isEmpty()) return null
        val ascii = if (core.any { it.code > 0x7F }) {
            idnToAscii(core) ?: return null
        } else {
            core.lowercase()
        }
        if (!isLooseAsciiHost(ascii)) return null
        return ascii + if (trailingDot) "." else ""
    }

    private fun normalizeBareHost(rawHost: String): String? {
        if (rawHost.startsWith("[")) {
            return rawHost.takeIf(::isValidIpv6Bracket)
        }
        if (rawHost.isEmpty()) return null
        val lowered = rawHost.lowercase()
        val trailingDot = lowered.endsWith('.')
        val core = lowered.removeSuffix(".")
        if (core.isEmpty()) return null
        if (core == "localhost") return core + if (trailingDot) "." else ""
        if (IPV4_REGEX.matches(core)) return core + if (trailingDot) "." else ""

        val ascii = idnToAscii(core) ?: return null
        if (!isValidBareDomain(ascii)) return null
        return ascii + if (trailingDot) "." else ""
    }

    private fun idnToAscii(host: String): String? =
        runCatching {
            IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES).lowercase()
        }.getOrNull()

    private fun isLooseAsciiHost(host: String): Boolean {
        if (host.length > 253) return false
        val labels = host.split('.')
        return labels.all { label ->
            label.length in 1..63 &&
                label.all { it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '_' }
        }
    }

    private fun isValidBareDomain(host: String): Boolean {
        if (host.length > 253 || !host.contains('.')) return false
        val labels = host.split('.')
        if (labels.any { !DOMAIN_LABEL_REGEX.matches(it) }) return false
        val tld = labels.last()
        return tld in IanaTlds.SET || tld in SPECIAL_USE_TLDS
    }

    private fun String.substringBeforeAny(delimiters: CharArray): String {
        val index = indexOfAny(delimiters)
        return if (index < 0) this else substring(0, index)
    }
}
