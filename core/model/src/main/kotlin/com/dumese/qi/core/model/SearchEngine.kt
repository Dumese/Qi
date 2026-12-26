package com.dumese.qi.core.model

import kotlinx.serialization.Serializable
import java.util.Locale

@Serializable
data class SearchEngine(
    val id: Long,
    val name: String,
    val template: String,
    val builtIn: Boolean = true,
) {
    companion object {
        val Google = SearchEngine(
            id = 1L,
            name = "Google",
            template = "https://www.google.com/search?q=%s",
        )
        val Bing = SearchEngine(
            id = 2L,
            name = "Bing",
            template = "https://www.bing.com/search?q=%s",
        )
        val DuckDuckGo = SearchEngine(
            id = 3L,
            name = "DuckDuckGo",
            template = "https://duckduckgo.com/?q=%s",
        )
        val Baidu = SearchEngine(
            id = 4L,
            name = "百度",
            template = "https://www.baidu.com/s?wd=%s",
        )
        val Startpage = SearchEngine(
            id = 5L,
            name = "Startpage",
            template = "https://www.startpage.com/sp/search?query=%s",
        )

        val BuiltIn: List<SearchEngine> = listOf(
            Google,
            Bing,
            DuckDuckGo,
            Baidu,
            Startpage,
        )

        fun defaultForLocale(locale: Locale = Locale.getDefault()): SearchEngine {
            return if (locale.language == "zh" && locale.country == "CN") {
                Bing
            } else {
                Google
            }
        }

        fun findById(id: Long): SearchEngine =
            BuiltIn.firstOrNull { it.id == id } ?: defaultForLocale()
    }
}
