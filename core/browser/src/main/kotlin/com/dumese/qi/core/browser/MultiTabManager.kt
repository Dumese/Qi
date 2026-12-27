package com.dumese.qi.core.browser

import android.app.Activity
import android.app.ActivityManager
import android.Manifest
import android.content.Context
import android.content.MutableContextWrapper
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.core.content.ContextCompat
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.dumese.qi.core.adblock.AdBlockEngine
import com.dumese.qi.core.common.dispatcher.IoDispatcher
import com.dumese.qi.core.common.dispatcher.MainDispatcher
import com.dumese.qi.core.common.url.ResolvedInput
import com.dumese.qi.core.common.url.UrlResolver
import com.dumese.qi.core.location.LocationSpoofer
import com.dumese.qi.core.location.SiteLocationRule
import com.dumese.qi.core.model.SearchEngine
import com.dumese.qi.core.model.PermissionPolicy
import com.dumese.qi.core.model.SiteSetting
import com.dumese.qi.core.model.TabSessionRecord
import com.dumese.qi.core.model.UserSettings
import com.dumese.qi.core.sniffer.DefaultResourceSniffer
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
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume


private data class ClosedTabSnapshot(
    val state: TabState,
    val stateBlob: ByteArray?,
    val index: Int,
    val closedAt: Long = System.currentTimeMillis(),
)

