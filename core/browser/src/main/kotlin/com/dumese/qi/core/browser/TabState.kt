package com.dumese.qi.core.browser

import android.content.Intent
import android.net.Uri
import android.view.View
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import com.dumese.qi.core.model.ProxyMode
import com.dumese.qi.core.model.ProxyRuntimeState
import com.dumese.qi.core.model.SiteSetting
import com.dumese.qi.core.model.TabSessionRecord
import com.dumese.qi.core.model.UserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

enum class SecurityState {
    None,
    Secure,
    Insecure,
    Error,
}

data class TabState(
    val id: String = "default",
    val url: String = "",
    val title: String = "",
    val parentId: String? = null,
    val groupId: String? = null,
    val lastActiveAt: Long = System.currentTimeMillis(),
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val securityState: SecurityState = SecurityState.None,
    val isCrashed: Boolean = false,
    val sslErrorUrl: String? = null,
    val sslErrorMessage: String? = null,
    val sslErrorFingerprint: String? = null,
    val loadErrorUrl: String? = null,
    val loadErrorMessage: String? = null,
    val isIncognito: Boolean = false,
    val isDesktopMode: Boolean = false,
    val isLocationSpoofed: Boolean = false,
    val blockedCount: Int = 0,
    val thumbnailVersion: Int = 0,
    val themeColorArgb: Int? = null,
) {
    val isNewTab: Boolean get() = url.isBlank()
}

data class BackHistoryItem(
    val indexOffset: Int,
    val title: String,
    val url: String,
)

data class FindInPageState(
    val isActive: Boolean = false,
    val query: String = "",
    val activeMatchOrdinal: Int = 0,
    val numberOfMatches: Int = 0,
)

data class RecentlyClosedTab(
    val id: String,
    val url: String,
    val title: String,
    val closedAt: Long,
)

data class BlockedRequestInfo(
    val url: String,
    val host: String,
    val timestamp: Long = System.currentTimeMillis(),
)

class CustomViewState(
    val view: View,
    val callback: WebChromeClient.CustomViewCallback?,
)

interface TabSessionPersistence {
    suspend fun loadTabs(): List<TabSessionRecord>
    suspend fun saveTabs(tabs: List<TabSessionRecord>)
    suspend fun shouldRestoreTabsOnLaunch(): Boolean
}

interface HistoryRecorder {
    suspend fun recordVisit(url: String, title: String)
}

data class ProxyBridgeState(
    val runtimeState: ProxyRuntimeState = ProxyRuntimeState.Stopped,
    val mode: ProxyMode = ProxyMode.Rule,
    val activePort: Int? = null,
)

interface BrowserRuntimeConfigProvider {
    val userSettings: Flow<UserSettings>
    val siteSettings: Flow<List<SiteSetting>>
    val proxyState: StateFlow<ProxyBridgeState>
    val webRtcAntiLeakJs: String
}

enum class LongPressTargetType {
    Link,
    Image,
    ImageLink,
}

sealed interface BrowserRequest {
    data class ExternalApp(
        val url: String,
        val intent: Intent,
        val appLabel: String,
        val host: String = "",
        val allowRemember: Boolean = true,
        val isIncognito: Boolean = false,
    ) : BrowserRequest

    data class LongPress(
        val type: LongPressTargetType,
        val url: String,
        val imageUrl: String = "",
        val isIncognito: Boolean = false,
    ) : BrowserRequest

    data class FileChooser(
        val filePathCallback: ValueCallback<Array<Uri>>,
        val fileChooserParams: WebChromeClient.FileChooserParams,
    ) : BrowserRequest

    data class WebPermission(
        val origin: String,
        val resources: List<String>,
        val request: PermissionRequest,
        val isIncognito: Boolean = false,
    ) : BrowserRequest

    data class Geolocation(
        val origin: String,
        val callback: GeolocationPermissions.Callback,
    ) : BrowserRequest

    data class Download(
        val url: String,
        val userAgent: String,
        val contentDisposition: String,
        val mimeType: String,
        val contentLength: Long,
        val cookie: String = "",
        val referer: String = "",
        val isIncognito: Boolean = false,
    ) : BrowserRequest

    data class Message(
        val text: String,
    ) : BrowserRequest
}
