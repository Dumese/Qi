package com.dumese.qi.core.adblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FilterEngineTest {
    @Test
    fun `blocks domain anchor rules and respects exception rules`() {
        val engine = FilterEngine(
            listOf(
                "||ads.example.com^",
                "@@||allow.ads.example.com^",
                "||tracker.test^\$third-party",
                "##.ad-box",
                "news.example.com#@#.ad-box",
            ),
        )
        assertTrue(engine.shouldBlock("https://ads.example.com/banner.js", "https://site.org"))
        assertFalse(engine.shouldBlock("https://allow.ads.example.com/ok.js", "https://site.org"))
        assertTrue(engine.shouldBlock("https://tracker.test/p.gif", "https://site.org"))
        assertFalse(engine.shouldBlock("https://tracker.test/p.gif", "https://tracker.test/home"))
        assertTrue(engine.buildCosmeticCss("https://other.org").contains(".ad-box"))
        assertFalse(engine.buildCosmeticCss("https://news.example.com").contains(".ad-box"))
    }

    @Test
    fun `strips common tracking parameters`() {
        assertEquals(
            "https://example.com/article?id=42",
            TrackingParamCleaner.clean("https://example.com/article?id=42&utm_source=twitter&fbclid=abc123&gclid=xyz"),
        )
        assertEquals(
            "https://example.com/page#top",
            TrackingParamCleaner.clean("https://example.com/page?utm_medium=email#top"),
        )
    }

    @Test
    fun `round-trips binary engine codec`() {
        val raw = listOf(
            "! comment",
            "[Adblock Plus 2.0]",
            "",
            "||ads.example.com^",
            "##.ad-box",
            "example.com##+js(set, foo, bar)",
        )
        val encoded = FilterEngineBinaryCodec.toBytes(raw)
        val decoded = FilterEngineBinaryCodec.fromBytes(encoded)
        assertEquals(listOf("||ads.example.com^", "##.ad-box"), decoded)
    }

    @Test
    fun `ignores unsupported option modifiers and wildcard-only rules`() {
        val engine = FilterEngine(
            listOf(
                "*\$ping,third-party",
                "||s1.hdslb.com^\$popup",
                "||data.bilibili.com^",
                "||ads.test^\$~script",
            ),
        )
        assertFalse(
            engine.shouldBlock(
                "https://s1.hdslb.com/bfs/static/jinkela/mstation-h5/css/index.css",
                "https://m.bilibili.com/",
                AdResourceType.Stylesheet,
            ),
        )
        assertTrue(
            engine.shouldBlock(
                "https://data.bilibili.com/log/web",
                "https://m.bilibili.com/",
                AdResourceType.XmlHttpRequest,
            ),
        )
        assertFalse(
            engine.shouldBlock(
                "https://ads.test/app.js",
                "https://m.bilibili.com/",
                AdResourceType.Script,
            ),
        )
        assertTrue(
            engine.shouldBlock(
                "https://ads.test/banner.png",
                "https://m.bilibili.com/",
                AdResourceType.Image,
            ),
        )
    }

    @Test
    fun `supports generic cosmetic exceptions and negated domains`() {
        val genericallyExceptional = FilterEngine(
            listOf(
                "##.ad-box",
                "#@#.ad-box",
                "##.sponsored",
            ),
        )
        assertEquals(
            ".sponsored{display:none!important;}",
            genericallyExceptional.buildCosmeticCss("https://news.example.com/"),
        )

        val excludedDomain = FilterEngine(
            listOf(
                "~news.example.com##.ad-box",
                "##.sponsored",
            ),
        )
        assertFalse(excludedDomain.buildCosmeticCss("https://news.example.com/").contains(".ad-box"))
        assertFalse(excludedDomain.buildCosmeticCss("https://sports.news.example.com/").contains(".ad-box"))
        assertTrue(excludedDomain.buildCosmeticCss("https://example.org/").contains(".ad-box"))

        val domainExceptionWithExclusion = FilterEngine(
            listOf(
                "##.ad-box",
                "news.example.com,~sports.news.example.com#@#.ad-box",
            ),
        )
        assertFalse(domainExceptionWithExclusion.buildCosmeticCss("https://news.example.com/").contains(".ad-box"))
        assertTrue(domainExceptionWithExclusion.buildCosmeticCss("https://sports.news.example.com/").contains(".ad-box"))
        assertTrue(domainExceptionWithExclusion.buildCosmeticCss("https://example.org/").contains(".ad-box"))

        val globalExceptionWithExclusion = FilterEngine(
            listOf(
                "##.ad-box",
                "~news.example.com#@#.ad-box",
            ),
        )
        assertTrue(globalExceptionWithExclusion.buildCosmeticCss("https://news.example.com/").contains(".ad-box"))
        assertFalse(globalExceptionWithExclusion.buildCosmeticCss("https://example.org/").contains(".ad-box"))
    }
}
