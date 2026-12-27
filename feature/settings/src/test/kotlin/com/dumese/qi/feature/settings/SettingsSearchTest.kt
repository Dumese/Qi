package com.dumese.qi.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {

    private val sampleEntries = listOf(
        SearchableSettingEntry(
            id = SettingItemId.DefaultBrowser,
            groupTitle = "常规",
            title = "默认浏览器",
            subtitle = "点按将 Qi 设为默认浏览器",
        ),
        SearchableSettingEntry(
            id = SettingItemId.SearchEngine,
            groupTitle = "常规",
            title = "搜索引擎",
            subtitle = "Google",
        ),
        SearchableSettingEntry(
            id = SettingItemId.SearchSuggestions,
            groupTitle = "常规",
            title = "搜索词在线联想",
            subtitle = "仅在普通标签页显示搜索引擎联想词",
        ),
        SearchableSettingEntry(
            id = SettingItemId.ThemeMode,
            groupTitle = "外观",
            title = "主题模式",
            subtitle = "跟随系统",
        ),
        SearchableSettingEntry(
            id = SettingItemId.WebDark,
            groupTitle = "外观",
            title = "网页深色模式",
            subtitle = "跟随应用",
        ),
        SearchableSettingEntry(
            id = SettingItemId.BottomToolbar,
            groupTitle = "外观",
            title = "地址栏置于底部",
            subtitle = "大屏单手操作更顺手",
        ),
        SearchableSettingEntry(
            id = SettingItemId.AdBlock,
            groupTitle = "隐私与安全",
            title = "广告过滤",
            subtitle = "已开启 · 已加载 1200 条规则",
        ),
        SearchableSettingEntry(
            id = SettingItemId.ThirdPartyCookies,
            groupTitle = "隐私与安全",
            title = "阻止第三方 Cookie",
        ),
        SearchableSettingEntry(
            id = SettingItemId.IncognitoLock,
            groupTitle = "隐私与安全",
            title = "离开 Qi 时锁定无痕标签页",
            subtitle = "切回时需验证指纹、面容或设备锁屏密码",
        ),
        SearchableSettingEntry(
            id = SettingItemId.ExportBookmarks,
            groupTitle = "备份与恢复",
            title = "导出书签（HTML）",
        ),
        SearchableSettingEntry(
            id = SettingItemId.ImportBookmarks,
            groupTitle = "备份与恢复",
            title = "导入书签（HTML）",
        ),
        SearchableSettingEntry(
            id = SettingItemId.Proxy,
            groupTitle = "功能",
            title = "内置代理",
        ),
    )

    @Test
    fun `matches exact and substring queries with title highlight indices`() {
        val matches = SettingsFuzzyMatcher.search(sampleEntries, "深色")

        assertEquals(SettingItemId.WebDark, matches.first().entry.id)
        assertEquals(setOf(2, 3), matches.first().titleMatchIndices)
        assertTrue(matches.any { it.entry.id == SettingItemId.ThemeMode })
    }

    @Test
    fun `matches skipped character subsequence queries in Chinese`() {
        val matches = SettingsFuzzyMatcher.search(sampleEntries, "地底")

        assertEquals(listOf(SettingItemId.BottomToolbar), matches.map { it.entry.id })
        assertEquals(setOf(0, 5), matches.first().titleMatchIndices)
    }

    @Test
    fun `matches pinyin initials synonyms and subpage keywords for adblock`() {
        val byPinyin = SettingsFuzzyMatcher.search(sampleEntries, "gggl")
        val bySubpageKeyword = SettingsFuzzyMatcher.search(sampleEntries, "规则订阅")
        val byTrackingParam = SettingsFuzzyMatcher.search(sampleEntries, "utm")

        assertEquals(SettingItemId.AdBlock, byPinyin.first().entry.id)
        assertEquals(SettingItemId.AdBlock, bySubpageKeyword.first().entry.id)
        assertEquals(SettingItemId.AdBlock, byTrackingParam.first().entry.id)
    }

    @Test
    fun `tolerates typos via Damerau-Levenshtein distance`() {
        val adblockTypo = SettingsFuzzyMatcher.search(sampleEntries, "adblcok")
        val proxyTypo = SettingsFuzzyMatcher.search(sampleEntries, "proyx")
        val cookieTypo = SettingsFuzzyMatcher.search(sampleEntries, "cokie")

        assertTrue(adblockTypo.any { it.entry.id == SettingItemId.AdBlock })
        assertTrue(proxyTypo.any { it.entry.id == SettingItemId.Proxy })
        assertTrue(cookieTypo.any { it.entry.id == SettingItemId.ThirdPartyCookies })
    }

    @Test
    fun `requires all whitespace separated tokens to match`() {
        val matches = SettingsFuzzyMatcher.search(sampleEntries, "书签 导出")

        assertEquals(listOf(SettingItemId.ExportBookmarks), matches.map { it.entry.id })
    }

    @Test
    fun `ranks direct title matches above keyword only matches`() {
        val matches = SettingsFuzzyMatcher.search(sampleEntries, "代理")

        assertEquals(SettingItemId.Proxy, matches.first().entry.id)
    }

    @Test
    fun `matches new default browser search suggestions and incognito lock entries`() {
        val defaultBrowser = SettingsFuzzyMatcher.search(sampleEntries, "mrllq")
        val suggestions = SettingsFuzzyMatcher.search(sampleEntries, "autocomplete")
        val incognitoLock = SettingsFuzzyMatcher.search(sampleEntries, "指纹")

        assertEquals(SettingItemId.DefaultBrowser, defaultBrowser.first().entry.id)
        assertEquals(SettingItemId.SearchSuggestions, suggestions.first().entry.id)
        assertEquals(SettingItemId.IncognitoLock, incognitoLock.first().entry.id)
    }

    @Test
    fun `returns empty list for blank or unrelated queries`() {
        assertTrue(SettingsFuzzyMatcher.search(sampleEntries, "   ").isEmpty())
        assertTrue(SettingsFuzzyMatcher.search(sampleEntries, "zzzznotexist").isEmpty())
    }
}
