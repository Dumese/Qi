package com.dumese.qi.core.browser

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.MutableContextWrapper
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Parcel
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.ScriptHandler
import androidx.webkit.ServiceWorkerClientCompat
import androidx.webkit.ServiceWorkerControllerCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.dumese.qi.core.adblock.AdBlockEngine
import com.dumese.qi.core.adblock.AdResourceType
import com.dumese.qi.core.common.dispatcher.IoDispatcher
import com.dumese.qi.core.common.dispatcher.MainDispatcher
import com.dumese.qi.core.common.url.ResolvedInput
import com.dumese.qi.core.common.url.UrlResolver
import com.dumese.qi.core.location.LocationSpoofer
import com.dumese.qi.core.location.SiteLocationRule
import com.dumese.qi.core.model.ProxyMode
import com.dumese.qi.core.model.ProxyRuntimeState
import com.dumese.qi.core.model.SearchEngine
import com.dumese.qi.core.model.SiteSetting
import com.dumese.qi.core.model.TabSessionRecord
import com.dumese.qi.core.model.UserSettings
import com.dumese.qi.core.sniffer.ResourceSniffer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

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
    fun closeTab(tabId: String): Boolean
    fun undoCloseTab(): Boolean
    fun closeAllTabs(isIncognito: Boolean)

    fun captureActiveThumbnail()
    fun loadThumbnail(tabId: String, isIncognito: Boolean): Bitmap?

    fun loadInput(input: String, searchEngine: SearchEngine)
    fun loadUrl(url: String)
    fun goHome()
    fun reload()
    fun stopLoading()
    fun toggleDesktopMode()
    fun clearAllWebData(clearCookies: Boolean, clearCache: Boolean)
    fun goBack(): Boolean
    fun goForward(): Boolean
    fun getBackHistory(): List<BackHistoryItem>
    fun navigateHistoryBySteps(steps: Int)
    fun hideCustomView()
    fun recoverFromCrash()
}

private data class ClosedTabSnapshot(
    val state: TabState,
    val stateBlob: ByteArray?,
    val index: Int,
)

