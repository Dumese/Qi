package com.dumese.qi.core.common.url

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProxyBypassTest {
    @Test
    fun `bypasses localhost names and local suffixes`() {
        assertTrue(ProxyBypass.shouldBypassProxy("localhost"))
        assertTrue(ProxyBypass.shouldBypassProxy("LOCALHOST."))
        assertTrue(ProxyBypass.shouldBypassProxy("app.localhost"))
        assertTrue(ProxyBypass.shouldBypassProxy("printer.local"))
        assertTrue(ProxyBypass.shouldBypassProxy("www.tianditu.gov.cn"))
    }

    @Test
    fun `bypasses loopback private link-local and unique-local ip literals`() {
        listOf(
            "127.0.0.1",
            "127.8.9.10",
            "10.0.0.8",
            "172.16.0.1",
            "172.31.255.254",
            "192.168.1.1",
            "169.254.10.20",
            "[::1]",
            "::1",
            "[fc00::1]",
            "[fd12:3456::1]",
            "[fe80::1]",
            "[::ffff:192.168.1.9]",
        ).forEach { host ->
            assertTrue("Expected bypass for $host", ProxyBypass.shouldBypassProxy(host))
        }
    }

    @Test
    fun `does not bypass public hosts or adjacent private ranges`() {
        listOf(
            "example.com",
            "notlocalhost",
            "localhost.example.com",
            "172.15.255.255",
            "172.32.0.1",
            "192.167.1.1",
            "192.169.1.1",
            "8.8.8.8",
            "[2001:4860:4860::8888]",
            "not-a-real-ip",
            "",
        ).forEach { host ->
            assertFalse("Unexpected bypass for $host", ProxyBypass.shouldBypassProxy(host))
        }
    }

    @Test
    fun `webViewBypassRules includes zero-net loopback and private prefixes`() {
        val rules = ProxyBypass.webViewBypassRules()
        assertTrue(rules.contains("localhost"))
        assertTrue(rules.contains("0.*"))
        assertTrue(rules.contains("127.*"))
        assertTrue(rules.contains("192.168.*"))
        assertTrue(rules.contains("[::1]"))
    }
}
