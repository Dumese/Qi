package com.dumese.qi.feature.browser

import com.dumese.qi.core.model.SearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchSuggestClientTest {
    @Test
    fun `builds urls and parses opensearch and duckduckgo responses`() {
        assertTrue(SearchSuggestClient.buildSuggestUrl(SearchEngine.Google, "kotlin")!!.contains("google.com"))
        assertTrue(SearchSuggestClient.buildSuggestUrl(SearchEngine.Bing, "kotlin")!!.contains("bing.com"))
        assertTrue(SearchSuggestClient.buildSuggestUrl(SearchEngine.DuckDuckGo, "kotlin")!!.contains("duckduckgo.com"))
        assertTrue(SearchSuggestClient.buildSuggestUrl(SearchEngine.Baidu, "kotlin")!!.contains("baidu.com"))
        assertNull(
            SearchSuggestClient.buildSuggestUrl(
                SearchEngine(id = 99L, name = "Custom", template = "https://custom.local/?q=%s", builtIn = false),
                "kotlin",
            ),
        )

        val openSearch = """["kotlin", ["kotlin", "kotlin coroutines", "kotlin compose", "kotlin coroutines"]]"""
        assertEquals(
            listOf("kotlin coroutines", "kotlin compose"),
            SearchSuggestClient.parseSuggestions(SearchEngine.Google, openSearch, "kotlin", limit = 5),
        )

        val ddgObjects = """[{"phrase":"kotlin"},{"phrase":"kotlin multiplatform"},{"phrase":"kotlin flow"}]"""
        assertEquals(
            listOf("kotlin multiplatform", "kotlin flow"),
            SearchSuggestClient.parseSuggestions(SearchEngine.DuckDuckGo, ddgObjects, "kotlin", limit = 5),
        )
    }
}
