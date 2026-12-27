package com.dumese.qi.feature.browser

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.webkit.WebView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dumese.qi.core.adblock.AdBlockEngine
import com.dumese.qi.core.browser.BackHistoryItem
import com.dumese.qi.core.browser.BlockedRequestInfo
import com.dumese.qi.core.browser.BrowserRequest
import com.dumese.qi.core.browser.CustomViewState
import com.dumese.qi.core.browser.FindInPageState
import com.dumese.qi.core.browser.TabManager
import com.dumese.qi.core.browser.TabState
import com.dumese.qi.core.common.dispatcher.IoDispatcher
import com.dumese.qi.core.common.url.UrlResolver
import com.dumese.qi.core.data.repository.BookmarkRepository
import com.dumese.qi.core.data.repository.HistoryRepository
import com.dumese.qi.core.data.repository.ProxyRepository
import com.dumese.qi.core.data.repository.SearchEngineRepository
import com.dumese.qi.core.data.repository.SiteSettingRepository
import com.dumese.qi.core.data.repository.UserSettingsRepository
import com.dumese.qi.core.download.DownloadManager
import com.dumese.qi.core.model.AddressSuggestion
import com.dumese.qi.core.model.ClearDataType
import com.dumese.qi.core.model.ClearTimeRange
import com.dumese.qi.core.model.HistoryEntry
import com.dumese.qi.core.model.NewDownloadRequest
import com.dumese.qi.core.model.PermissionPolicy
import com.dumese.qi.core.model.PinnedShortcut
import com.dumese.qi.core.model.ProxyDomainPolicy
import com.dumese.qi.core.model.ProxyMode
import com.dumese.qi.core.model.ProxyRuntimeState
import com.dumese.qi.core.model.SearchEngine
import com.dumese.qi.core.model.SiteSetting
import com.dumese.qi.core.model.UserSettings
import com.dumese.qi.core.model.WebDarkMode
import com.dumese.qi.core.proxy.ProxyController
import com.dumese.qi.core.proxy.ProxyStatus
import com.dumese.qi.core.sniffer.ResourceSniffer
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject

data class TopSiteShortcut(
    val host: String,
    val url: String,
    val title: String,
    val visitCount: Int,
    val isPinned: Boolean = false,
)

internal fun buildTopSiteShortcuts(
    entries: List<HistoryEntry>,
    hiddenHosts: Set<String>,
    pinnedShortcuts: List<PinnedShortcut> = emptyList(),
    limit: Int = 8,
): List<TopSiteShortcut> {
    val pinned = pinnedShortcuts
        .filter { UrlResolver.isHttpOrHttpsUrl(it.url) }
        .distinctBy { it.host.lowercase() }
        .take(limit)
        .map {
            TopSiteShortcut(
                host = it.host.lowercase(),
                url = it.url,
                title = it.title.ifBlank { it.host },
                visitCount = Int.MAX_VALUE,
                isPinned = true,
            )
        }
    val remainingSlots = (limit - pinned.size).coerceAtLeast(0)
    if (remainingSlots == 0 || entries.isEmpty()) return pinned

    val excludedHosts = (hiddenHosts + pinned.map { it.host }).map { it.lowercase() }.toSet()
    val grouped = LinkedHashMap<String, MutableList<HistoryEntry>>()
    entries.forEach { entry ->
        if (!UrlResolver.isHttpOrHttpsUrl(entry.url)) return@forEach
        val host = UrlResolver.extractHost(entry.url).lowercase()
        if (host.isBlank() || host in excludedHosts) return@forEach
        grouped.getOrPut(host) { mutableListOf() }.add(entry)
    }
    val dynamic = grouped.entries.map { (host, hostEntries) ->
        val representative = hostEntries.maxWithOrNull(
            compareBy<HistoryEntry> { it.visitCount }.thenBy { it.lastVisitAt },
        ) ?: hostEntries.first()
        val totalVisits = hostEntries.sumOf { it.visitCount }
        val latestVisit = hostEntries.maxOf { it.lastVisitAt }
        Triple(
            TopSiteShortcut(
                host = host,
                url = representative.url,
                title = representative.title.ifBlank { host },
                visitCount = totalVisits,
                isPinned = false,
            ),
            totalVisits,
            latestVisit,
        )
    }.sortedWith(
        compareByDescending<Triple<TopSiteShortcut, Int, Long>> { it.second }
            .thenByDescending { it.third },
    ).take(remainingSlots).map { it.first }
    return pinned + dynamic
}