@Singleton
class MultiTabManager @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val webViewFactory: WebViewFactory,
    private val thumbnailStore: ThumbnailStore,
    private val sessionPersistence: TabSessionPersistence,
    private val historyRecorder: HistoryRecorder,
    private val runtimeConfig: BrowserRuntimeConfigProvider,
    private val adBlockEngine: AdBlockEngine,
    private val resourceSniffer: ResourceSniffer,
    private val locationSpoofer: LocationSpoofer,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @param:MainDispatcher private val mainDispatcher: CoroutineDispatcher,
) : TabManager {

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val contextWrapper = MutableContextWrapper(appContext)
    private var attachedActivity: Activity? = null

    @Volatile
    private var currentSettings: UserSettings = UserSettings()

    @Volatile
    private var siteSettingsMap: Map<String, SiteSetting> = emptyMap()

    @Volatile
    private var currentProxyState: ProxyBridgeState = ProxyBridgeState()

    private val locationScriptHandlers = mutableMapOf<String, ScriptHandler>()
    private val webrtcScriptHandlers = mutableMapOf<String, ScriptHandler>()
    private val cosmeticScriptHandlers = mutableMapOf<String, ScriptHandler>()

    private val maxActiveWebViews: Int by lazy {
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        if (am?.isLowRamDevice == true || (am?.memoryClass ?: 256) <= 128) 2 else 3
    }

    private val webViews = LinkedHashMap<String, WebView>(4, 0.75f, true)
    private val savedStateBlobs = mutableMapOf<String, ByteArray>()
    private var lastClosedTab: ClosedTabSnapshot? = null
    private var persistJob: Job? = null

    private val initialTab = TabState(id = newTabId())
    private val _tabs = MutableStateFlow(listOf(initialTab))
    override val tabs: StateFlow<List<TabState>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow(initialTab.id)
    override val activeTabId: StateFlow<String> = _activeTabId.asStateFlow()

    private val _activeTabState = MutableStateFlow(initialTab)
    override val activeTabState: StateFlow<TabState> = _activeTabState.asStateFlow()

    private val _customViewState = MutableStateFlow<CustomViewState?>(null)
    override val customViewState: StateFlow<CustomViewState?> = _customViewState.asStateFlow()

    private val _requests = MutableSharedFlow<BrowserRequest>(extraBufferCapacity = 16)
    override val requests: SharedFlow<BrowserRequest> = _requests.asSharedFlow()

    private val _tabCount = MutableStateFlow(1)
    override val tabCount: StateFlow<Int> = _tabCount.asStateFlow()

    private val _incognitoTabCount = MutableStateFlow(0)
    override val incognitoTabCount: StateFlow<Int> = _incognitoTabCount.asStateFlow()

    private val _incognitoIsolationLimited = MutableStateFlow(!webViewFactory.supportsMultiProfile)
    override val incognitoIsolationLimited: StateFlow<Boolean> = _incognitoIsolationLimited.asStateFlow()

    init {
        installServiceWorkerInterceptor()
        observeRuntimeConfigs()
        restoreSessionIfEnabled()
    }

    private fun installServiceWorkerInterceptor() {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_BASIC_USAGE) ||
            !WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_SHOULD_INTERCEPT_REQUEST)
        ) {
            return
        }
        runCatching {
            val controller = ServiceWorkerControllerCompat.getInstance()
            controller.setServiceWorkerClient(
                object : ServiceWorkerClientCompat() {
                    override fun shouldInterceptRequest(request: WebResourceRequest): WebResourceResponse? {
                        val url = request.url?.toString().orEmpty()
                        if (url.isEmpty() || (!url.startsWith("http://") && !url.startsWith("https://"))) {
                            return null
                        }
                        val activeState = _activeTabState.value
                        val accept = request.requestHeaders?.get("Accept")
                            ?: request.requestHeaders?.get("accept")
                            ?: ""
                        if (adBlockEngine.shouldBlock(url, activeState.url, AdResourceType.Other)) {
                            updateTab(activeState.id) { it.copy(blockedCount = it.blockedCount + 1) }
                            return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                        }
                        resourceSniffer.observeRequest(
                            tabId = activeState.id,
                            url = url,
                            mimeType = accept.substringBefore(',').trim(),
                            pageUrl = activeState.url,
                            referer = activeState.url,
                            headers = request.requestHeaders.orEmpty(),
                        )
                        return null
                    }
                },
            )
        }
    }

    private fun observeRuntimeConfigs() {
        scope.launch {
            runtimeConfig.userSettings.collect { settings ->
                val prev = currentSettings
                currentSettings = settings
                adBlockEngine.setEnabled(settings.adBlockEnabled)
                adBlockEngine.setTrackingProtectionEnabled(settings.trackingProtection)
                val settingsChanged = prev.safeBrowsing != settings.safeBrowsing ||
                    prev.blockThirdPartyCookies != settings.blockThirdPartyCookies ||
                    prev.webDarkMode != settings.webDarkMode ||
                    prev.webRtcLeakProtection != settings.webRtcLeakProtection
                if (settingsChanged) {
                    withContext(mainDispatcher) {
                        applyPoliciesToAllWebViews()
                    }
                }
            }
        }
        scope.launch {
            runtimeConfig.siteSettings.collect { list ->
                val prevHosts = siteSettingsMap.keys
                val nextMap = list.associateBy { it.host.lowercase() }
                siteSettingsMap = nextMap
                prevHosts.forEach { oldHost ->
                    if (oldHost !in nextMap) {
                        adBlockEngine.setSiteWhitelisted(oldHost, false)
                    }
                }
                nextMap.forEach { (host, setting) ->
                    adBlockEngine.setSiteWhitelisted(host, !setting.adBlockEnabled)
                }
                withContext(mainDispatcher) {
                    applyPoliciesToAllWebViews()
                }
            }
        }
        scope.launch {
            runtimeConfig.proxyState.collect { state ->
                currentProxyState = state
                withContext(mainDispatcher) {
                    applyWebViewProxyOverride(state)
                    applyWebRtcScriptsToAllWebViews()
                }
            }
        }
        scope.launch {
            locationSpoofer.configVersion.collect {
                withContext(mainDispatcher) {
                    applyLocationScriptsToAllWebViews()
                    val activeHost = UrlResolver.extractHost(_activeTabState.value.url)
                    updateTab(_activeTabId.value) {
                        it.copy(isLocationSpoofed = locationSpoofer.isSpoofingActiveForHost(activeHost))
                    }
                }
            }
        }
    }

    private fun applyWebViewProxyOverride(state: ProxyBridgeState) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) return
        val controller = ProxyController.getInstance()
        val port = state.activePort
        val shouldProxy = state.runtimeState == ProxyRuntimeState.Running &&
            state.mode != ProxyMode.Direct &&
            port != null
        runCatching {
            if (shouldProxy && port != null) {
                val config = ProxyConfig.Builder()
                    .addProxyRule("socks://127.0.0.1:$port")
                    .addBypassRule("localhost")
                    .addBypassRule("127.*")
                    .addBypassRule("10.*")
                    .addBypassRule("192.168.*")
                    .addBypassRule("172.16.*")
                    .addBypassRule("<-loopback>")
                    .build()
                controller.setProxyOverride(config, { it.run() }, {})
            } else {
                controller.clearProxyOverride({ it.run() }, {})
            }
        }
    }

    private fun applyPoliciesToAllWebViews() {
        val settings = currentSettings
        webViews.forEach { (tabId, wv) ->
            val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return@forEach
            val host = UrlResolver.extractHost(tab.url).lowercase()
            val siteSetting = siteSettingsMap[host]
            webViewFactory.applySafeBrowsing(wv, settings.safeBrowsing)
            webViewFactory.applyThirdPartyCookies(wv, tab.isIncognito, settings.blockThirdPartyCookies)
            webViewFactory.applyWebDarkMode(wv, settings.webDarkMode, siteSetting?.forceDark)
            val effectiveDesktop = siteSetting?.desktopMode ?: tab.isDesktopMode
            webViewFactory.applyDesktopMode(wv, effectiveDesktop, appContext)
            applyWebRtcScript(tabId, wv)
        }
    }

    private fun applyWebRtcScriptsToAllWebViews() {
        webViews.forEach { (tabId, wv) -> applyWebRtcScript(tabId, wv) }
    }

    private fun applyWebRtcScript(tabId: String, webView: WebView) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        webrtcScriptHandlers.remove(tabId)?.remove()
        val shouldProtect = currentSettings.webRtcLeakProtection &&
            currentProxyState.runtimeState == ProxyRuntimeState.Running &&
            currentProxyState.mode != ProxyMode.Direct
        if (shouldProtect) {
            runCatching {
                val handler = WebViewCompat.addDocumentStartJavaScript(
                    webView,
                    runtimeConfig.webRtcAntiLeakJs,
                    setOf("*"),
                )
                webrtcScriptHandlers[tabId] = handler
            }
        }
    }

    private fun applyLocationScriptsToAllWebViews() {
        webViews.forEach { (tabId, wv) -> applyLocationScript(tabId, wv) }
    }

    private fun applyLocationScript(tabId: String, webView: WebView) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        locationScriptHandlers.remove(tabId)?.remove()
        val script = locationSpoofer.currentScript() ?: return
        runCatching {
            val handler = WebViewCompat.addDocumentStartJavaScript(webView, script, setOf("*"))
            locationScriptHandlers[tabId] = handler
        }
    }

    private fun applyCosmeticScriptForUrl(tabId: String, webView: WebView, url: String) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        cosmeticScriptHandlers.remove(tabId)?.remove()
        val css = adBlockEngine.getCosmeticCss(url)
        if (css.isBlank()) return
        val escaped = css.replace("\\", "\\\\").replace("'", "\\'")
        val js = "(function(){function inject(){if(document.getElementById('__qi_ab_css'))return;var s=document.createElement('style');s.id='__qi_ab_css';s.textContent='$escaped';(document.head||document.documentElement).appendChild(s);}if(document.head||document.documentElement){inject();}else{document.addEventListener('DOMContentLoaded',inject);}})();"
        runCatching {
            val host = UrlResolver.extractHost(url)
            val rules = if (host.isNotBlank() && !host.contains('/')) setOf("https://$host", "http://$host", "*") else setOf("*")
            val handler = WebViewCompat.addDocumentStartJavaScript(webView, js, rules)
            cosmeticScriptHandlers[tabId] = handler
        }
    }

    private fun restoreSessionIfEnabled() {
        scope.launch {
            val shouldRestore = runCatching { sessionPersistence.shouldRestoreTabsOnLaunch() }
                .getOrDefault(true)
            if (!shouldRestore) return@launch
            val records = runCatching { sessionPersistence.loadTabs() }.getOrDefault(emptyList())
            if (records.isEmpty()) return@launch

            val restoredTabs = records.map { rec ->
                rec.stateBlob?.let { savedStateBlobs[rec.id] = it }
                TabState(
                    id = rec.id,
                    url = rec.url,
                    title = rec.title,
                    parentId = rec.parentId,
                    groupId = rec.groupId,
                    lastActiveAt = rec.lastActiveAt,
                    securityState = securityStateFor(rec.url),
                    isIncognito = false,
                    isDesktopMode = rec.isDesktopMode,
                )
            }
            val currentTabs = _tabs.value
            // Only replace the untouched initial blank tab
            if (currentTabs.size == 1 && currentTabs.first().isNewTab && !currentTabs.first().isIncognito) {
                val active = restoredTabs.maxByOrNull { it.lastActiveAt } ?: restoredTabs.first()
                _tabs.value = restoredTabs
                _activeTabId.value = active.id
                _activeTabState.value = active
                syncCounts()
            }
        }
    }

    override fun getOrCreateActiveWebView(): WebView {
        val active = _activeTabState.value
        return getOrCreateWebView(active)
    }

    private fun getOrCreateWebView(tab: TabState, loadInitialUrl: Boolean = true): WebView {
        webViews[tab.id]?.let { existing ->
            return existing
        }

        evictIfNeeded(keepId = tab.id)

        val viewClient = QiWebViewClient(
            onStateUpdate = { _, reducer ->
                updateTab(tab.id, reducer)
            },
            onPageStartedCallback = { url ->
                resourceSniffer.clearTab(tab.id)
                val host = UrlResolver.extractHost(url)
                updateTab(tab.id) {
                    it.copy(
                        isLocationSpoofed = locationSpoofer.isSpoofingActiveForHost(host),
                        themeColorArgb = null,
                    )
                }
                webViews[tab.id]?.let { wv ->
                    val siteSetting = siteSettingsMap[host.lowercase()]
                    webViewFactory.applyWebDarkMode(wv, currentSettings.webDarkMode, siteSetting?.forceDark)
                    val effectiveDesktop = siteSetting?.desktopMode ?: (_tabs.value.firstOrNull { it.id == tab.id }?.isDesktopMode ?: false)
                    webViewFactory.applyDesktopMode(wv, effectiveDesktop, appContext)
                    applyCosmeticScriptForUrl(tab.id, wv, url)
                }
            },
            onPageFinishedCallback = { url, title ->
                webViews[tab.id]?.let { wv ->
                    samplePageThemeColor(tab.id, wv)
                }
                val current = _tabs.value.firstOrNull { it.id == tab.id }
                if (current != null &&
                    !current.isIncognito &&
                    current.sslErrorUrl == null &&
                    url.startsWith("http", ignoreCase = true)
                ) {
                    recordHistory(url, title)
                }
            },
            onCleanMainFrameUrl = { url ->
                adBlockEngine.cleanTrackingParams(url, UrlResolver.extractHost(url))
            },
            onShouldBlockRequest = { url, pageUrl, type ->
                adBlockEngine.shouldBlock(url, pageUrl, type)
            },
            onObserveRequest = { url, mime, pageUrl, headers ->
                resourceSniffer.observeRequest(
                    tabId = tab.id,
                    url = url,
                    mimeType = mime,
                    pageUrl = pageUrl,
                    referer = pageUrl,
                    headers = headers,
                )
            },
            onBlockedIncrement = {
                updateTab(tab.id) { it.copy(blockedCount = it.blockedCount + 1) }
            },
            onCheckExternalAppAllowed = { host ->
                siteSettingsMap[host.lowercase()]?.externalAppAllowed == true
            },
            onExternalAppRequest = { req ->
                _requests.tryEmit(req)
            },
            onRenderProcessCrashed = {
                destroyWebView(tab.id)
                updateTab(tab.id) { state ->
                    state.copy(
                        isLoading = false,
                        progress = 0,
                        isCrashed = true,
                    )
                }
            },
        )

        val chromeClient = QiWebChromeClient(
            onProgressUpdate = { wv, progress ->
                updateTab(tab.id) { state ->
                    state.copy(
                        progress = progress,
                        isLoading = progress in 1..99,
                        canGoBack = wv.canGoBack(),
                        canGoForward = wv.canGoForward(),
                    )
                }
            },
            onTitleUpdate = { _, title ->
                updateTab(tab.id) { state -> state.copy(title = title) }
            },
            onNewWindowUrl = { url ->
                createTab(url = url, isIncognito = tab.isIncognito, parentId = tab.id, select = true)
            },
            onShowCustomViewCallback = { custom -> _customViewState.value = custom },
            onHideCustomViewCallback = { _customViewState.value = null },
            onFileChooserRequest = { req -> _requests.tryEmit(req) },
            onPermissionRequested = { req -> _requests.tryEmit(req) },
            onGeolocationRequested = { req ->
                val host = UrlResolver.extractHost(req.origin)
                when (locationSpoofer.ruleForHost(host)) {
                    SiteLocationRule.Block -> req.callback.invoke(req.origin, false, false)
                    is SiteLocationRule.Spoof -> req.callback.invoke(req.origin, true, false)
                    SiteLocationRule.UseReal -> _requests.tryEmit(req)
                    null -> {
                        if (locationSpoofer.activeProfile.value != null) {
                            req.callback.invoke(req.origin, true, false)
                        } else {
                            _requests.tryEmit(req)
                        }
                    }
                }
            },
        )

        val initialHost = UrlResolver.extractHost(tab.url).lowercase()
        val initialSite = siteSettingsMap[initialHost]
        val created = webViewFactory.create(
            context = contextWrapper,
            isIncognito = tab.isIncognito,
            settingsSnapshot = currentSettings,
            isDesktopMode = initialSite?.desktopMode ?: tab.isDesktopMode,
            webViewClient = viewClient,
            webChromeClient = chromeClient,
            onDownload = { url, userAgent, contentDisposition, mimeType, contentLength ->
                val cookie = runCatching {
                    val cm = if (tab.isIncognito && webViewFactory.supportsMultiProfile) {
                        androidx.webkit.ProfileStore.getInstance()
                            .getProfile(WebViewFactory.INCOGNITO_PROFILE_NAME)
                            ?.cookieManager
                            ?: CookieManager.getInstance()
                    } else {
                        CookieManager.getInstance()
                    }
                    cm.getCookie(url).orEmpty()
                }.getOrDefault("")
                _requests.tryEmit(
                    BrowserRequest.Download(
                        url = url,
                        userAgent = userAgent,
                        contentDisposition = contentDisposition,
                        mimeType = mimeType,
                        contentLength = contentLength,
                        cookie = cookie,
                        referer = _tabs.value.firstOrNull { it.id == tab.id }?.url.orEmpty(),
                        isIncognito = tab.isIncognito,
                    ),
                )
            },
        )
        webViews[tab.id] = created
        webViewFactory.applyWebDarkMode(created, currentSettings.webDarkMode, initialSite?.forceDark)

        // Long-press hit-test menu for links and images
        created.setOnLongClickListener { view ->
            val wv = view as? WebView ?: return@setOnLongClickListener false
            val result = wv.hitTestResult
            when (result.type) {
                WebView.HitTestResult.SRC_ANCHOR_TYPE -> {
                    val url = result.extra.orEmpty()
                    if (url.isNotBlank()) {
                        _requests.tryEmit(
                            BrowserRequest.LongPress(
                                type = LongPressTargetType.Link,
                                url = url,
                                isIncognito = tab.isIncognito,
                            ),
                        )
                        true
                    } else false
                }
                WebView.HitTestResult.IMAGE_TYPE -> {
                    val imgUrl = result.extra.orEmpty()
                    if (imgUrl.isNotBlank()) {
                        _requests.tryEmit(
                            BrowserRequest.LongPress(
                                type = LongPressTargetType.Image,
                                url = imgUrl,
                                imageUrl = imgUrl,
                                isIncognito = tab.isIncognito,
                            ),
                        )
                        true
                    } else false
                }
                WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                    val msg = android.os.Handler(android.os.Looper.getMainLooper()).obtainMessage()
                    wv.requestFocusNodeHref(msg)
                    val imgUrl = result.extra.orEmpty()
                    val href = msg.data?.getString("url").orEmpty().ifBlank { imgUrl }
                    if (imgUrl.isNotBlank() || href.isNotBlank()) {
                        _requests.tryEmit(
                            BrowserRequest.LongPress(
                                type = LongPressTargetType.ImageLink,
                                url = href,
                                imageUrl = imgUrl,
                                isIncognito = tab.isIncognito,
                            ),
                        )
                        true
                    } else false
                }
                else -> false
            }
        }

        // Inject DocumentStart scripts (virtual location + WebRTC + cosmetic CSS + DOM media scanner)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            applyLocationScript(tab.id, created)
            applyWebRtcScript(tab.id, created)
            if (tab.url.isNotBlank()) {
                applyCosmeticScriptForUrl(tab.id, created, tab.url)
            }
            WebViewCompat.addDocumentStartJavaScript(
                created,
                com.dumese.qi.core.sniffer.DefaultResourceSniffer.DOM_SCAN_JS,
                setOf("*"),
            )
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            runCatching {
                WebViewCompat.addWebMessageListener(
                    created,
                    "qiSniffer",
                    setOf("*"),
                ) { _, message, sourceOrigin, _, _ ->
                    val raw = message.data ?: return@addWebMessageListener
                    val urlMatch = Regex("\"url\"\\s*:\\s*\"([^\"]+)\"").find(raw)?.groupValues?.get(1)
                        ?: return@addWebMessageListener
                    resourceSniffer.observeRequest(
                        tabId = tab.id,
                        url = urlMatch,
                        pageUrl = sourceOrigin.toString(),
                        referer = sourceOrigin.toString(),
                    )
                }
            }
        }

        // Restore history stack if previously evicted/persisted, otherwise load URL
        val savedBlob = savedStateBlobs.remove(tab.id)
        if (savedBlob != null) {
            val bundle = unmarshallBundle(savedBlob)
            val restored = if (bundle != null) created.restoreState(bundle) else null
            if (restored == null && tab.url.isNotBlank()) {
                loadUrlWithHeaders(created, tab.url)
            }
        } else if (loadInitialUrl && tab.url.isNotBlank()) {
            loadUrlWithHeaders(created, tab.url)
        }
        return created
    }

    private fun loadUrlWithHeaders(webView: WebView, url: String) {
        val host = UrlResolver.extractHost(url)
        val acceptLang = locationSpoofer.acceptLanguageForHost(host)
        if (!acceptLang.isNullOrBlank()) {
            webView.loadUrl(url, mapOf("Accept-Language" to acceptLang))
        } else {
            webView.loadUrl(url)
        }
    }

    private fun evictIfNeeded(keepId: String) {
        while (webViews.size >= maxActiveWebViews) {
            val oldestEntry = webViews.entries.firstOrNull { it.key != keepId } ?: break
            val evictId = oldestEntry.key
            val evictWv = oldestEntry.value
            val tab = _tabs.value.firstOrNull { it.id == evictId }
            if (tab != null && !tab.isIncognito) {
                captureBundle(evictWv)?.let { savedStateBlobs[evictId] = it }
            }
            destroyWebView(evictId)
        }
    }

    override fun attachToActivity(activity: Activity) {
        attachedActivity = activity
        contextWrapper.baseContext = activity
    }

    override fun detachFromActivity(activity: Activity) {
        if (attachedActivity === activity) {
            attachedActivity = null
            contextWrapper.baseContext = appContext
        }
    }

    override fun onActivityResume() {
        webViews[_activeTabId.value]?.onResume()
    }

    override fun onActivityPause() {
        captureActiveThumbnail()
        webViews[_activeTabId.value]?.onPause()
    }

    override fun onAppBackground() {
        captureActiveThumbnail()
        schedulePersistSession()
        webViews.values.forEach { it.pauseTimers() }
    }

    override fun onAppForeground() {
        webViews.values.forEach { it.resumeTimers() }
    }

    override fun onTrimMemory() {
        val keepId = _activeTabId.value
        val toEvict = webViews.keys.filter { it != keepId }
        toEvict.forEach { id ->
            val wv = webViews[id] ?: return@forEach
            val tab = _tabs.value.firstOrNull { it.id == id }
            if (tab != null && !tab.isIncognito) {
                captureBundle(wv)?.let { savedStateBlobs[id] = it }
            }
            destroyWebView(id)
        }
    }

    override fun createTab(
        url: String,
        isIncognito: Boolean,
        parentId: String?,
        select: Boolean,
    ): String {
        if (select) captureActiveThumbnail()
        val id = newTabId()
        val tab = TabState(
            id = id,
            url = url,
            parentId = parentId,
            lastActiveAt = System.currentTimeMillis(),
            securityState = securityStateFor(url),
            isIncognito = isIncognito,
            isLoading = url.isNotBlank(),
            progress = if (url.isNotBlank()) 10 else 0,
        )
        _tabs.update { it + tab }
        if (select) {
            _activeTabId.value = id
            _activeTabState.value = tab
        }
        syncCounts()
        schedulePersistSession()
        return id
    }

    override fun selectTab(tabId: String) {
        if (tabId == _activeTabId.value) return
        val target = _tabs.value.firstOrNull { it.id == tabId } ?: return
        captureActiveThumbnail()
        val now = System.currentTimeMillis()
        updateTab(tabId) { it.copy(lastActiveAt = now) }
        _activeTabId.value = tabId
        _activeTabState.value = target.copy(lastActiveAt = now)
        schedulePersistSession()
    }

    override fun closeTab(tabId: String): Boolean {
        val currentList = _tabs.value
        val index = currentList.indexOfFirst { it.id == tabId }
        if (index < 0) return false

        val closing = currentList[index]
        val wv = webViews[tabId]
        val blob = if (!closing.isIncognito && wv != null) captureBundle(wv) else savedStateBlobs[tabId]
        lastClosedTab = ClosedTabSnapshot(closing, blob, index)

        destroyWebView(tabId)
        savedStateBlobs.remove(tabId)
        thumbnailStore.remove(tabId, closing.isIncognito)

        val remaining = currentList.toMutableList().apply { removeAt(index) }
        val wasActive = _activeTabId.value == tabId

        if (remaining.isEmpty()) {
            val replacement = TabState(id = newTabId(), isIncognito = false)
            _tabs.value = listOf(replacement)
            _activeTabId.value = replacement.id
            _activeTabState.value = replacement
        } else {
            _tabs.value = remaining
            if (wasActive) {
                val parent = closing.parentId?.let { pid -> remaining.firstOrNull { it.id == pid } }
                val next = parent
                    ?: remaining.firstOrNull { it.isIncognito == closing.isIncognito }
                    ?: remaining.last()
                _activeTabId.value = next.id
                _activeTabState.value = next
            }
        }

        if (closing.isIncognito && _tabs.value.none { it.isIncognito }) {
            cleanupIncognitoData()
        }

        syncCounts()
        schedulePersistSession()
        return true
    }

    override fun undoCloseTab(): Boolean {
        val snapshot = lastClosedTab ?: return false
        lastClosedTab = null
        snapshot.stateBlob?.let { savedStateBlobs[snapshot.state.id] = it }
        _tabs.update { current ->
            val list = current.toMutableList()
            val insertAt = snapshot.index.coerceIn(0, list.size)
            list.add(insertAt, snapshot.state)
            list
        }
        _activeTabId.value = snapshot.state.id
        _activeTabState.value = snapshot.state
        syncCounts()
        schedulePersistSession()
        return true
    }

    override fun closeAllTabs(isIncognito: Boolean) {
        val toClose = _tabs.value.filter { it.isIncognito == isIncognito }
        toClose.forEach { tab ->
            destroyWebView(tab.id)
            savedStateBlobs.remove(tab.id)
            thumbnailStore.remove(tab.id, isIncognito)
        }
        val remaining = _tabs.value.filter { it.isIncognito != isIncognito }
        if (remaining.isEmpty()) {
            val fresh = TabState(id = newTabId(), isIncognito = false)
            _tabs.value = listOf(fresh)
            _activeTabId.value = fresh.id
            _activeTabState.value = fresh
        } else {
            _tabs.value = remaining
            if (remaining.none { it.id == _activeTabId.value }) {
                val next = remaining.last()
                _activeTabId.value = next.id
                _activeTabState.value = next
            }
        }
        if (isIncognito) {
            cleanupIncognitoData()
        }
        syncCounts()
        schedulePersistSession()
    }

    override fun captureActiveThumbnail() {
        val active = _activeTabState.value
        if (active.isNewTab || active.isCrashed) return
        val wv = webViews[active.id] ?: return
        if (thumbnailStore.capture(active.id, active.isIncognito, wv)) {
            updateTab(active.id) { it.copy(thumbnailVersion = it.thumbnailVersion + 1) }
        }
    }

    override fun loadThumbnail(tabId: String, isIncognito: Boolean): Bitmap? =
        thumbnailStore.load(tabId, isIncognito)

    override fun loadInput(input: String, searchEngine: SearchEngine) {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return
        val targetUrl = when (val resolved = UrlResolver.resolve(trimmed)) {
            is ResolvedInput.Url -> resolved.url
            is ResolvedInput.Search -> UrlResolver.buildSearchUrl(searchEngine.template, resolved.query)
        }
        loadUrl(targetUrl)
    }

    override fun loadUrl(url: String) {
        if (UrlResolver.isBlockedMainFrameScheme(url)) return
        val active = _activeTabState.value
        val host = UrlResolver.extractHost(url)
        updateTab(active.id) { state ->
            state.copy(
                url = url,
                isLoading = true,
                progress = 10,
                isCrashed = false,
                sslErrorUrl = null,
                sslErrorMessage = null,
                isLocationSpoofed = locationSpoofer.isSpoofingActiveForHost(host),
                securityState = securityStateFor(url),
            )
        }
        val wv = getOrCreateWebView(_activeTabState.value, loadInitialUrl = false)
        loadUrlWithHeaders(wv, url)
        schedulePersistSession()
    }

    override fun goHome() {
        val active = _activeTabState.value
        destroyWebView(active.id)
        savedStateBlobs.remove(active.id)
        thumbnailStore.remove(active.id, active.isIncognito)
        updateTab(active.id) {
            TabState(
                id = it.id,
                parentId = it.parentId,
                isIncognito = it.isIncognito,
                lastActiveAt = System.currentTimeMillis(),
            )
        }
        schedulePersistSession()
    }

    override fun reload() {
        val state = _activeTabState.value
        if (state.isNewTab) return
        if (state.isCrashed) {
            recoverFromCrash()
            return
        }
        updateTab(state.id) { it.copy(sslErrorUrl = null, sslErrorMessage = null) }
        webViews[state.id]?.reload()
    }

    override fun stopLoading() {
        val state = _activeTabState.value
        webViews[state.id]?.stopLoading()
        updateTab(state.id) { it.copy(isLoading = false) }
    }

    override fun toggleDesktopMode() {
        val active = _activeTabState.value
        val nextDesktop = !active.isDesktopMode
        updateTab(active.id) { it.copy(isDesktopMode = nextDesktop) }
        val wv = webViews[active.id] ?: return
        webViewFactory.applyDesktopMode(wv, nextDesktop, appContext)
        wv.reload()
        schedulePersistSession()
    }

    override fun clearAllWebData(clearCookies: Boolean, clearCache: Boolean) {
        scope.launch(mainDispatcher) {
            if (clearCookies) {
                runCatching {
                    CookieManager.getInstance().removeAllCookies(null)
                    CookieManager.getInstance().flush()
                    WebStorage.getInstance().deleteAllData()
                }
            }
            if (clearCache) {
                webViews.values.forEach { it.clearCache(true) }
            }
        }
    }

    override fun goBack(): Boolean {
        val state = _activeTabState.value
        if (state.isNewTab) return false
        val wv = webViews[state.id] ?: return false
        return if (wv.canGoBack()) {
            wv.goBack()
            updateTab(state.id) {
                it.copy(
                    sslErrorUrl = null,
                    sslErrorMessage = null,
                    canGoBack = wv.canGoBack(),
                    canGoForward = wv.canGoForward(),
                )
            }
            true
        } else {
            goHome()
            true
        }
    }

    override fun goForward(): Boolean {
        val state = _activeTabState.value
        val wv = webViews[state.id] ?: return false
        return if (wv.canGoForward()) {
            wv.goForward()
            true
        } else {
            false
        }
    }

    override fun getBackHistory(): List<BackHistoryItem> {
        val wv = webViews[_activeTabId.value] ?: return emptyList()
        val list = wv.copyBackForwardList()
        val currentIndex = list.currentIndex
        if (currentIndex <= 0) return emptyList()
        return buildList {
            for (i in currentIndex - 1 downTo 0) {
                val item = list.getItemAtIndex(i)
                add(
                    BackHistoryItem(
                        indexOffset = i - currentIndex,
                        title = item.title.orEmpty().ifBlank { item.url.orEmpty() },
                        url = item.url.orEmpty(),
                    ),
                )
            }
        }
    }

    override fun navigateHistoryBySteps(steps: Int) {
        val wv = webViews[_activeTabId.value] ?: return
        if (wv.canGoBackOrForward(steps)) {
            wv.goBackOrForward(steps)
        }
    }

    override fun hideCustomView() {
        val current = _customViewState.value ?: return
        _customViewState.value = null
        current.callback?.onCustomViewHidden()
    }

    override fun recoverFromCrash() {
        val active = _activeTabState.value
        val lastUrl = active.url
        destroyWebView(active.id)
        if (lastUrl.isNotBlank()) {
            loadUrl(lastUrl)
        } else {
            goHome()
        }
    }

    private fun updateTab(tabId: String, reducer: (TabState) -> TabState) {
        var updated: TabState? = null
        _tabs.update { list ->
            list.map { item ->
                if (item.id == tabId) {
                    reducer(item).also { updated = it }
                } else {
                    item
                }
            }
        }
        if (tabId == _activeTabId.value) {
            updated?.let { _activeTabState.value = it }
        }
    }

    private fun syncCounts() {
        val all = _tabs.value
        _tabCount.value = all.count { !it.isIncognito }
        _incognitoTabCount.value = all.count { it.isIncognito }
    }

    private fun cleanupIncognitoData() {
        thumbnailStore.clearIncognito()
        if (webViewFactory.supportsMultiProfile) {
            webViewFactory.deleteIncognitoProfile()
        } else {
            runCatching {
                CookieManager.getInstance().removeAllCookies(null)
                WebStorage.getInstance().deleteAllData()
            }
        }
    }

    private fun recordHistory(url: String, title: String) {
        scope.launch {
            runCatching { historyRecorder.recordVisit(url, title) }
        }
    }

    private fun schedulePersistSession() {
        persistJob?.cancel()
        persistJob = scope.launch {
            delay(500L)
            val normalTabs = _tabs.value.filter { !it.isIncognito }
            val records = normalTabs.mapIndexed { idx, tab ->
                TabSessionRecord(
                    id = tab.id,
                    url = tab.url,
                    title = tab.title,
                    parentId = tab.parentId,
                    groupId = tab.groupId,
                    position = idx,
                    lastActiveAt = tab.lastActiveAt,
                    stateBlob = savedStateBlobs[tab.id],
                    isDesktopMode = tab.isDesktopMode,
                )
            }
            runCatching { sessionPersistence.saveTabs(records) }
        }
    }

    private fun destroyWebView(tabId: String) {
        locationScriptHandlers.remove(tabId)?.remove()
        webrtcScriptHandlers.remove(tabId)?.remove()
        cosmeticScriptHandlers.remove(tabId)?.remove()
        webViews.remove(tabId)?.let { wv ->
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.stopLoading()
            wv.visibility = View.GONE
            wv.destroy()
        }
    }

    private fun captureBundle(webView: WebView): ByteArray? {
        return try {
            val bundle = Bundle()
            webView.saveState(bundle) ?: return null
            val parcel = Parcel.obtain()
            try {
                parcel.writeBundle(bundle)
                parcel.marshall()
            } finally {
                parcel.recycle()
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun unmarshallBundle(bytes: ByteArray): Bundle? {
        return try {
            val parcel = Parcel.obtain()
            try {
                parcel.unmarshall(bytes, 0, bytes.size)
                parcel.setDataPosition(0)
                parcel.readBundle(javaClass.classLoader)
            } finally {
                parcel.recycle()
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun samplePageThemeColor(tabId: String, webView: WebView) {
        webView.evaluateJavascript(THEME_COLOR_JS) { raw ->
            val cleaned = raw?.trim()?.trim('"')?.takeIf { it.isNotBlank() && it != "null" }
            val argb = cleaned?.let(::parseCssColorToArgb)
            updateTab(tabId) { it.copy(themeColorArgb = argb) }
        }
    }

    private fun parseCssColorToArgb(css: String): Int? {
        val s = css.trim().lowercase()
        if (s.isEmpty() || s == "transparent") return null
        if (s.startsWith("#")) {
            val hex = s.removePrefix("#")
            val expanded = when (hex.length) {
                3 -> "${hex[0]}${hex[0]}${hex[1]}${hex[1]}${hex[2]}${hex[2]}"
                6 -> hex
                8 -> hex.take(6)
                else -> return null
            }
            val rgb = expanded.toIntOrNull(16) ?: return null
            return (0xFF000000.toInt() or rgb)
        }
        val match = RGB_COLOR_REGEX.matchEntire(s) ?: return null
        val r = match.groupValues[1].toIntOrNull()?.coerceIn(0, 255) ?: return null
        val g = match.groupValues[2].toIntOrNull()?.coerceIn(0, 255) ?: return null
        val b = match.groupValues[3].toIntOrNull()?.coerceIn(0, 255) ?: return null
        val aStr = match.groupValues[4]
        val a = if (aStr.isBlank()) 1f else (aStr.toFloatOrNull() ?: 1f)
        if (a < 0.85f) return null
        return android.graphics.Color.rgb(r, g, b)
    }

    private fun securityStateFor(url: String): SecurityState = when {
        url.startsWith("https://", ignoreCase = true) -> SecurityState.Secure
        url.startsWith("http://", ignoreCase = true) -> SecurityState.Insecure
        else -> SecurityState.None
    }

    private fun newTabId(): String = UUID.randomUUID().toString()

    companion object {
        private val RGB_COLOR_REGEX = Regex(
            "^rgba?\\(\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)(?:\\s*,\\s*([0-9.]+))?\\s*\\)$",
        )
        private const val THEME_COLOR_JS = """
            (function() {
                var isDark = window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches;
                var metas = document.querySelectorAll('meta[name="theme-color" i]');
                var fallback = null;
                for (var i = 0; i < metas.length; i++) {
                    var content = (metas[i].getAttribute('content') || '').trim();
                    if (!content) continue;
                    var media = (metas[i].getAttribute('media') || '').trim();
                    if (media) {
                        if (window.matchMedia && window.matchMedia(media).matches) return content;
                    } else if (!fallback) {
                        fallback = content;
                    }
                }
                if (fallback) return fallback;
                var bodyBg = document.body ? getComputedStyle(document.body).backgroundColor : '';
                if (bodyBg && bodyBg !== 'transparent' && bodyBg.indexOf('rgba(0, 0, 0, 0)') === -1) return bodyBg;
                var docBg = document.documentElement ? getComputedStyle(document.documentElement).backgroundColor : '';
                if (docBg && docBg !== 'transparent' && docBg.indexOf('rgba(0, 0, 0, 0)') === -1) return docBg;
                return isDark ? '#1c1b1f' : '#ffffff';
            })();
        """
    }
}
