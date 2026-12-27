package com.dumese.qi

import android.view.WindowManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dumese.qi.feature.browser.R as BrowserR
import com.dumese.qi.feature.downloads.R as DownloadsR
import com.dumese.qi.feature.proxy.R as ProxyR
import com.dumese.qi.feature.settings.R as SettingsR
import com.dumese.qi.feature.tabs.R as TabsR
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 覆盖核心导航与关键修复回归（无痕 FLAG_SECURE、手动代理节点 tag 与删光停止、
 * 下载已取消分页、站点设置入口）的端到端 Compose UI 测试。
 */
@RunWith(AndroidJUnit4::class)
class QiCoreUiTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun str(resId: Int, vararg args: Any): String =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(resId, *args)

    private fun hasSecureFlag(): Boolean {
        var secured = false
        composeRule.runOnIdle {
            secured = (composeRule.activity.window.attributes.flags and
                WindowManager.LayoutParams.FLAG_SECURE) != 0
        }
        return secured
    }

    private fun waitForText(text: String, substring: Boolean = false, timeoutMs: Long = 10_000L) {
        composeRule.waitUntil(timeoutMillis = timeoutMs) {
            composeRule.onAllNodesWithText(text, substring = substring, useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForContentDescription(
        desc: String,
        timeoutMs: Long = 10_000L,
    ) {
        composeRule.waitUntil(timeoutMillis = timeoutMs) {
            composeRule.onAllNodesWithContentDescription(desc, useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun openMoreMenu() {
        val moreDesc = str(BrowserR.string.browser_more)
        waitForContentDescription(moreDesc)
        composeRule.onNodeWithContentDescription(moreDesc, useUnmergedTree = true).performClick()
        waitForText(str(BrowserR.string.browser_settings))
    }

    private fun openTabSwitcherFromBrowser() {
        val tabManager = composeRule.activity.tabManager
        val count = if (tabManager.activeTabState.value.isIncognito) {
            tabManager.incognitoTabCount.value
        } else {
            tabManager.tabCount.value
        }
        val countText = count.coerceAtMost(99).toString()
        waitForText(countText)
        composeRule.onAllNodesWithText(countText, useUnmergedTree = true).onFirst().performClick()
        waitForContentDescription(str(TabsR.string.tabs_more_options))
    }

    @Test
    fun incognitoTabViaSwitcher_keepsSecureFlagAndClearsOnNormalReturn() {
        val incognitoCountDesc = str(
            TabsR.string.tabs_incognito_count,
            composeRule.activity.tabManager.incognitoTabCount.value,
        )
        openTabSwitcherFromBrowser()

        composeRule.onNode(hasContentDescription(incognitoCountDesc), useUnmergedTree = true)
            .performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) { hasSecureFlag() }
        assertTrue("Expected FLAG_SECURE in incognito section", hasSecureFlag())

        // 无痕空态展示主 CTA 按钮，可直接新建无痕标签页
        val incognitoCta = str(TabsR.string.tabs_new_incognito_cta)
        waitForText(incognitoCta)
        composeRule.onNodeWithText(incognitoCta).performClick()
        waitForText(str(BrowserR.string.browser_incognito_title))
        composeRule.onNodeWithText(str(BrowserR.string.browser_incognito_not_saved_title)).assertIsDisplayed()
        composeRule.onNodeWithText(str(BrowserR.string.browser_incognito_visible_title)).assertIsDisplayed()
        composeRule.onNodeWithText(str(BrowserR.string.browser_incognito_block_cookies)).assertIsDisplayed()
        composeRule.onNodeWithText(str(BrowserR.string.browser_incognito_screenshot_blocked)).assertIsDisplayed()
        assertTrue("Expected FLAG_SECURE after returning to new incognito tab", hasSecureFlag())

        // 切回普通标签后应解除防截屏，并关闭本次新建的无痕标签恢复现场
        openTabSwitcherFromBrowser()
        val normalCountText = composeRule.activity.tabManager.tabCount.value.coerceAtMost(99).toString()
        composeRule.onAllNodesWithText(normalCountText, useUnmergedTree = true).onFirst().performClick()
        composeRule.waitForIdle()
        val normalTab = composeRule.activity.tabManager.tabs.value.first { !it.isIncognito }
        val normalCardLabel = normalTab.title.ifBlank {
            normalTab.url.ifBlank { str(TabsR.string.tabs_new_tab) }
        }
        composeRule.onAllNodesWithText(normalCardLabel, useUnmergedTree = true)
            .onFirst().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) { !hasSecureFlag() }
        assertFalse("Expected FLAG_SECURE cleared on normal tab", hasSecureFlag())

        composeRule.runOnIdle {
            composeRule.activity.tabManager.closeAllTabs(isIncognito = true)
        }
    }

    @Test
    fun proxyManualNode_renameEnableAndDeleteLastStopsProxy() {
        val nodeName = "UiTestSocks"
        openMoreMenu()
        composeRule.onNodeWithText(str(BrowserR.string.browser_proxy)).performClick()
        waitForText(str(ProxyR.string.proxy_title))

        composeRule.onNodeWithContentDescription(str(ProxyR.string.proxy_add), useUnmergedTree = true)
            .performClick()
        waitForText(str(ProxyR.string.proxy_manual_node))
        composeRule.onNodeWithText(str(ProxyR.string.proxy_manual_node)).performClick()

        val nameLabel = str(ProxyR.string.proxy_sub_name)
        waitForText(nameLabel)
        composeRule.onNodeWithText(nameLabel).performTextInput(nodeName)
        composeRule.onNodeWithText("ss:// vmess:// vless:// trojan:// hy2:// tuic://")
            .performTextInput("socks5://127.0.0.1:1080")
        composeRule.onNodeWithText(str(ProxyR.string.proxy_save)).performClick()

        waitForText(nodeName)
        composeRule.onNodeWithText(nodeName).performClick()
        composeRule.onNode(isToggleable()).performClick()

        waitForText(str(ProxyR.string.proxy_status_on))
        composeRule.onNodeWithText(str(ProxyR.string.proxy_status_error)).assertDoesNotExist()

        composeRule.onNodeWithContentDescription(str(ProxyR.string.proxy_more_options), useUnmergedTree = true)
            .performClick()
        waitForText(str(ProxyR.string.proxy_delete))
        composeRule.onNodeWithText(str(ProxyR.string.proxy_delete)).performClick()
        waitForText(str(ProxyR.string.proxy_empty_nodes))
        waitForText(str(ProxyR.string.proxy_status_off))
        composeRule.onNodeWithText(str(ProxyR.string.proxy_status_off)).assertIsDisplayed()
    }

    @Test
    fun downloadsScreen_showsCancelledTabAndSwitchesSelection() {
        openMoreMenu()
        // 主菜单已去掉重复的「下载」列表行，从顶部快捷图标栏进入
        val downloadsLabel = str(BrowserR.string.browser_downloads)
        composeRule.onAllNodesWithText(downloadsLabel, useUnmergedTree = true)
            .fetchSemanticsNodes().let { nodes ->
                assertTrue("Expected no duplicate Downloads text row in more menu", nodes.isEmpty())
            }
        composeRule.onNodeWithContentDescription(downloadsLabel, useUnmergedTree = true).performClick()
        waitForText(str(DownloadsR.string.downloads_title))

        val cancelledLabel = str(DownloadsR.string.downloads_tab_cancelled)
        val cancelledChip = hasText(cancelledLabel, substring = true) and hasClickAction()
        composeRule.onNode(cancelledChip).assertIsDisplayed()
        composeRule.onNodeWithText(str(DownloadsR.string.downloads_tab_completed), substring = true)
            .assertIsDisplayed()

        composeRule.onNode(cancelledChip).performClick()
        composeRule.onNode(cancelledChip).assertIsSelected()
        waitForText(str(DownloadsR.string.downloads_empty_cancelled))
    }

    @Test
    fun settingsNavigation_opensSiteSettingsAndAddsManualSite() {
        val siteSettingsTitle = str(SettingsR.string.settings_site_settings)
        val addSiteLabel = str(SettingsR.string.settings_site_add)
        val testHost = "uitest-site.example"
        openMoreMenu()
        composeRule.onNodeWithText(str(BrowserR.string.browser_settings)).performClick()
        waitForText(str(SettingsR.string.settings_title))

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(siteSettingsTitle))
        composeRule.onNodeWithText(siteSettingsTitle).performClick()
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithText(str(SettingsR.string.settings_title), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithText(siteSettingsTitle).assertIsDisplayed()

        composeRule.onNodeWithContentDescription(addSiteLabel, useUnmergedTree = true).performClick()
        val hostHint = str(SettingsR.string.settings_site_host_hint)
        waitForText(hostHint)
        composeRule.onNodeWithText(hostHint).performTextInput(testHost)
        composeRule.onNodeWithText(str(SettingsR.string.settings_save)).performClick()
        // 保存后直接打开该站点编辑对话框，滚到底部点击删除清理测试数据
        waitForText(str(SettingsR.string.settings_delete))
        composeRule.onNodeWithText(str(SettingsR.string.settings_delete))
            .performScrollTo()
            .performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText(str(SettingsR.string.settings_delete), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        }

        composeRule.onNodeWithContentDescription(str(SettingsR.string.settings_back), useUnmergedTree = true)
            .performClick()
        waitForText(str(SettingsR.string.settings_title))
    }

    @Test
    fun settings_bottomToolbarToggleAndRestore() {
        val bottomToolbarTitle = str(SettingsR.string.settings_bottom_toolbar)
        openMoreMenu()
        composeRule.onNodeWithText(str(BrowserR.string.browser_settings)).performClick()
        waitForText(str(SettingsR.string.settings_title))

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(bottomToolbarTitle))
        composeRule.onNodeWithText(bottomToolbarTitle).performClick()
        composeRule.waitForIdle()
        // 恢复默认顶部栏，避免影响后续测试
        composeRule.onNodeWithText(bottomToolbarTitle).performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun settings_fuzzySearchAndAdBlockSubpage() {
        val searchHint = str(SettingsR.string.settings_search_hint)
        val searchClear = str(SettingsR.string.settings_search_clear)
        val adBlockTitle = str(SettingsR.string.settings_adblock_title)
        val adBlockSwitch = str(SettingsR.string.settings_adblock)
        val trackingSwitch = str(SettingsR.string.settings_tracking_protection)
        val filterListsSection = str(SettingsR.string.settings_filter_lists)
        val languageTitle = str(SettingsR.string.settings_language)

        openMoreMenu()
        composeRule.onNodeWithText(str(BrowserR.string.browser_settings)).performClick()
        waitForText(str(SettingsR.string.settings_title))
        composeRule.onNodeWithText(searchHint).assertIsDisplayed()

        // 验证带拼写容错的模糊搜索能精准命中广告过滤入口并过滤无关项
        composeRule.onNode(hasSetTextAction()).performTextInput("adblcok")
        waitForText(adBlockTitle)
        composeRule.onNodeWithText(adBlockTitle).assertIsDisplayed()
        composeRule.onNodeWithText(languageTitle).assertDoesNotExist()

        // 进入广告过滤二级子页，确认拦截开关、跟踪参数清理与过滤规则订阅已汇聚同页
        composeRule.onNodeWithText(adBlockTitle).performClick()
        waitForText(adBlockSwitch)
        composeRule.onNodeWithText(adBlockSwitch).assertIsDisplayed()
        composeRule.onNodeWithText(trackingSwitch).assertIsDisplayed()
        composeRule.onNodeWithText(filterListsSection).assertIsDisplayed()

        // 验证子页内开关可正常切换并恢复
        composeRule.onNodeWithText(adBlockSwitch).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(adBlockSwitch).performClick()
        composeRule.waitForIdle()

        // 返回设置页后清除搜索词，验证完整设置列表恢复
        composeRule.onNodeWithContentDescription(str(SettingsR.string.settings_back), useUnmergedTree = true)
            .performClick()
        waitForText(str(SettingsR.string.settings_title))
        composeRule.onNodeWithContentDescription(searchClear, useUnmergedTree = true).performClick()
        waitForText(languageTitle)
        composeRule.onNodeWithText(languageTitle).assertIsDisplayed()
    }

    @Test
    fun settings_newEntriesFilterPresetsAndClearDataStats() {
        val defaultBrowserTitle = str(SettingsR.string.settings_default_browser)
        val searchSuggestTitle = str(SettingsR.string.settings_search_suggestions)
        val incognitoLockTitle = str(SettingsR.string.settings_incognito_lock)
        val adBlockTitle = str(SettingsR.string.settings_adblock_title)
        val filterAddDesc = str(SettingsR.string.settings_filter_add)
        val filterPresetsTitle = str(SettingsR.string.settings_filter_presets)
        val clearDataTitle = str(SettingsR.string.settings_clear_data)

        openMoreMenu()
        composeRule.onNodeWithText(str(BrowserR.string.browser_settings)).performClick()
        waitForText(str(SettingsR.string.settings_title))

        composeRule.onNodeWithText(defaultBrowserTitle).assertIsDisplayed()
        composeRule.onNodeWithText(searchSuggestTitle).assertIsDisplayed()

        // 验证模糊搜索命中无痕锁定开关
        composeRule.onNode(hasSetTextAction()).performTextInput("指纹")
        waitForText(incognitoLockTitle)
        composeRule.onNodeWithText(incognitoLockTitle).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(str(SettingsR.string.settings_search_clear), useUnmergedTree = true)
            .performClick()

        // 验证广告过滤添加规则弹窗内置精选规则预设
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(adBlockTitle))
        composeRule.onNodeWithText(adBlockTitle).performClick()
        waitForContentDescription(filterAddDesc)
        composeRule.onNodeWithContentDescription(filterAddDesc, useUnmergedTree = true).performClick()
        waitForText(filterPresetsTitle)
        composeRule.onNodeWithText(filterPresetsTitle).assertIsDisplayed()
        composeRule.onNodeWithText("AdGuard Base").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(str(SettingsR.string.settings_cancel)).performScrollTo().performClick()
        composeRule.onNodeWithContentDescription(str(SettingsR.string.settings_back), useUnmergedTree = true)
            .performClick()

        // 验证清除浏览数据面板加载并展示缓存/条目统计
        waitForText(str(SettingsR.string.settings_title))
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(clearDataTitle))
        composeRule.onNodeWithText(clearDataTitle).performClick()
        waitForText(str(SettingsR.string.settings_clear_cache), substring = true)
        composeRule.onNodeWithText(str(SettingsR.string.settings_clear_confirm)).assertIsDisplayed()
        composeRule.onNodeWithText(str(SettingsR.string.settings_cancel)).performClick()
    }

    @Test
    fun ntp_addAndUnpinCustomShortcut() {
        val addShortcutLabel = str(BrowserR.string.browser_add_shortcut)
        val nameHint = str(BrowserR.string.browser_shortcut_name_hint)
        val urlHint = str(BrowserR.string.browser_shortcut_url_hint)
        val saveLabel = str(BrowserR.string.browser_shortcut_save)
        val unpinLabel = str(BrowserR.string.browser_unpin_shortcut)
        val customTitle = "QiShortcutTest"

        waitForText(addShortcutLabel)
        composeRule.onNodeWithText(addShortcutLabel).performClick()
        waitForText(nameHint)
        composeRule.onNodeWithText(nameHint).performTextInput(customTitle)
        composeRule.onNodeWithText(urlHint).performTextInput("shortcut.example")
        composeRule.onNodeWithText(saveLabel).performClick()

        waitForText(customTitle)
        composeRule.onNodeWithText(customTitle).assertIsDisplayed()

        // 长按固定快捷方式并取消固定以还原测试环境
        composeRule.onNodeWithText(customTitle).performTouchInput { longClick() }
        waitForText(unpinLabel)
        composeRule.onNodeWithText(unpinLabel).performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText(customTitle, useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        }
    }
}