@Singleton
class MultiTabManager @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val webViewFactory: WebViewFactory,
    private val thumbnailStore: ThumbnailStore,
    private val faviconStore: FaviconStore,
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

    private val scriptCoordinator = TabScriptCoordinator(
        adBlockEngine = adBlockEngine,
        locationSpoofer = locationSpoofer,
        runtimeConfig = runtimeConfig,
    )

    private val maxActiveWebViews: Int by lazy {
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        if (am?.isLowRamDevice == true || (am?.memoryClass ?: 256) <= 128) 2 else 3
    }

    private val webViews = LinkedHashMap<String, WebView>(4, 0.75f, true)
    private val savedStateBlobs = mutableMapOf<String, ByteArray>()
    private var lastClosedTab: ClosedTabSnapshot? = null
    private val recentlyClosedSnapshots = ArrayDeque<ClosedTabSnapshot>()
    private var lastHomeSnapshot: ClosedTabSnapshot? = null
    private var persistJob: Job? = null
    private val sslBypassedFingerprints = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val incognitoSslBypassedFingerprints = java.util.concurrent.ConcurrentHashMap<String, String>()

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

    private val _incognitoBlockThirdPartyCookies = MutableStateFlow(true)
    override val incognitoBlockThirdPartyCookies: StateFlow<Boolean> = _incognitoBlockThirdPartyCookies.asStateFlow()

    private val _incognitoSessionEnded = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    override val incognitoSessionEnded: SharedFlow<Unit> = _incognitoSessionEnded.asSharedFlow()

    private val _blockedRequests = MutableStateFlow<Map<String, List<BlockedRequestInfo>>>(emptyMap())
    override val blockedRequests: StateFlow<Map<String, List<BlockedRequestInfo>>> = _blockedRequests.asStateFlow()

    private val _faviconVersion = MutableStateFlow(0)
    override val faviconVersion: StateFlow<Int> = _faviconVersion.asStateFlow()

    private val _findState = MutableStateFlow(FindInPageState())
    override val findState: StateFlow<FindInPageState> = _findState.asStateFlow()

    private val _recentlyClosedTabs = MutableStateFlow<List<RecentlyClosedTab>>(emptyList())
    override val recentlyClosedTabs: StateFlow<List<RecentlyClosedTab>> = _recentlyClosedTabs.asStateFlow()

    init {
        installServiceWorkerInterceptor(adBlockEngine = adBlockEngine)
        observeRuntimeConfigs()
        restoreSessionIfEnabled()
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
                    prev.themeMode != settings.themeMode ||
                    prev.webRtcLeakProtection != settings.webRtcLeakProtection ||
                    prev.textZoom != settings.textZoom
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
                    scriptCoordinator.applyWebViewProxyOverride(state)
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

    private fun applyPoliciesToAllWebViews() {
        val settings = currentSettings
        val appIsDark = webViewFactory.resolveAppIsDark(appContext, settings.themeMode)
        webViews.forEach { (tabId, wv) ->
            val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return@forEach
            val host = UrlResolver.extractHost(tab.url).lowercase()
            val siteSetting = siteSettingsMap[host]
            webViewFactory.applySafeBrowsing(wv, settings.safeBrowsing)
            webViewFactory.applyThirdPartyCookies(
                webView = wv,
                isIncognito = tab.isIncognito,
                block = if (tab.isIncognito) {
                    _incognitoBlockThirdPartyCookies.value
                } else {
                    settings.blockThirdPartyCookies
                },
            )
            webViewFactory.applyWebDarkMode(wv, settings.webDarkMode, siteSetting?.forceDark, appIsDark)
            webViewFactory.applyTextZoom(wv, settings.textZoom)
            val effectiveDesktop = siteSetting?.desktopMode ?: tab.isDesktopMode
            webViewFactory.applyDesktopMode(wv, effectiveDesktop, appContext)
            scriptCoordinator.applyWebRtcScript(tabId, wv, settings, currentProxyState)
        }
    }

    private fun applyWebRtcScriptsToAllWebViews() {
        webViews.forEach { (tabId, wv) ->
            scriptCoordinator.applyWebRtcScript(tabId, wv, currentSettings, currentProxyState)
        }
    }

    private fun applyLocationScriptsToAllWebViews() {
        webViews.forEach { (tabId, wv) -> scriptCoordinator.applyLocationScript(tabId, wv) }
    }

    private fun handleWebPermissionRequest(request: BrowserRequest.WebPermission, isIncognito: Boolean) {
        val host = UrlResolver.extractHost(request.origin).lowercase()
        val site = if (isIncognito) null else siteSettingsMap[host]
        val policies = request.resources.map { resource ->
            when (resource) {
                PermissionRequest.RESOURCE_VIDEO_CAPTURE -> site?.cameraPermission
                PermissionRequest.RESOURCE_AUDIO_CAPTURE -> site?.microphonePermission
                else -> null
            }
        }
        if (policies.any { it == PermissionPolicy.Deny }) {
            request.request.deny()
            return
        }

        val allExplicitlyAllowed = policies.isNotEmpty() &&
            policies.all { it == PermissionPolicy.Allow } &&
            hasRuntimePermissionsFor(request.resources)
        if (allExplicitlyAllowed) {
            request.request.grant(request.resources.toTypedArray())
        } else {
            _requests.tryEmit(request.copy(isIncognito = isIncognito))
        }
    }

    private fun hasRuntimePermissionsFor(resources: List<String>): Boolean {
        return resources.all { resource ->
            when (resource) {
                PermissionRequest.RESOURCE_VIDEO_CAPTURE ->
                    ContextCompat.checkSelfPermission(appContext, Manifest.permission.CAMERA) ==
                        PackageManager.PERMISSION_GRANTED
                PermissionRequest.RESOURCE_AUDIO_CAPTURE ->
                    ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID -> true
                else -> false
            }
        }
    }

    private fun restoreSessionIfEnabled() {
        scope.launch {
            val shouldRestore = runCatching { sessionPersistence.shouldRestoreTabsOnLaunch() }
                .getOrDefault(true)
            if (!shouldRestore) return@launch
            val records = runCatching { sessionPersistence.loadTabs() }.getOrDefault(emptyList())
            if (records.isEmpty()) return@launch

            withContext(mainDispatcher) {
                val restoredTabs = records.map { rec ->
                    rec.stateBlob?.let { savedStateBlobs[rec.id] = it }
                    TabState(
                        id = rec.id,
                        url = rec.url,
                        title = rec.title,
                        parentId = rec.parentId,
                        groupId = rec.groupId,
                        lastActiveAt = rec.lastActiveAt,
                        securityState = securityStateForUrl(rec.url),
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
            isIncognito = tab.isIncognito,
            onStateUpdate = { _, reducer ->
                updateTab(tab.id, reducer)
            },
            onPageStartedCallback = { url ->
                resourceSniffer.clearTab(tab.id)
                _blockedRequests.update { it - tab.id }
                if (tab.id == _activeTabId.value && _findState.value.isActive) {
                    _findState.value = FindInPageState()
                }
                val host = UrlResolver.extractHost(url)
                updateTab(tab.id) {
                    it.copy(
                        isLocationSpoofed = locationSpoofer.isSpoofingActiveForHost(host),
                        themeColorArgb = null,
                    )
                }
                webViews[tab.id]?.let { wv ->
                    val siteSetting = siteSettingsMap[host.lowercase()]
                    webViewFactory.applyWebDarkMode(
                        wv,
                        currentSettings.webDarkMode,
                        siteSetting?.forceDark,
                        webViewFactory.resolveAppIsDark(appContext, currentSettings.themeMode),
                    )
                    val effectiveDesktop = siteSetting?.desktopMode ?: (_tabs.value.firstOrNull { it.id == tab.id }?.isDesktopMode ?: false)
                    webViewFactory.applyDesktopMode(wv, effectiveDesktop, appContext)
                    scriptCoordinator.applyCosmeticScriptForUrl(tab.id, wv, url, isIncognito = tab.isIncognito)
                }
            },
            onPageFinishedCallback = { url, title ->
                webViews[tab.id]?.let { wv ->
                    samplePageThemeColor(wv) { argb ->
                        updateTab(tab.id) { it.copy(themeColorArgb = argb) }
                    }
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
                adBlockEngine.cleanTrackingParams(url, UrlResolver.extractHost(url), isIncognito = tab.isIncognito)
            },
            onInterceptMainFrameUrl = { webView, url ->
                val acceptLanguage = locationSpoofer.acceptLanguageForHost(UrlResolver.extractHost(url))
                if (!acceptLanguage.isNullOrBlank()) {
                    webView.loadUrl(url, mapOf("Accept-Language" to acceptLanguage))
                    true
                } else {
                    false
                }
            },
            onShouldBlockRequest = { url, pageUrl, type ->
                adBlockEngine.shouldBlock(url, pageUrl, type, isIncognito = tab.isIncognito)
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
            onBlockedRequest = { blockedUrl ->
                recordBlockedRequest(tab.id, blockedUrl)
            },
            onShouldAllowSslError = { host, fingerprint ->
                val store = if (tab.isIncognito) incognitoSslBypassedFingerprints else sslBypassedFingerprints
                store[host.lowercase()] == fingerprint
            },
            onCheckExternalAppAllowed = { host ->
                !tab.isIncognito && siteSettingsMap[host.lowercase()]?.externalAppAllowed == true
            },
            onExternalAppRequest = { req ->
                _requests.tryEmit(req)
            },
            onRenderProcessCrashed = {
                savedStateBlobs.remove(tab.id)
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
            onIconReceived = { wv, icon ->
                val pageUrl = wv.url.orEmpty().ifBlank { _tabs.value.firstOrNull { it.id == tab.id }?.url.orEmpty() }
                if (pageUrl.isNotBlank() && faviconStore.save(pageUrl, tab.isIncognito, icon)) {
                    _faviconVersion.update { it + 1 }
                }
            },
            onNewWindowUrl = { url ->
                createTab(url = url, isIncognito = tab.isIncognito, parentId = tab.id, select = true)
            },
            onShowCustomViewCallback = { custom -> _customViewState.value = custom },
            onHideCustomViewCallback = { _customViewState.value = null },
            onFileChooserRequest = { req -> _requests.tryEmit(req) },
            onPermissionRequested = { req -> handleWebPermissionRequest(req, isIncognito = tab.isIncognito) },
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
            siteForceDark = initialSite?.forceDark,
            incognitoBlockThirdPartyCookies = _incognitoBlockThirdPartyCookies.value,
            webViewClient = viewClient,
            webChromeClient = chromeClient,
            onDownload = { url, userAgent, contentDisposition, mimeType, contentLength ->
                val cookie = getCookiesForUrl(url, tab.isIncognito)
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
        created.setFindListener { activeMatchOrdinal, numberOfMatches, _ ->
            if (tab.id == _activeTabId.value && _findState.value.isActive) {
                _findState.update { state ->
                    state.copy(
                        activeMatchOrdinal = activeMatchOrdinal,
                        numberOfMatches = numberOfMatches,
                    )
                }
            }
        }
        webViewFactory.applyWebDarkMode(
            created,
            currentSettings.webDarkMode,
            initialSite?.forceDark,
            webViewFactory.resolveAppIsDark(appContext, currentSettings.themeMode),
        )

        attachLongPressListener(created, tab.isIncognito) { req ->
            _requests.tryEmit(req)
        }

        // Inject DocumentStart scripts (virtual location + WebRTC + cosmetic CSS + DOM media scanner)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            scriptCoordinator.applyLocationScript(tab.id, created)
            scriptCoordinator.applyWebRtcScript(tab.id, created, currentSettings, currentProxyState)
            if (tab.url.isNotBlank()) {
                scriptCoordinator.applyCosmeticScriptForUrl(tab.id, created, tab.url, isIncognito = tab.isIncognito)
            }
            WebViewCompat.addDocumentStartJavaScript(
                created,
                DefaultResourceSniffer.DOM_SCAN_JS,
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
            val bundle = unmarshallWebViewBundle(savedBlob, javaClass.classLoader)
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
                captureWebViewBundle(evictWv)?.let { savedStateBlobs[evictId] = it }
            }
            destroyWebView(evictId)
        }
    }

    override fun attachToActivity(activity: Activity) {
        attachedActivity = activity
        contextWrapper.baseContext = activity
        applyPoliciesToAllWebViews()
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
        captureLiveNormalWebViewStates()
        schedulePersistSession(delayMillis = 0L)
        webViews.values.forEach { it.pauseTimers() }
    }

    override fun onAppForeground() {
        webViews.values.forEach { it.resumeTimers() }
    }

    override fun onTrimMemory() {
        val keepId = _activeTabId.value
        captureLiveNormalWebViewStates()
        val toEvict = webViews.keys.filter { it != keepId }
        toEvict.forEach { id ->
            val wv = webViews[id] ?: return@forEach
            val tab = _tabs.value.firstOrNull { it.id == id }
            if (tab != null && !tab.isIncognito) {
                captureWebViewBundle(wv)?.let { savedStateBlobs[id] = it }
            }
            destroyWebView(id)
        }
        schedulePersistSession(delayMillis = 0L)
    }

    override fun createTab(
        url: String,
        isIncognito: Boolean,
        parentId: String?,
        select: Boolean,
    ): String {
        if (select) {
            closeFindInPage()
            captureActiveThumbnail()
        }
        val safeUrl = if (url.isNotBlank() && UrlResolver.isBlockedMainFrameScheme(url)) "" else url
        val id = newTabId()
        val parentGroupId = if (!isIncognito && parentId != null) {
            _tabs.value.firstOrNull { it.id == parentId }?.groupId
        } else {
            null
        }
        val tab = TabState(
            id = id,
            url = safeUrl,
            parentId = parentId,
            groupId = parentGroupId,
            lastActiveAt = System.currentTimeMillis(),
            securityState = securityStateForUrl(safeUrl),
            isIncognito = isIncognito,
            isLoading = safeUrl.isNotBlank(),
            progress = if (safeUrl.isNotBlank()) 10 else 0,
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
        closeFindInPage()
        captureActiveThumbnail()
        val now = System.currentTimeMillis()
        updateTab(tabId) { it.copy(lastActiveAt = now) }
        _activeTabId.value = tabId
        _activeTabState.value = target.copy(lastActiveAt = now)
        schedulePersistSession()
    }

    override fun switchToSection(isIncognito: Boolean): Boolean {
        val target = _tabs.value
            .filter { it.isIncognito == isIncognito }
            .maxByOrNull { it.lastActiveAt }
            ?: return false
        selectTab(target.id)
        return true
    }

    override fun closeTab(tabId: String): Boolean {
        val currentList = _tabs.value
        val index = currentList.indexOfFirst { it.id == tabId }
        if (index < 0) return false

        val closing = currentList[index]
        if (!closing.isIncognito) {
            val wv = webViews[tabId]
            val blob = wv?.let { captureWebViewBundle(it) } ?: savedStateBlobs[tabId]
            val snapshot = ClosedTabSnapshot(closing, blob, index)
            lastClosedTab = snapshot
            recordRecentlyClosed(snapshot)
        }

        destroyWebView(tabId)
        savedStateBlobs.remove(tabId)
        thumbnailStore.remove(tabId, closing.isIncognito)

        val remaining = currentList.toMutableList().apply { removeAt(index) }
        val wasActive = _activeTabId.value == tabId
        if (wasActive) closeFindInPage()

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

        // 关闭最后一个无痕标签时立即清除全部无痕会话数据，不保留延迟窗口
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
        removeRecentlyClosed(snapshot.state.id)
        return restoreSnapshot(snapshot)
    }

    override fun restoreRecentlyClosedTab(id: String): Boolean {
        val snapshot = recentlyClosedSnapshots.firstOrNull { it.state.id == id } ?: return false
        removeRecentlyClosed(id)
        if (lastClosedTab?.state?.id == id) lastClosedTab = null
        return restoreSnapshot(snapshot)
    }

    private fun restoreSnapshot(snapshot: ClosedTabSnapshot): Boolean {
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

    private fun recordRecentlyClosed(snapshot: ClosedTabSnapshot) {
        if (snapshot.state.isIncognito || snapshot.state.isNewTab || snapshot.state.url.isBlank()) return
        recentlyClosedSnapshots.removeAll { it.state.id == snapshot.state.id }
        recentlyClosedSnapshots.addFirst(snapshot)
        while (recentlyClosedSnapshots.size > MAX_RECENTLY_CLOSED) {
            recentlyClosedSnapshots.removeLast()
        }
        publishRecentlyClosed()
    }

    private fun removeRecentlyClosed(id: String) {
        if (recentlyClosedSnapshots.removeAll { it.state.id == id }) {
            publishRecentlyClosed()
        }
    }

    private fun publishRecentlyClosed() {
        _recentlyClosedTabs.value = recentlyClosedSnapshots.map {
            RecentlyClosedTab(
                id = it.state.id,
                url = it.state.url,
                title = it.state.title.ifBlank { UrlResolver.extractHost(it.state.url) },
                closedAt = it.closedAt,
            )
        }
    }

    override fun closeAllTabs(isIncognito: Boolean) {
        val toClose = _tabs.value.filter { it.isIncognito == isIncognito }
        toClose.forEachIndexed { idx, tab ->
            if (!isIncognito) {
                val blob = webViews[tab.id]?.let { captureWebViewBundle(it) } ?: savedStateBlobs[tab.id]
                recordRecentlyClosed(ClosedTabSnapshot(tab, blob, idx))
            }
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

    override fun setIncognitoBlockThirdPartyCookies(block: Boolean) {
        if (_incognitoBlockThirdPartyCookies.value == block) return
        _incognitoBlockThirdPartyCookies.value = block
        webViews.forEach { (tabId, wv) ->
            val tab = _tabs.value.firstOrNull { it.id == tabId }
            if (tab?.isIncognito == true) {
                webViewFactory.applyThirdPartyCookies(wv, isIncognito = true, block = block)
            }
        }
    }

    override fun assignTabGroup(tabId: String, groupId: String?) {
        val normalized = groupId?.trim()?.takeIf { it.isNotEmpty() }
        updateTab(tabId) { it.copy(groupId = normalized) }
        schedulePersistSession()
    }

    override fun reorderTab(tabId: String, offset: Int): Boolean {
        if (offset == 0) return false
        val list = _tabs.value.toMutableList()
        val targetTab = list.firstOrNull { it.id == tabId } ?: return false
        val sectionIndices = list.indices.filter { list[it].isIncognito == targetTab.isIncognito }
        val posInSection = sectionIndices.indexOfFirst { list[it].id == tabId }
        val nextPosInSection = posInSection + offset
        if (posInSection < 0 || nextPosInSection !in sectionIndices.indices) return false
        val fromIdx = sectionIndices[posInSection]
        val toIdx = sectionIndices[nextPosInSection]
        val moved = list.removeAt(fromIdx)
        list.add(toIdx, moved)
        _tabs.value = list
        schedulePersistSession()
        return true
    }

    override fun moveTabToStart(tabId: String): Boolean {
        val list = _tabs.value.toMutableList()
        val fromIdx = list.indexOfFirst { it.id == tabId }
        if (fromIdx < 0) return false
        val targetTab = list[fromIdx]
        val firstSectionIdx = list.indexOfFirst { it.isIncognito == targetTab.isIncognito }
        if (firstSectionIdx < 0 || firstSectionIdx == fromIdx) return false
        val moved = list.removeAt(fromIdx)
        list.add(firstSectionIdx, moved)
        _tabs.value = list
        schedulePersistSession()
        return true
    }

    override fun proceedPastSslError() {
        val active = _activeTabState.value
        val failingUrl = active.sslErrorUrl ?: return
        val host = UrlResolver.extractHost(failingUrl).lowercase()
        val fingerprint = active.sslErrorFingerprint.orEmpty()
        if (host.isNotEmpty() && fingerprint.isNotEmpty()) {
            val store = if (active.isIncognito) incognitoSslBypassedFingerprints else sslBypassedFingerprints
            store[host] = fingerprint
        }
        updateTab(active.id) {
            it.copy(
                sslErrorUrl = null,
                sslErrorMessage = null,
                sslErrorFingerprint = null,
                isLoading = true,
                progress = 15,
            )
        }
        loadUrl(failingUrl)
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

    override fun loadFavicon(url: String, isIncognito: Boolean): Bitmap? =
        faviconStore.load(url, isIncognito)

    override fun switchTabByOffset(offset: Int): Boolean {
        if (offset == 0) return false
        val active = _activeTabState.value
        val section = _tabs.value.filter { it.isIncognito == active.isIncognito }
        if (section.size <= 1) return false
        val currentIdx = section.indexOfFirst { it.id == active.id }
        if (currentIdx < 0) return false
        val targetIdx = currentIdx + offset
        if (targetIdx !in section.indices) return false
        selectTab(section[targetIdx].id)
        return true
    }

    override fun openFindInPage() {
        val active = _activeTabState.value
        if (active.isNewTab || active.isCrashed) return
        _findState.value = FindInPageState(isActive = true)
    }

    override fun closeFindInPage() {
        if (!_findState.value.isActive) return
        webViews[_activeTabId.value]?.clearMatches()
        _findState.value = FindInPageState()
    }

    override fun findInPage(query: String) {
        val active = _activeTabState.value
        if (active.isNewTab || active.isCrashed) return
        val wv = webViews[active.id]
        if (query.isEmpty()) {
            wv?.clearMatches()
            _findState.value = FindInPageState(isActive = true, query = "")
            return
        }
        _findState.value = FindInPageState(isActive = true, query = query)
        wv?.findAllAsync(query)
    }

    override fun findNext(forward: Boolean) {
        if (!_findState.value.isActive || _findState.value.query.isEmpty()) return
        webViews[_activeTabId.value]?.findNext(forward)
    }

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
        closeFindInPage()
        val active = _activeTabState.value
        if (lastHomeSnapshot?.state?.id == active.id) {
            lastHomeSnapshot = null
        }
        val host = UrlResolver.extractHost(url)
        updateTab(active.id) { state ->
            state.copy(
                url = url,
                isLoading = true,
                progress = 10,
                isCrashed = false,
                sslErrorUrl = null,
                sslErrorMessage = null,
                sslErrorFingerprint = null,
                loadErrorUrl = null,
                loadErrorMessage = null,
                isLocationSpoofed = locationSpoofer.isSpoofingActiveForHost(host),
                securityState = securityStateForUrl(url),
            )
        }
        val wv = getOrCreateWebView(_activeTabState.value, loadInitialUrl = false)
        loadUrlWithHeaders(wv, url)
        schedulePersistSession()
    }

    override fun goHome() {
        closeFindInPage()
        val active = _activeTabState.value
        if (!active.isNewTab) {
            val wv = webViews[active.id]
            val blob = if (!active.isIncognito && wv != null) captureWebViewBundle(wv) else savedStateBlobs[active.id]
            lastHomeSnapshot = ClosedTabSnapshot(active, blob, index = 0)
        }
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

    override fun undoGoHome(): Boolean {
        val snapshot = lastHomeSnapshot ?: return false
        lastHomeSnapshot = null
        if (_tabs.value.none { it.id == snapshot.state.id }) return false
        snapshot.stateBlob?.let { savedStateBlobs[snapshot.state.id] = it }
        updateTab(snapshot.state.id) { snapshot.state.copy(lastActiveAt = System.currentTimeMillis()) }
        _activeTabId.value = snapshot.state.id
        _activeTabState.value = snapshot.state.copy(lastActiveAt = System.currentTimeMillis())
        schedulePersistSession()
        return true
    }

    override fun getActiveUserAgent(): String {
        val wv = webViews[_activeTabId.value]
        return runCatching {
            wv?.settings?.userAgentString?.takeIf { it.isNotBlank() }
                ?: WebSettings.getDefaultUserAgent(appContext)
        }.getOrDefault("")
    }

    override fun getCookiesForUrl(url: String, isIncognito: Boolean): String {
        return runCatching {
            val cm = if (isIncognito && webViewFactory.supportsMultiProfile) {
                ProfileStore.getInstance()
                    .getProfile(WebViewFactory.INCOGNITO_PROFILE_NAME)
                    ?.cookieManager
                    ?: return ""
            } else if (isIncognito) {
                // 不支持多 Profile 时禁止回退读取普通模式 Cookie，避免隐私串号
                return ""
            } else {
                CookieManager.getInstance()
            }
            cm.getCookie(url).orEmpty()
        }.getOrDefault("")
    }

    override fun reload() {
        val state = _activeTabState.value
        if (state.isNewTab) return
        if (state.isCrashed) {
            recoverFromCrash()
            return
        }
        updateTab(state.id) {
            it.copy(
                sslErrorUrl = null,
                sslErrorMessage = null,
                sslErrorFingerprint = null,
                loadErrorUrl = null,
                loadErrorMessage = null,
            )
        }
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

    override suspend fun clearAllWebData(clearCookies: Boolean, clearCache: Boolean) {
        withContext(mainDispatcher) {
            if (clearCookies) {
                clearCookieManagerAwait(CookieManager.getInstance())
                CookieManager.getInstance().flush()
                if (webViewFactory.supportsMultiProfile) {
                    ProfileStore.getInstance()
                        .getProfile(WebViewFactory.INCOGNITO_PROFILE_NAME)
                        ?.cookieManager
                        ?.let { manager ->
                            clearCookieManagerAwait(manager)
                            manager.flush()
                        }
                }
                WebStorage.getInstance().deleteAllData()
            }
            if (clearCache) {
                if (webViews.isEmpty()) {
                    val temporary = WebView(contextWrapper)
                    temporary.clearCache(true)
                    temporary.destroy()
                } else {
                    webViews.values.forEach { it.clearCache(true) }
                }
            }
        }
    }

    private suspend fun clearCookieManagerAwait(manager: CookieManager) {
        suspendCancellableCoroutine { continuation ->
            manager.removeAllCookies {
                if (continuation.isActive) continuation.resume(Unit)
            }
        }
    }

    override fun goBack(): Boolean {
        val state = _activeTabState.value
        if (state.isNewTab) return false
        val wv = webViews[state.id] ?: if (!state.isCrashed && state.url.isNotBlank()) {
            runCatching { getOrCreateWebView(state) }.getOrNull()
        } else {
            null
        }
        if (wv == null) {
            goHome()
            return true
        }
        return if (wv.canGoBack()) {
            wv.goBack()
            updateTab(state.id) {
                it.copy(
                    sslErrorUrl = null,
                    sslErrorMessage = null,
                    loadErrorUrl = null,
                    loadErrorMessage = null,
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
            updateTab(state.id) { it.copy(loadErrorUrl = null, loadErrorMessage = null) }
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

    private fun recordBlockedRequest(tabId: String, blockedUrl: String) {
        val host = UrlResolver.extractHost(blockedUrl).lowercase()
        val info = BlockedRequestInfo(url = blockedUrl, host = host.ifBlank { blockedUrl })
        _blockedRequests.update { map ->
            val current = map[tabId].orEmpty()
            val updated = (listOf(info) + current).take(MAX_BLOCKED_LOGS_PER_TAB)
            map + (tabId to updated)
        }
    }

    private fun cleanupIncognitoData() {
        incognitoSslBypassedFingerprints.clear()
        adBlockEngine.clearIncognitoSessionState()
        _incognitoBlockThirdPartyCookies.value = true
        thumbnailStore.clearIncognito()
        faviconStore.clearIncognito()
        if (webViewFactory.supportsMultiProfile) {
            scope.launch {
                val profileDeleted = withContext(mainDispatcher) {
                    webViewFactory.deleteIncognitoProfile()
                }
                if (!profileDeleted) {
                    clearFallbackIncognitoStorage()
                }
                _incognitoSessionEnded.tryEmit(Unit)
            }
        } else {
            scope.launch {
                clearFallbackIncognitoStorage()
                _incognitoSessionEnded.tryEmit(Unit)
            }
        }
    }

    private suspend fun clearFallbackIncognitoStorage() {
        withContext(mainDispatcher) {
            runCatching {
                suspendCancellableCoroutine { continuation ->
                    CookieManager.getInstance().removeAllCookies { continuation.resume(Unit) }
                }
            }
            runCatching { WebStorage.getInstance().deleteAllData() }
        }
    }

    private fun recordHistory(url: String, title: String) {
        scope.launch {
            runCatching { historyRecorder.recordVisit(url, title) }
        }
    }

    private fun captureLiveNormalWebViewStates() {
        webViews.forEach { (tabId, webView) ->
            val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return@forEach
            if (!tab.isIncognito && !tab.isCrashed) {
                captureWebViewBundle(webView)?.let { savedStateBlobs[tabId] = it }
            }
        }
    }

    private fun buildSessionRecords(): List<TabSessionRecord> {
        val normalTabs = _tabs.value.filter { !it.isIncognito }
        return normalTabs.mapIndexed { idx, tab ->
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
    }

    private fun schedulePersistSession(delayMillis: Long = 500L) {
        persistJob?.cancel()
        persistJob = scope.launch {
            if (delayMillis > 0L) delay(delayMillis)
            val records = withContext(mainDispatcher) {
                captureLiveNormalWebViewStates()
                buildSessionRecords()
            }
            runCatching { sessionPersistence.saveTabs(records) }
        }
    }

    private fun destroyWebView(tabId: String) {
        scriptCoordinator.clearTabHandlers(tabId)
        resourceSniffer.removeTab(tabId)
        _blockedRequests.update { it - tabId }
        webViews.remove(tabId)?.let { wv ->
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.stopLoading()
            wv.visibility = View.GONE
            wv.destroy()
        }
    }

    private fun newTabId(): String = UUID.randomUUID().toString()

    companion object {
        private const val MAX_RECENTLY_CLOSED = 15
        private const val MAX_BLOCKED_LOGS_PER_TAB = 50
    }
}