internal fun hideTopSiteFromSettings(settings: UserSettings, host: String): UserSettings {
    val normalized = host.trim().lowercase()
    if (normalized.isEmpty()) return settings
    return settings.copy(
        pinnedShortcuts = settings.pinnedShortcuts.filterNot {
            it.host.equals(normalized, ignoreCase = true)
        },
        hiddenShortcutHosts = settings.hiddenShortcutHosts + normalized,
    )
}

data class BrowserUiState(
    val tab: TabState = TabState(),
    val customView: CustomViewState? = null,
    val normalTabCount: Int = 1,
    val incognitoTabCount: Int = 0,
    val sniffedCount: Int = 0,
    val toolbarAutoHide: Boolean = true,
    val bottomToolbar: Boolean = false,
    val incognitoSecureFlag: Boolean = true,
    val incognitoBlockThirdPartyCookies: Boolean = true,
    val searchSuggestionsEnabled: Boolean = false,
    val downloadThreads: Int = 4,
    val isBookmarked: Boolean = false,
    val isSiteAdBlockEnabled: Boolean = true,
    val blockedRequests: List<BlockedRequestInfo> = emptyList(),
    val currentSiteSetting: SiteSetting? = null,
    val currentSiteProxyPolicy: ProxyDomainPolicy? = null,
    val webDarkMode: WebDarkMode = WebDarkMode.FollowApp,
    val proxyStatus: ProxyStatus = ProxyStatus(),
    val searchEngines: List<SearchEngine> = SearchEngine.BuiltIn,
    val defaultSearchEngine: SearchEngine = SearchEngine.defaultForLocale(),
    val overrideSearchEngine: SearchEngine? = null,
    val isAddressBarEditing: Boolean = false,
    val isMenuVisible: Boolean = false,
    val findState: FindInPageState = FindInPageState(),
    val suggestions: List<AddressSuggestion> = emptyList(),
    val topSites: List<TopSiteShortcut> = emptyList(),
) {
    val activeSearchEngine: SearchEngine get() = overrideSearchEngine ?: defaultSearchEngine
    val displayedTabCount: Int get() = if (tab.isIncognito) incognitoTabCount.coerceAtLeast(1) else normalTabCount.coerceAtLeast(1)
    val hasOtherSectionTabs: Boolean get() = if (tab.isIncognito) normalTabCount > 0 else incognitoTabCount > 0
    val isProxyRunning: Boolean get() = proxyStatus.runtimeState == ProxyRuntimeState.Running && proxyStatus.mode != ProxyMode.Direct
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BrowserViewModel @Inject constructor(
    private val tabManager: TabManager,
    private val userSettingsRepository: UserSettingsRepository,
    private val bookmarkRepository: BookmarkRepository,
    private val historyRepository: HistoryRepository,
    private val siteSettingRepository: SiteSettingRepository,
    private val searchEngineRepository: SearchEngineRepository,
    private val adBlockEngine: AdBlockEngine,
    private val proxyController: ProxyController,
    private val proxyRepository: ProxyRepository,
    private val downloadManager: DownloadManager,
    private val resourceSniffer: ResourceSniffer,
    private val okHttpClient: OkHttpClient,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val isAddressBarEditing = MutableStateFlow(false)
    private val isMenuVisible = MutableStateFlow(false)
    private val overrideSearchEngine = MutableStateFlow<SearchEngine?>(null)
    private val suggestions = MutableStateFlow<List<AddressSuggestion>>(emptyList())
    private val incognitoAdBlockVersion = MutableStateFlow(0)
    private var suggestionJob: Job? = null

    init {
        viewModelScope.launch {
            tabManager.incognitoSessionEnded.collect {
                downloadManager.clearIncognitoRecords()
            }
        }
    }

    val requests: SharedFlow<BrowserRequest> = tabManager.requests

    private val isBookmarkedFlow = tabManager.activeTabState.flatMapLatest { tab ->
        if (tab.url.isBlank()) flowOf(false)
        else bookmarkRepository.observeIsBookmarked(tab.url)
    }

    private val sniffedCountFlow = tabManager.activeTabId.flatMapLatest { tabId ->
        resourceSniffer.observeResources(tabId)
    }

    private val currentSiteSettingFlow = combine(
        tabManager.activeTabState,
        siteSettingRepository.observeAll(),
    ) { tab, allSites ->
        val host = UrlResolver.extractHost(tab.url).lowercase()
        if (host.isBlank()) null
        else allSites.firstOrNull { it.host.equals(host, ignoreCase = true) }
    }

    private val topSitesFlow = combine(
        historyRepository.observeRecent(200),
        userSettingsRepository.userSettings,
    ) { entries, settings ->
        buildTopSiteShortcuts(
            entries = entries,
            hiddenHosts = settings.hiddenShortcutHosts,
            pinnedShortcuts = settings.pinnedShortcuts,
        )
    }

    private val extraStateFlow = combine(
        topSitesFlow,
        tabManager.incognitoBlockThirdPartyCookies,
        tabManager.blockedRequests,
        incognitoAdBlockVersion,
    ) { topSites, incogCookies, blockedMap, adBlockVer ->
        ExtraTuple(topSites, incogCookies, blockedMap, adBlockVer)
    }

    val uiState: StateFlow<BrowserUiState> = combine(
        combine(
            tabManager.activeTabState,
            tabManager.customViewState,
            tabManager.tabCount,
            tabManager.incognitoTabCount,
            sniffedCountFlow,
        ) { tab, customView, normalCount, incognitoCount, sniffed ->
            TabTuple(tab, customView, normalCount, incognitoCount, sniffed.size)
        },
        combine(
            userSettingsRepository.userSettings,
            searchEngineRepository.observeAll(),
            proxyController.status,
            isBookmarkedFlow,
            currentSiteSettingFlow,
        ) { settings, engines, proxy, bookmarked, siteSetting ->
            DataTuple(settings, engines, proxy, bookmarked, siteSetting)
        },
        combine(
            isAddressBarEditing,
            isMenuVisible,
            overrideSearchEngine,
            suggestions,
            tabManager.findState,
        ) { editing, menu, overrideEngine, sugg, find ->
            OverlayTuple(editing, menu, overrideEngine, sugg, find)
        },
        extraStateFlow,
    ) { tabTuple, dataTuple, overlay, extra ->
        val host = UrlResolver.extractHost(tabTuple.tab.url)
        val normalizedHost = host.lowercase().removePrefix("www.")
        val siteWhitelisted = host.isNotBlank() &&
            adBlockEngine.isSiteWhitelisted(host, isIncognito = tabTuple.tab.isIncognito)
        val defaultEngine = dataTuple.engines.firstOrNull { it.id == dataTuple.settings.searchEngineId }
            ?: SearchEngine.defaultForLocale()
        val proxyPolicy = if (normalizedHost.isNotBlank() && !tabTuple.tab.isIncognito) {
            dataTuple.settings.proxyDomainRules[normalizedHost]
        } else {
            null
        }
        BrowserUiState(
            tab = tabTuple.tab,
            customView = tabTuple.customView,
            normalTabCount = tabTuple.normalCount,
            incognitoTabCount = tabTuple.incognitoCount,
            sniffedCount = tabTuple.sniffedCount,
            toolbarAutoHide = dataTuple.settings.toolbarAutoHide,
            bottomToolbar = dataTuple.settings.bottomToolbar,
            incognitoSecureFlag = dataTuple.settings.incognitoSecureFlag,
            incognitoBlockThirdPartyCookies = extra.incognitoBlockCookies,
            searchSuggestionsEnabled = dataTuple.settings.searchSuggestionsEnabled,
            downloadThreads = dataTuple.settings.downloadThreads,
            isBookmarked = dataTuple.bookmarked,
            isSiteAdBlockEnabled = !siteWhitelisted,
            blockedRequests = extra.blockedMap[tabTuple.tab.id].orEmpty(),
            currentSiteSetting = if (tabTuple.tab.isIncognito) null else dataTuple.siteSetting,
            currentSiteProxyPolicy = proxyPolicy,
            webDarkMode = dataTuple.settings.webDarkMode,
            proxyStatus = dataTuple.proxy,
            searchEngines = dataTuple.engines,
            defaultSearchEngine = defaultEngine,
            overrideSearchEngine = overlay.overrideEngine,
            isAddressBarEditing = overlay.editing,
            isMenuVisible = overlay.menu,
            findState = overlay.findState,
            suggestions = overlay.suggestions,
            topSites = if (tabTuple.tab.isIncognito) emptyList() else extra.topSites,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = BrowserUiState(),
    )

    private data class ExtraTuple(
        val topSites: List<TopSiteShortcut>,
        val incognitoBlockCookies: Boolean,
        val blockedMap: Map<String, List<BlockedRequestInfo>>,
        val incognitoAdBlockVersion: Int,
    )

    private data class DataTuple(
        val settings: UserSettings,
        val engines: List<SearchEngine>,
        val proxy: ProxyStatus,
        val bookmarked: Boolean,
        val siteSetting: SiteSetting?,
    )

    private data class TabTuple(
        val tab: TabState,
        val customView: CustomViewState?,
        val normalCount: Int,
        val incognitoCount: Int,
        val sniffedCount: Int,
    )

    private data class OverlayTuple(
        val editing: Boolean,
        val menu: Boolean,
        val overrideEngine: SearchEngine?,
        val suggestions: List<AddressSuggestion>,
        val findState: FindInPageState,
    )

    fun getOrCreateWebView(): WebView = tabManager.getOrCreateActiveWebView()

    fun attachToActivity(activity: Activity) = tabManager.attachToActivity(activity)

    fun detachFromActivity(activity: Activity) = tabManager.detachFromActivity(activity)

    fun onActivityResume() = tabManager.onActivityResume()

    fun onActivityPause() = tabManager.onActivityPause()

    fun openAddressBar() {
        isMenuVisible.value = false
        isAddressBarEditing.value = true
        updateSuggestions("")
    }

    fun closeAddressBar() {
        isAddressBarEditing.value = false
        overrideSearchEngine.value = null
        suggestionJob?.cancel()
        suggestions.value = emptyList()
    }

    fun updateSuggestions(query: String) {
        suggestionJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            suggestions.value = emptyList()
            return
        }
        val snapshot = uiState.value
        val isIncognito = snapshot.tab.isIncognito
        suggestionJob = viewModelScope.launch {
            // 无痕模式下仅匹配书签，不查询历史也不发起在线联想请求
            if (isIncognito) {
                suggestions.value = bookmarkRepository.search(trimmed, limit = 3).map {
                    AddressSuggestion.BookmarkItem(
                        key = "bm_${it.id}",
                        title = it.title,
                        url = it.url,
                    )
                }
                return@launch
            }
            val openTabs = tabManager.tabs.value
                .filter { tab ->
                    !tab.isIncognito &&
                        tab.id != snapshot.tab.id &&
                        !tab.isNewTab &&
                        (tab.title.contains(trimmed, ignoreCase = true) ||
                            tab.url.contains(trimmed, ignoreCase = true))
                }
                .take(2)
                .map { tab ->
                    AddressSuggestion.OpenTabItem(
                        key = "tab_${tab.id}",
                        title = tab.title.ifBlank { UrlResolver.extractHost(tab.url) },
                        url = tab.url,
                        tabId = tab.id,
                    )
                }
            val openTabUrls = openTabs.map { it.url }.toSet()
            val bookmarks = bookmarkRepository.search(trimmed, limit = 3)
                .filter { it.url !in openTabUrls }
                .map {
                    AddressSuggestion.BookmarkItem(
                        key = "bm_${it.id}",
                        title = it.title,
                        url = it.url,
                    )
                }
            val seenUrls = openTabUrls + bookmarks.map { it.url }
            val history = historyRepository.search(trimmed, limit = 5)
                .filter { it.url !in seenUrls }
                .take(4)
                .map {
                    AddressSuggestion.HistoryItem(
                        key = "hi_${it.id}",
                        title = it.title,
                        url = it.url,
                        id = it.id,
                    )
                }
            val localList: List<AddressSuggestion> = openTabs + bookmarks + history
            suggestions.value = localList

            if (snapshot.searchSuggestionsEnabled && trimmed.length >= 2) {
                delay(180L)
                val remoteQueries = SearchSuggestClient.fetch(
                    okHttpClient = okHttpClient,
                    engine = snapshot.activeSearchEngine,
                    query = trimmed,
                    limit = 4,
                )
                if (remoteQueries.isNotEmpty()) {
                    val remoteItems = remoteQueries.mapIndexed { idx, q ->
                        AddressSuggestion.RemoteSearchItem(
                            key = "remote_${idx}_$q",
                            title = q,
                            query = q,
                        )
                    }
                    suggestions.value = localList + remoteItems
                }
            }
        }
    }

    fun deleteHistorySuggestion(id: Long, currentQuery: String) {
        if (id <= 0L) return
        viewModelScope.launch {
            historyRepository.deleteById(id)
            updateSuggestions(currentQuery)
        }
    }

    fun switchTabByOffset(offset: Int): Boolean = tabManager.switchTabByOffset(offset)

    fun openFindInPage() {
        closeMenu()
        closeAddressBar()
        tabManager.openFindInPage()
    }

    fun closeFindInPage() = tabManager.closeFindInPage()

    fun findInPage(query: String) = tabManager.findInPage(query)

    fun findNext(forward: Boolean) = tabManager.findNext(forward)

    /** 通过应用内 OkHttpClient（跟随内置代理）安全加载长按图片缩略图，仅存内存且限大小。 */
    suspend fun loadImagePreview(url: String, isIncognito: Boolean): Bitmap? = withContext(ioDispatcher) {
        if (!UrlResolver.isHttpOrHttpsUrl(url)) return@withContext null
        runCatching {
            val builder = Request.Builder().url(url)
            val pageUrl = tabManager.activeTabState.value.url
            if (pageUrl.isNotBlank()) builder.header("Referer", pageUrl)
            val ua = tabManager.getActiveUserAgent()
            if (ua.isNotBlank()) builder.header("User-Agent", ua)
            val cookie = tabManager.getCookiesForUrl(url, isIncognito)
            if (cookie.isNotBlank()) builder.header("Cookie", cookie)
            okHttpClient.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val contentType = response.header("Content-Type").orEmpty()
                if (contentType.isNotBlank() && !contentType.startsWith("image/", ignoreCase = true)) {
                    return@use null
                }
                val bytes = readLimitedBytes(response.body.byteStream(), MAX_PREVIEW_BYTES) ?: return@use null
                decodeScaledPreview(bytes, MAX_PREVIEW_PX)
            }
        }.getOrNull()
    }

    private fun readLimitedBytes(stream: java.io.InputStream, maxBytes: Int): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val read = stream.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun decodeScaledPreview(bytes: ByteArray, maxEdgePx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxEdgePx * 2 || bounds.outHeight / sample > maxEdgePx * 2) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
    }

    companion object {
        private const val MAX_PREVIEW_BYTES = 2 * 1024 * 1024
        private const val MAX_PREVIEW_PX = 160
    }

    fun selectSearchEngine(engine: SearchEngine) {
        // Temporary per-search override (global default is changed in Settings)
        overrideSearchEngine.value = engine
    }

    fun allowExternalAppForHost(host: String) {
        if (host.isBlank() || uiState.value.tab.isIncognito) return
        viewModelScope.launch {
            val existing = siteSettingRepository.get(host) ?: SiteSetting(host = host)
            siteSettingRepository.upsert(existing.copy(externalAppAllowed = true))
        }
    }

    fun openUrlInNewTab(
        url: String,
        isIncognito: Boolean = false,
        select: Boolean = true,
    ): String {
        return tabManager.createTab(
            url = url,
            isIncognito = isIncognito,
            parentId = tabManager.activeTabId.value,
            select = select,
        )
    }

    fun selectTab(tabId: String) {
        closeAddressBar()
        closeMenu()
        tabManager.selectTab(tabId)
    }

    fun switchToOtherSection(): Boolean {
        closeMenu()
        closeAddressBar()
        return tabManager.switchToSection(isIncognito = !uiState.value.tab.isIncognito)
    }

    fun closeAllIncognitoTabs() {
        closeMenu()
        closeAddressBar()
        tabManager.closeAllTabs(isIncognito = true)
    }

    fun setIncognitoBlockThirdPartyCookies(block: Boolean) {
        tabManager.setIncognitoBlockThirdPartyCookies(block)
    }

    fun proceedPastSslError() {
        tabManager.proceedPastSslError()
    }

    fun enqueueSimpleDownload(url: String, isIncognito: Boolean, onStarted: () -> Unit) {
        viewModelScope.launch {
            val pageUrl = tabManager.activeTabState.value.url
            val headers = buildMap {
                val userAgent = tabManager.getActiveUserAgent()
                if (userAgent.isNotBlank()) put("User-Agent", userAgent)
                if (pageUrl.isNotBlank()) put("Referer", pageUrl)
                val cookie = tabManager.getCookiesForUrl(url, isIncognito)
                if (cookie.isNotBlank()) put("Cookie", cookie)
            }
            downloadManager.enqueue(
                NewDownloadRequest(
                    url = url,
                    headers = headers,
                    threadCount = uiState.value.downloadThreads,
                    isIncognito = isIncognito,
                ),
            )
            onStarted()
        }
    }

    fun toggleAdBlockForCurrentSite() {
        val tab = uiState.value.tab
        val host = UrlResolver.extractHost(tab.url)
        if (host.isBlank()) return
        // 无痕模式下仅改内存会话白名单，避免把无痕访问域名写入磁盘数据库
        if (tab.isIncognito) {
            val currentlyWhitelisted = adBlockEngine.isSiteWhitelisted(host, isIncognito = true)
            adBlockEngine.setIncognitoSiteWhitelisted(host, !currentlyWhitelisted)
            incognitoAdBlockVersion.value++
            tabManager.reload()
            return
        }
        viewModelScope.launch {
            val existing = siteSettingRepository.get(host) ?: SiteSetting(host = host)
            val nextEnabled = !existing.adBlockEnabled
            adBlockEngine.setSiteWhitelisted(host, !nextEnabled)
            siteSettingRepository.upsert(existing.copy(adBlockEnabled = nextEnabled))
            tabManager.reload()
        }
    }

    fun allowBlockedRequestHost(host: String) {
        if (host.isBlank()) return
        adBlockEngine.allowRequestHost(host, isIncognito = uiState.value.tab.isIncognito)
        tabManager.reload()
    }

    fun setCurrentSiteProxyPolicy(policy: ProxyDomainPolicy?) {
        val tab = uiState.value.tab
        if (tab.isIncognito) return
        val normalized = UrlResolver.extractHost(tab.url).lowercase().removePrefix("www.")
        if (normalized.isBlank()) return
        viewModelScope.launch {
            userSettingsRepository.update { settings ->
                val updated = if (policy == null) {
                    settings.proxyDomainRules - normalized
                } else {
                    settings.proxyDomainRules + (normalized to policy)
                }
                settings.copy(proxyDomainRules = updated)
            }
        }
    }

    fun updateCurrentSitePermission(resource: String, policy: PermissionPolicy) {
        if (uiState.value.tab.isIncognito) return
        val url = uiState.value.tab.url
        if (url.isBlank()) return
        updatePermissionPolicy(url, listOf(resource), policy)
    }

    fun updatePermissionPolicy(
        origin: String,
        resources: List<String>,
        policy: PermissionPolicy,
    ) {
        if (uiState.value.tab.isIncognito) return
        val host = UrlResolver.extractHost(origin).lowercase()
        if (host.isBlank()) return
        viewModelScope.launch {
            val existing = siteSettingRepository.get(host) ?: SiteSetting(host = host)
            val updated = if (policy == PermissionPolicy.Allow) {
                existing.copy(
                    cameraPermission = if (android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE in resources) {
                        PermissionPolicy.Allow
                    } else {
                        existing.cameraPermission
                    },
                    microphonePermission = if (android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE in resources) {
                        PermissionPolicy.Allow
                    } else {
                        existing.microphonePermission
                    },
                )
            } else {
                existing.copy(
                    cameraPermission = if (android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE in resources) {
                        policy
                    } else {
                        existing.cameraPermission
                    },
                    microphonePermission = if (android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE in resources) {
                        policy
                    } else {
                        existing.microphonePermission
                    },
                )
            }
            siteSettingRepository.upsert(updated)
        }
    }

    fun cycleWebDarkMode() {
        viewModelScope.launch {
            userSettingsRepository.update { s ->
                val next = when (s.webDarkMode) {
                    WebDarkMode.Off -> WebDarkMode.FollowApp
                    WebDarkMode.FollowApp -> WebDarkMode.ForceDark
                    WebDarkMode.ForceDark -> WebDarkMode.Off
                }
                s.copy(webDarkMode = next)
            }
        }
    }

    fun toggleProxyFromMenu(onNeedProxyPage: () -> Unit = {}) {
        val currentState = proxyController.status.value.runtimeState
        if (currentState == ProxyRuntimeState.Starting) return
        if (currentState == ProxyRuntimeState.Running) {
            proxyController.stop()
            return
        }
        viewModelScope.launch {
            val nodes = proxyRepository.getNodes()
            val savedProxy = uiState.value.proxyStatus
            if (nodes.isEmpty() || !savedProxy.coreAvailable) {
                onNeedProxyPage()
            } else {
                val persisted = userSettingsRepository.userSettings.first().proxy
                val mode = if (savedProxy.activePort != null) savedProxy.mode else persisted.mode
                val selectedId = savedProxy.selectedNodeId ?: persisted.selectedNodeId
                val preferredNode = selectedId?.let { id -> nodes.firstOrNull { it.id == id } }
                if (preferredNode != null) {
                    proxyController.selectNode(preferredNode)
                }
                proxyController.setAllowPinSha256Insecure(persisted.allowPinSha256Insecure)
                proxyController.start(nodes, mode)
            }
        }
    }

    fun exitApp(onFinish: () -> Unit, onError: (Throwable) -> Unit = {}) {
        viewModelScope.launch {
            try {
                tabManager.closeAllTabs(isIncognito = true)
                downloadManager.clearIncognitoRecords()
                val clearSet = userSettingsRepository.userSettings.first().clearDataOnExit
                if (ClearDataType.History in clearSet) {
                    historyRepository.clear(ClearTimeRange.All)
                }
                if (ClearDataType.CookiesAndSiteData in clearSet || ClearDataType.Cache in clearSet) {
                    tabManager.clearAllWebData(
                        clearCookies = ClearDataType.CookiesAndSiteData in clearSet,
                        clearCache = ClearDataType.Cache in clearSet,
                    )
                }
                if (ClearDataType.DownloadRecords in clearSet) {
                    downloadManager.clearRecords(sinceTimestamp = 0L)
                }
                proxyController.stopAndWait()
                onFinish()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                onError(error)
            }
        }
    }

    fun submitInput(input: String) {
        val engine = uiState.value.activeSearchEngine
        closeAddressBar()
        tabManager.loadInput(input, engine)
    }

    fun openUrl(url: String) {
        closeAddressBar()
        tabManager.loadUrl(url)
    }

    fun openMenu() {
        isMenuVisible.value = true
    }

    fun closeMenu() {
        isMenuVisible.value = false
    }

    fun captureActiveThumbnail() {
        tabManager.captureActiveThumbnail()
    }

    fun newTab(isIncognito: Boolean = false) {
        closeMenu()
        closeAddressBar()
        tabManager.createTab(isIncognito = isIncognito, select = true)
    }

    fun closeCurrentTab() {
        closeMenu()
        closeAddressBar()
        tabManager.closeTab(tabManager.activeTabId.value)
    }

    fun goHome(): Boolean {
        closeMenu()
        closeAddressBar()
        val hadPage = !uiState.value.tab.isNewTab
        tabManager.goHome()
        return hadPage
    }

    fun undoGoHome() {
        tabManager.undoGoHome()
    }

    fun toggleCurrentBookmark(onResult: (Boolean) -> Unit) {
        val tab = uiState.value.tab
        if (tab.url.isBlank()) return
        viewModelScope.launch {
            val added = bookmarkRepository.toggleBookmark(
                title = tab.title.ifBlank { tab.url },
                url = tab.url,
            )
            onResult(added)
        }
    }

    fun startDownload(
        request: BrowserRequest.Download,
        fileName: String,
        threadCount: Int,
        onStarted: () -> Unit,
    ) {
        viewModelScope.launch {
            val headers = buildMap {
                if (request.userAgent.isNotBlank()) put("User-Agent", request.userAgent)
                if (request.cookie.isNotBlank()) put("Cookie", request.cookie)
                if (request.referer.isNotBlank()) put("Referer", request.referer)
            }
            downloadManager.enqueue(
                NewDownloadRequest(
                    url = request.url,
                    suggestedFileName = fileName,
                    mimeType = request.mimeType,
                    contentLength = request.contentLength,
                    headers = headers,
                    threadCount = threadCount,
                    isIncognito = request.isIncognito,
                ),
            )
            onStarted()
        }
    }

    fun reload() = tabManager.reload()

    fun stopLoading() = tabManager.stopLoading()

    fun toggleDesktopMode() = tabManager.toggleDesktopMode()

    fun pinShortcut(title: String, url: String) {
        val cleanUrl = url.trim()
        val host = UrlResolver.extractHost(cleanUrl).lowercase()
        if (host.isBlank() || !UrlResolver.isHttpOrHttpsUrl(cleanUrl)) return
        val label = title.trim().ifBlank { host }
        viewModelScope.launch {
            userSettingsRepository.update { settings ->
                val deduped = settings.pinnedShortcuts.filterNot { it.host.equals(host, ignoreCase = true) }
                settings.copy(
                    pinnedShortcuts = deduped + PinnedShortcut(host = host, url = cleanUrl, title = label),
                    hiddenShortcutHosts = settings.hiddenShortcutHosts - host,
                )
            }
        }
    }

    fun unpinShortcut(host: String) {
        val normalized = host.trim().lowercase()
        if (normalized.isEmpty()) return
        viewModelScope.launch {
            userSettingsRepository.update { settings ->
                settings.copy(
                    pinnedShortcuts = settings.pinnedShortcuts.filterNot {
                        it.host.equals(normalized, ignoreCase = true)
                    },
                )
            }
        }
    }

    fun hideTopSite(host: String) {
        if (host.isBlank()) return
        viewModelScope.launch {
            userSettingsRepository.update { settings ->
                hideTopSiteFromSettings(settings, host)
            }
        }
    }

    fun loadShortcutFavicon(url: String): Bitmap? =
        tabManager.loadFavicon(url, isIncognito = false)

    fun goBack(): Boolean = tabManager.goBack()

    fun goForward(): Boolean = tabManager.goForward()

    fun getBackHistory(): List<BackHistoryItem> = tabManager.getBackHistory()

    fun navigateHistoryBySteps(steps: Int) = tabManager.navigateHistoryBySteps(steps)

    fun hideCustomView() = tabManager.hideCustomView()

    fun recoverFromCrash() = tabManager.recoverFromCrash()

    fun activeTabIndexInSection(): Int {
        val active = tabManager.activeTabState.value
        val sectionTabs = tabManager.tabs.value.filter { it.isIncognito == active.isIncognito }
        return sectionTabs.indexOfFirst { it.id == active.id }.coerceAtLeast(0)
    }

    fun loadActiveThumbnail(): android.graphics.Bitmap? {
        val active = tabManager.activeTabState.value
        return tabManager.loadThumbnail(active.id, active.isIncognito)
    }
}
