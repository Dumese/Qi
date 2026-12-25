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
        assertFalse(UrlResolver.isHttpOrHttpsUrl("not a url"))
        assertFalse(UrlResolver.isHttpOrHttpsUrl("javascript:alert(1)"))
    }
}
