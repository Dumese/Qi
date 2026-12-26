package com.dumese.qi.core.proxy

import com.dumese.qi.core.model.ProxyMode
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
}
