package com.dumese.qi.core.browser

import android.app.Activity
import android.graphics.Bitmap
import android.webkit.WebView
import com.dumese.qi.core.model.SearchEngine
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/** Manages multiple normal & incognito tabs, LRU WebView pool, thumbnails, and session restore. */
interface TabManager {
    val tabs: StateFlow<List<TabState>>
    val activeTabId: StateFlow<String>
    val activeTabState: StateFlow<TabState>
    val customViewState: StateFlow<CustomViewState?>
    val requests: SharedFlow<BrowserRequest>
    val tabCount: StateFlow<Int>
    val incognitoTabCount: StateFlow<Int>
    val incognitoIsolationLimited: StateFlow<Boolean>
    val incognitoBlockThirdPartyCookies: StateFlow<Boolean>
    val incognitoSessionEnded: SharedFlow<Unit>
    val blockedRequests: StateFlow<Map<String, List<BlockedRequestInfo>>>
    val faviconVersion: StateFlow<Int>
    val findState: StateFlow<FindInPageState>
    val recentlyClosedTabs: StateFlow<List<RecentlyClosedTab>>

    fun getOrCreateActiveWebView(): WebView
    fun attachToActivity(activity: Activity)
    fun detachFromActivity(activity: Activity)
    fun onActivityResume()
    fun onActivityPause()
    fun onAppBackground()
    fun onAppForeground()
    fun onTrimMemory()

    fun createTab(
        url: String = "",
        isIncognito: Boolean = false,
        parentId: String? = null,
        select: Boolean = true,
    ): String

    fun selectTab(tabId: String)
    fun switchToSection(isIncognito: Boolean): Boolean
    fun closeTab(tabId: String): Boolean
    fun undoCloseTab(): Boolean
    fun restoreRecentlyClosedTab(id: String): Boolean
    fun closeAllTabs(isIncognito: Boolean)
    fun setIncognitoBlockThirdPartyCookies(block: Boolean)
    fun assignTabGroup(tabId: String, groupId: String?)
    fun reorderTab(tabId: String, offset: Int): Boolean
    fun moveTabToStart(tabId: String): Boolean
    fun proceedPastSslError()

    fun captureActiveThumbnail()
    fun loadThumbnail(tabId: String, isIncognito: Boolean): Bitmap?
    fun loadFavicon(url: String, isIncognito: Boolean): Bitmap?
    fun switchTabByOffset(offset: Int): Boolean
    fun openFindInPage()
    fun closeFindInPage()
    fun findInPage(query: String)
    fun findNext(forward: Boolean)

    fun loadInput(input: String, searchEngine: SearchEngine)
    fun loadUrl(url: String)
    fun goHome()
    fun undoGoHome(): Boolean
    fun getActiveUserAgent(): String
    fun getCookiesForUrl(url: String, isIncognito: Boolean): String
    fun reload()
    fun stopLoading()
    fun toggleDesktopMode()
    suspend fun clearAllWebData(clearCookies: Boolean, clearCache: Boolean)
    fun goBack(): Boolean
    fun goForward(): Boolean
    fun getBackHistory(): List<BackHistoryItem>
    fun navigateHistoryBySteps(steps: Int)
    fun hideCustomView()
    fun recoverFromCrash()
}
