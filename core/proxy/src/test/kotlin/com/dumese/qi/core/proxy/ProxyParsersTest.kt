package com.dumese.qi.core.proxy

import com.dumese.qi.core.model.ProxyMode
import com.dumese.qi.core.model.ProxyNode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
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
}
