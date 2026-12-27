package com.dumese.qi.core.proxy

import com.dumese.qi.core.model.ProxyDomainPolicy
import com.dumese.qi.core.model.ProxyMode
import com.dumese.qi.core.model.ProxyNode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProxyParsersTest {
    @Test
    fun `parses ss vless trojan and hysteria2 links`() {
        val ss = ProxyShareLinkParser.parseSingleLink("ss://YWVzLTI1Ni1nY206cGFzc3dvcmQ=@1.2.3.4:8388#HK-01")
        assertNotNull(ss)
        assertEquals("HK-01", ss!!.name)
        assertEquals("SS", ss.protocol)

        val vless = ProxyShareLinkParser.parseSingleLink("vless://uuid-123@example.com:443?security=reality&sni=apple.com&pbk=key#JP-02")
        assertNotNull(vless)
        assertEquals("JP-02", vless!!.name)
        assertEquals("VLESS", vless.protocol)

        val trojan = ProxyShareLinkParser.parseSingleLink("trojan://secret@node.test:443?sni=node.test#US-03")
        assertNotNull(trojan)
        assertEquals("Trojan", trojan!!.protocol)

        val hy2 = ProxyShareLinkParser.parseSingleLink("hy2://pass@hy.test:443?sni=hy.test#SG-04")
        assertNotNull(hy2)
        assertEquals("Hysteria2", hy2!!.protocol)
    }

    @Test
    fun `parses clash yaml and generates sing-box config`() {
        val yaml = """
            proxies:
              - name: "Tokyo"
                type: ss
                server: 1.1.1.1
                port: 8388
                cipher: aes-256-gcm
                password: secret
        """.trimIndent()
        val nodes = ProxyShareLinkParser.parseSubscription(yaml)
        assertEquals(1, nodes.size)
        val config = SingBoxConfigGenerator.generate(nodes, ProxyMode.Rule, inboundPort = 10808)
        assertTrue(config.contains("\"listen_port\": 10808"))
        assertTrue(config.contains("\"Tokyo\""))
        assertTrue(config.contains("\"selector\""))
        assertTrue(config.contains("\"dns\""))
        assertTrue(config.contains("\"type\": \"https\""))
        assertTrue(config.contains("\"type\": \"udp\""))
        assertTrue(config.contains("\"action\": \"reject\""))
        assertTrue(config.contains("geosite-cn"))
        assertTrue(config.contains("geosite-category-ads-all"))

        val emptyConfig = SingBoxConfigGenerator.generate(emptyList(), ProxyMode.Rule, inboundPort = 10808)
        assertTrue(!emptyConfig.contains("\"urltest\""))

        val globalConfig = SingBoxConfigGenerator.generate(nodes, ProxyMode.Global, inboundPort = 10808)
        assertTrue(globalConfig.contains("\"final\": \"proxy\""))
        assertTrue(globalConfig.contains("\"default_domain_resolver\": \"local\""))
        assertTrue(!globalConfig.contains("\"rule_set\""))

        val preferredConfig = SingBoxConfigGenerator.generate(
            nodes = nodes,
            mode = ProxyMode.Rule,
            inboundPort = 10808,
            preferredNodeTag = "Tokyo",
        )
        val selectorSection = preferredConfig.substringAfter("\"type\": \"selector\"").substringBefore("\"type\": \"urltest\"")
        assertTrue(selectorSection.indexOf("\"Tokyo\"") < selectorSection.indexOf("\"auto\""))
    }

    @Test
    fun `parses authenticated http and socks proxies`() {
        val http = ProxyShareLinkParser.parseSingleLink("http://alice:p%40ss@proxy.test:8080#Office")
        assertNotNull(http)
        val httpOutbound = Json.parseToJsonElement(http!!.outboundJson).jsonObject
        assertEquals("alice", httpOutbound["username"]?.jsonPrimitive?.content)
        assertEquals("p@ss", httpOutbound["password"]?.jsonPrimitive?.content)
        assertEquals("Office", httpOutbound["tag"]?.jsonPrimitive?.content)

        val socks = ProxyShareLinkParser.parseSingleLink("socks5://bob:s%3Acret@socks.test:1080#Local")
        assertNotNull(socks)
        val socksOutbound = Json.parseToJsonElement(socks!!.outboundJson).jsonObject
        assertEquals("bob", socksOutbound["username"]?.jsonPrimitive?.content)
        assertEquals("s:cret", socksOutbound["password"]?.jsonPrimitive?.content)
    }

    @Test
    fun `generator rewrites tags and references only valid unique outbounds`() {
        val nodes = listOf(
            ProxyNode(
                id = 1,
                name = "Same",
                protocol = "SOCKS5",
                outboundJson = """{"type":"socks","tag":"stale-a","server":"a.test","server_port":1080}""",
            ),
            ProxyNode(
                id = 2,
                name = "Same",
                protocol = "SOCKS5",
                outboundJson = """{"type":"socks","tag":"stale-b","server":"b.test","server_port":1080}""",
            ),
            ProxyNode(
                id = 3,
                name = "proxy",
                protocol = "HTTP",
                outboundJson = """{"type":"http","tag":"stale-c","server":"c.test","server_port":8080}""",
            ),
            ProxyNode(
                id = 4,
                name = "Broken",
                protocol = "HTTP",
                outboundJson = """{"type":""",
            ),
        )
        val config = Json.parseToJsonElement(
            SingBoxConfigGenerator.generate(
                nodes = nodes,
                mode = ProxyMode.Global,
                inboundPort = 10808,
                preferredNodeTag = "Same",
            ),
        ).jsonObject
        val outbounds = config["outbounds"]!!.jsonArray
        val selector = outbounds.first {
            it.jsonObject["type"]?.jsonPrimitive?.content == "selector"
        }.jsonObject
        val selectorRefs = selector["outbounds"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals(listOf("Same", "auto", "Same #2", "proxy #2", "direct"), selectorRefs)

        val outboundTags = outbounds.mapNotNull { element ->
            val obj = element.jsonObject
            if (obj["type"]?.jsonPrimitive?.content == "socks" ||
                obj["type"]?.jsonPrimitive?.content == "http"
            ) {
                obj["tag"]?.jsonPrimitive?.content
            } else {
                null
            }
        }
        assertEquals(setOf("Same", "Same #2", "proxy #2"), outboundTags.toSet())
        assertTrue("stale-a" !in outboundTags)
        assertTrue("Broken" !in selectorRefs)
    }

    @Test
    fun `manual rename rewrites outbound tag`() {
        val renamed = ProxyShareLinkParser.rewriteOutboundTag(
            """{"type":"socks","tag":"old","server":"127.0.0.1","server_port":1080}""",
            "ReviewSocks",
        )
        assertEquals("ReviewSocks", Json.parseToJsonElement(renamed).jsonObject["tag"]?.jsonPrimitive?.content)
    }

    @Test
    fun `vless reality emits utls and ws grpc emit transport`() {
        val realityDefaultFp = ProxyShareLinkParser.parseSingleLink(
            "vless://uuid@example.com:443?security=reality&sni=apple.com&pbk=pub&sid=01#R1",
        )!!
        val r1Tls = Json.parseToJsonElement(realityDefaultFp.outboundJson).jsonObject["tls"]!!.jsonObject
        val r1Utls = r1Tls["utls"]!!.jsonObject
        assertEquals("true", r1Utls["enabled"]!!.jsonPrimitive.content)
        assertEquals("chrome", r1Utls["fingerprint"]!!.jsonPrimitive.content)

        val realityIosFp = ProxyShareLinkParser.parseSingleLink(
            "vless://uuid@example.com:443?security=reality&fp=ios&sni=apple.com&pbk=pub#R2",
        )!!
        val r2Utls = Json.parseToJsonElement(realityIosFp.outboundJson).jsonObject["tls"]!!.jsonObject["utls"]!!.jsonObject
        assertEquals("ios", r2Utls["fingerprint"]!!.jsonPrimitive.content)

        val wsNode = ProxyShareLinkParser.parseSingleLink(
            "vless://uuid@example.com:443?security=tls&type=ws&host=cdn.test&path=%2Fws#W1",
        )!!
        val wsTransport = Json.parseToJsonElement(wsNode.outboundJson).jsonObject["transport"]!!.jsonObject
        assertEquals("ws", wsTransport["type"]!!.jsonPrimitive.content)
        assertEquals("/ws", wsTransport["path"]!!.jsonPrimitive.content)
        assertEquals("cdn.test", wsTransport["headers"]!!.jsonObject["Host"]!!.jsonPrimitive.content)

        val grpcNode = ProxyShareLinkParser.parseSingleLink(
            "vless://uuid@example.com:443?security=tls&type=grpc&serviceName=svc#G1",
        )!!
        val grpcTransport = Json.parseToJsonElement(grpcNode.outboundJson).jsonObject["transport"]!!.jsonObject
        assertEquals("grpc", grpcTransport["type"]!!.jsonPrimitive.content)
        assertEquals("svc", grpcTransport["service_name"]!!.jsonPrimitive.content)

        val hy2InsecureTrue = ProxyShareLinkParser.parseSingleLink("hy2://pass@hy.test:443?insecure=true#H1")!!
        val h1Tls = Json.parseToJsonElement(hy2InsecureTrue.outboundJson).jsonObject["tls"]!!.jsonObject
        assertEquals("true", h1Tls["insecure"]!!.jsonPrimitive.content)

        val hy2InsecureFalse = ProxyShareLinkParser.parseSingleLink("hy2://pass@hy.test:443?insecure=0#H2")!!
        val h2Tls = Json.parseToJsonElement(hy2InsecureFalse.outboundJson).jsonObject["tls"]!!.jsonObject
        assertTrue("insecure" !in h2Tls)
    }

    @Test
    fun `filters info placeholder nodes from urltest group`() {
        assertTrue(ProxyShareLinkParser.isInfoPlaceholderNode("剩余流量：827.15 GB"))
        assertTrue(ProxyShareLinkParser.isInfoPlaceholderNode("套餐到期：长期有效"))
        assertTrue(!ProxyShareLinkParser.isInfoPlaceholderNode("AWS新加坡01 | 电信移动联通推荐"))
        assertTrue(!ProxyShareLinkParser.isInfoPlaceholderNode("香港HKT | 高速专线-hy2"))

        val nodes = listOf(
            ProxyNode(
                id = 1,
                name = "剩余流量：827.15 GB",
                protocol = "VLESS",
                outboundJson = """{"type":"socks","tag":"info","server":"a.test","server_port":1080}""",
            ),
            ProxyNode(
                id = 2,
                name = "AWS新加坡01",
                protocol = "VLESS",
                outboundJson = """{"type":"socks","tag":"sg","server":"b.test","server_port":1080}""",
            ),
        )
        val config = Json.parseToJsonElement(
            SingBoxConfigGenerator.generate(nodes, ProxyMode.Rule, inboundPort = 10808),
        ).jsonObject
        val urltest = config["outbounds"]!!.jsonArray.first {
            it.jsonObject["type"]?.jsonPrimitive?.content == "urltest"
        }.jsonObject
        val refs = urltest["outbounds"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals(listOf("AWS新加坡01"), refs)
    }

    @Test
    fun `hysteria2 pinSHA256 requires explicit opt-in and strips internal metadata`() {
        val rawFingerprint = "AB:CD:EF:01:23:45:67:89:AB:CD:EF:01:23:45:67:89:AB:CD:EF:01:23:45:67:89:AB:CD:EF:01:23:45:67:89"
        val expectedHex = rawFingerprint.replace(":", "").lowercase()
        val node = ProxyShareLinkParser.parseSingleLink(
            "hy2://pass@hy.test:443?sni=www.apple.com&insecure=0&pinSHA256=$rawFingerprint#HY-Pin",
        )!!
        val parsedTls = Json.parseToJsonElement(node.outboundJson).jsonObject["tls"]!!.jsonObject
        assertEquals(expectedHex, parsedTls[ProxyShareLinkParser.PIN_SHA256_META_KEY]!!.jsonPrimitive.content)
        assertTrue("insecure" !in parsedTls)
        assertTrue(ProxyShareLinkParser.hasPinSha256(node.outboundJson))

        val plainNode = ProxyShareLinkParser.parseSingleLink("hy2://pass@hy.test:443?sni=hy.test#HY-Plain")!!
        assertFalse(ProxyShareLinkParser.hasPinSha256(plainNode.outboundJson))

        val strictConfig = Json.parseToJsonElement(
            SingBoxConfigGenerator.generate(
                nodes = listOf(node),
                mode = ProxyMode.Rule,
                inboundPort = 10808,
                allowPinSha256Insecure = false,
            ),
        ).jsonObject
        val strictTls = strictConfig["outbounds"]!!.jsonArray.first {
            it.jsonObject["tag"]?.jsonPrimitive?.content == "HY-Pin"
        }.jsonObject["tls"]!!.jsonObject
        assertTrue(ProxyShareLinkParser.PIN_SHA256_META_KEY !in strictTls)
        assertTrue("insecure" !in strictTls)

        val optInConfig = Json.parseToJsonElement(
            SingBoxConfigGenerator.generate(
                nodes = listOf(node, plainNode),
                mode = ProxyMode.Rule,
                inboundPort = 10808,
                allowPinSha256Insecure = true,
            ),
        ).jsonObject
        val optInPinTls = optInConfig["outbounds"]!!.jsonArray.first {
            it.jsonObject["tag"]?.jsonPrimitive?.content == "HY-Pin"
        }.jsonObject["tls"]!!.jsonObject
        assertTrue(ProxyShareLinkParser.PIN_SHA256_META_KEY !in optInPinTls)
        assertEquals("true", optInPinTls["insecure"]!!.jsonPrimitive.content)

        val optInPlainTls = optInConfig["outbounds"]!!.jsonArray.first {
            it.jsonObject["tag"]?.jsonPrimitive?.content == "HY-Plain"
        }.jsonObject["tls"]!!.jsonObject
        assertTrue("insecure" !in optInPlainTls)
    }

    @Test
    fun `emits per-domain proxy and direct overrides into route and dns rules`() {
        val node = ProxyNode(
            id = 1,
            name = "Tokyo",
            protocol = "SOCKS5",
            outboundJson = """{"type":"socks","tag":"tokyo","server":"1.1.1.1","server_port":1080}""",
        )
        val config = Json.parseToJsonElement(
            SingBoxConfigGenerator.generate(
                nodes = listOf(node),
                mode = ProxyMode.Rule,
                inboundPort = 10808,
                domainRules = mapOf(
                    "corp.internal" to ProxyDomainPolicy.Direct,
                    "Work.Example" to ProxyDomainPolicy.Proxy,
                    "invalid host" to ProxyDomainPolicy.Proxy,
                ),
            ),
        ).jsonObject

        val routeRules = config["route"]!!.jsonObject["rules"]!!.jsonArray.map { it.jsonObject }
        val directRule = routeRules.firstOrNull {
            it["outbound"]?.jsonPrimitive?.content == "direct" && it["domain_suffix"] != null
        }
        val proxyRule = routeRules.firstOrNull {
            it["outbound"]?.jsonPrimitive?.content == "proxy" && it["domain_suffix"] != null
        }
        assertNotNull(directRule)
        assertNotNull(proxyRule)
        assertEquals(
            listOf("corp.internal"),
            directRule!!["domain_suffix"]!!.jsonArray.map { it.jsonPrimitive.content },
        )
        assertEquals(
            listOf("work.example"),
            proxyRule!!["domain_suffix"]!!.jsonArray.map { it.jsonPrimitive.content },
        )

        val dnsRules = config["dns"]!!.jsonObject["rules"]!!.jsonArray.map { it.jsonObject }
        assertTrue(
            dnsRules.any {
                it["server"]?.jsonPrimitive?.content == "local" &&
                    it["domain_suffix"]?.jsonArray?.map { d -> d.jsonPrimitive.content } == listOf("corp.internal")
            },
        )
        assertTrue(
            dnsRules.any {
                it["server"]?.jsonPrimitive?.content == "remote" &&
                    it["domain_suffix"]?.jsonArray?.map { d -> d.jsonPrimitive.content } == listOf("work.example")
            },
        )
    }

    @Test
    fun `keeps direct domain dns local in global proxy mode`() {
        val node = ProxyNode(
            id = 1,
            name = "Tokyo",
            protocol = "SOCKS5",
            outboundJson = """{"type":"socks","tag":"tokyo","server":"1.1.1.1","server_port":1080}""",
        )
        val config = Json.parseToJsonElement(
            SingBoxConfigGenerator.generate(
                nodes = listOf(node),
                mode = ProxyMode.Global,
                inboundPort = 10808,
                domainRules = mapOf(
                    "corp.internal" to ProxyDomainPolicy.Direct,
                    "work.example" to ProxyDomainPolicy.Proxy,
                ),
            ),
        ).jsonObject

        val routeRules = config["route"]!!.jsonObject["rules"]!!.jsonArray.map { it.jsonObject }
        assertTrue(
            routeRules.any {
                it["outbound"]?.jsonPrimitive?.content == "direct" &&
                    it["domain_suffix"]?.jsonArray?.map { d -> d.jsonPrimitive.content } == listOf("corp.internal")
            },
        )

        val dnsRules = config["dns"]!!.jsonObject["rules"]!!.jsonArray.map { it.jsonObject }
        assertEquals(1, dnsRules.size)
        assertEquals("local", dnsRules.single()["server"]!!.jsonPrimitive.content)
        assertEquals(
            listOf("corp.internal"),
            dnsRules.single()["domain_suffix"]!!.jsonArray.map { it.jsonPrimitive.content },
        )
    }
}
