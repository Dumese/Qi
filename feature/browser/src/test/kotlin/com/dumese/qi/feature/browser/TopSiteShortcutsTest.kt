package com.dumese.qi.feature.browser

import com.dumese.qi.core.model.HistoryEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class TopSiteShortcutsTest {
    @Test
    fun `aggregates by host filters hidden and respects limit`() {
        val entries = listOf(
            HistoryEntry(id = 1, url = "https://www.example.com/a", title = "Example A", visitCount = 2, lastVisitAt = 100L),
            HistoryEntry(id = 2, url = "https://example.com/b", title = "Example B", visitCount = 5, lastVisitAt = 200L),
            HistoryEntry(id = 3, url = "https://hidden.test/", title = "Hidden", visitCount = 99, lastVisitAt = 300L),
            HistoryEntry(id = 4, url = "https://docs.test/home", title = "Docs", visitCount = 4, lastVisitAt = 250L),
            HistoryEntry(id = 5, url = "about:blank", title = "Blank", visitCount = 50, lastVisitAt = 400L),
        )

        val result = buildTopSiteShortcuts(
            entries = entries,
            hiddenHosts = setOf("HIDDEN.TEST"),
            limit = 8,
        )

        assertEquals(listOf("example.com", "docs.test"), result.map { it.host })
        assertEquals(7, result[0].visitCount)
        assertEquals("https://example.com/b", result[0].url)
        assertEquals("Example B", result[0].title)
    }

    @Test
    fun `caps shortcuts at requested limit sorted by total visits then recency`() {
        val entries = (1..10).map { idx ->
            HistoryEntry(
                id = idx.toLong(),
                url = "https://site$idx.test/",
                title = "Site $idx",
                visitCount = if (idx <= 2) 3 else 1,
                lastVisitAt = idx.toLong() * 10L,
            )
        }

        val result = buildTopSiteShortcuts(entries, hiddenHosts = emptySet(), limit = 8)
        assertEquals(8, result.size)
        assertEquals("site2.test", result[0].host)
        assertEquals("site1.test", result[1].host)
        assertEquals("site10.test", result[2].host)
    }
}
