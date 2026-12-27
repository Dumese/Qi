package com.dumese.qi

import android.view.WindowManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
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

        composeRule.onNodeWithContentDescription(str(TabsR.string.tabs_new_tab), useUnmergedTree = true)
            .performClick()
        waitForText(str(BrowserR.string.browser_incognito_title))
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
}
