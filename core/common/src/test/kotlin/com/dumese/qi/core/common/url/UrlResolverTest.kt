package com.dumese.qi.core.common.url

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlResolverTest {
    @Test
    fun `explicit http and https urls stay unchanged`() {
        assertEquals(
            ResolvedInput.Url("https://example.com/path?a=1"),
            UrlResolver.resolve("https://example.com/path?a=1"),
        )
        assertEquals(
            ResolvedInput.Url("http://127.0.0.1:8080/test"),
            UrlResolver.resolve("http://127.0.0.1:8080/test"),
        )
    }

    @Test
    fun `bare domains localhost and ipv4 resolve to https`() {
        assertEquals(ResolvedInput.Url("https://qi.dev"), UrlResolver.resolve("qi.dev"))
        assertEquals(ResolvedInput.Url("https://example.com/docs"), UrlResolver.resolve("example.com/docs"))
        assertEquals(ResolvedInput.Url("https://192.168.1.1:8080"), UrlResolver.resolve("192.168.1.1:8080"))
        assertEquals(ResolvedInput.Url("https://localhost:3000"), UrlResolver.resolve("localhost:3000"))
        assertEquals(ResolvedInput.Url("https://[::1]:8080/api"), UrlResolver.resolve("[::1]:8080/api"))
    }

    @Test
    fun `recognizes complete iana tlds and normalizes idn hosts`() {
        assertEquals(ResolvedInput.Url("https://example.museum"), UrlResolver.resolve("example.museum"))
        assertEquals(ResolvedInput.Url("https://example.travel/guide"), UrlResolver.resolve("example.travel/guide"))
        assertEquals(ResolvedInput.Url("https://example.museum:8443/a"), UrlResolver.resolve("example.museum:8443/a"))
        assertEquals(ResolvedInput.Url("https://example.com."), UrlResolver.resolve("example.com."))
        assertEquals(ResolvedInput.Url("https://[2001:db8::1]/a"), UrlResolver.resolve("[2001:db8::1]/a"))
        assertEquals(ResolvedInput.Url("https://xn--fsqu00a.xn--fiqs8s"), UrlResolver.resolve("例子.中国"))
        assertEquals(ResolvedInput.Url("https://xn--mnich-kva.com/path"), UrlResolver.resolve("münich.com/path"))
        assertEquals(
            ResolvedInput.Url("https://xn--fsqu00a.xn--fiqs8s/路径?q=1"),
            UrlResolver.resolve("https://例子.中国/路径?q=1"),
        )
    }

    @Test
    fun `plain text and blocked schemes resolve to search`() {
        assertEquals(
            ResolvedInput.Search("jetpack compose"),
            UrlResolver.resolve("jetpack compose"),
        )
        assertEquals(
            ResolvedInput.Search("file:///etc/passwd"),
            UrlResolver.resolve("file:///etc/passwd"),
        )
        assertEquals(
            ResolvedInput.Search("javascript:alert(1)"),
            UrlResolver.resolve("javascript:alert(1)"),
        )
        assertEquals(
            ResolvedInput.Search("hello.notarealtldxyz"),
            UrlResolver.resolve("hello.notarealtldxyz"),
        )
        assertEquals(
            ResolvedInput.Search("bad label.com"),
            UrlResolver.resolve("bad label.com"),
        )
        assertEquals(
            ResolvedInput.Search("not_a_host.com"),
            UrlResolver.resolve("not_a_host.com"),
        )
        assertTrue(UrlResolver.isBlockedMainFrameScheme("javascript:void(0)"))
        assertTrue(UrlResolver.isBlockedMainFrameScheme("file:///sdcard/a.html"))
        assertTrue(UrlResolver.isBlockedMainFrameScheme("content://com.example/1"))
        assertFalse(UrlResolver.isBlockedMainFrameScheme("https://example.com"))
    }

    @Test
    fun `buildSearchUrl encodes query properly`() {
        assertEquals(
            "https://www.google.com/search?q=jetpack+compose",
            UrlResolver.buildSearchUrl("https://www.google.com/search?q=%s", "jetpack compose"),
        )
    }

    @Test
    fun `isHttpOrHttpsUrl validates clipboard urls`() {
        assertTrue(UrlResolver.isHttpOrHttpsUrl("https://developer.android.com/compose"))
        assertTrue(UrlResolver.isHttpOrHttpsUrl("https://例子.中国/路径"))
        assertFalse(UrlResolver.isHttpOrHttpsUrl("not a url"))
        assertFalse(UrlResolver.isHttpOrHttpsUrl("javascript:alert(1)"))
        assertFalse(UrlResolver.isHttpOrHttpsUrl("https://example.com:99999/"))
    }

    @Test
    fun `extractHost handles credentials flags and idn`() {
        assertEquals("example.com", UrlResolver.extractHost("https://www.example.com/path"))
        assertEquals("example.com", UrlResolver.extractHost("https://user:pass@www.example.com:8443/path"))
        assertEquals("例子.中国", UrlResolver.extractHost("https://例子.中国/路径"))
        assertEquals("example.museum", UrlResolver.extractHost("https://www.example.museum"))
    }

    @Test
    fun `displayUrl strips http scheme and trailing slash`() {
        assertEquals("example.com", UrlResolver.displayUrl("https://example.com/"))
        assertEquals("example.com/docs/guide", UrlResolver.displayUrl("HTTP://example.com/docs/guide/"))
        assertEquals("", UrlResolver.displayUrl("   "))
    }
}
