package com.dumese.qi.feature.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dumese.qi.core.adblock.AdBlockEngine
import com.dumese.qi.core.browser.TabManager
import com.dumese.qi.core.data.adblock.FilterListFileStore
import com.dumese.qi.core.data.backup.BookmarkTreeNode
import com.dumese.qi.core.data.backup.BackupRestoreService
import com.dumese.qi.core.data.backup.JsonBackupCodec
import com.dumese.qi.core.data.backup.NetscapeBookmarkCodec
import com.dumese.qi.core.data.repository.BookmarkRepository
import com.dumese.qi.core.data.repository.FilterListRepository
import com.dumese.qi.core.data.repository.HistoryRepository
import com.dumese.qi.core.data.repository.LocationProfileRepository
import com.dumese.qi.core.data.repository.ProxyRepository
import com.dumese.qi.core.data.repository.SearchEngineRepository
import com.dumese.qi.core.data.repository.SiteSettingRepository
import com.dumese.qi.core.data.repository.UserSettingsRepository
import com.dumese.qi.core.download.DownloadManager
import com.dumese.qi.core.model.BackupPayload
import com.dumese.qi.core.model.ClearTimeRange
import com.dumese.qi.core.model.SearchEngine
import com.dumese.qi.core.model.UserSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import com.dumese.qi.core.common.dispatcher.IoDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.util.Calendar
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val userSettingsRepository: UserSettingsRepository,
    private val bookmarkRepository: BookmarkRepository,
    private val historyRepository: HistoryRepository,
    private val siteSettingRepository: SiteSettingRepository,
    private val filterListRepository: FilterListRepository,
    private val filterListFileStore: FilterListFileStore,
    private val proxyRepository: ProxyRepository,
    private val locationProfileRepository: LocationProfileRepository,
    private val searchEngineRepository: SearchEngineRepository,
    private val tabManager: TabManager,
    private val downloadManager: DownloadManager,
    private val adBlockEngine: AdBlockEngine,
    private val backupRestoreService: BackupRestoreService,
    @param:ApplicationContext private val appContext: Context,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    val settings: StateFlow<UserSettings> = userSettingsRepository.userSettings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = UserSettings(),
    )

    val searchEngines: StateFlow<List<SearchEngine>> = searchEngineRepository.observeAll().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SearchEngine.BuiltIn,
    )

    val ruleCount: StateFlow<Int> = adBlockEngine.ruleCount

    fun addCustomSearchEngine(name: String, template: String) {
        if (name.isBlank() || !template.contains("%s")) return
        viewModelScope.launch {
            val id = searchEngineRepository.addCustom(name, template)
            userSettingsRepository.update { it.copy(searchEngineId = id) }
        }
    }

    fun deleteCustomSearchEngine(id: Long) {
        viewModelScope.launch {
            searchEngineRepository.deleteCustom(id)
            userSettingsRepository.update {
                if (it.searchEngineId == id) it.copy(searchEngineId = 0L) else it
            }
        }
    }

    fun updateSettings(transform: (UserSettings) -> UserSettings) {
        viewModelScope.launch {
            userSettingsRepository.update { old ->
                val next = transform(old)
                adBlockEngine.setEnabled(next.adBlockEnabled)
                adBlockEngine.setTrackingProtectionEnabled(next.trackingProtection)
                next
            }
        }
    }

    fun clearBrowsingData(
        range: ClearTimeRange,
        clearHistory: Boolean,
        clearCookies: Boolean,
        clearCache: Boolean,
        clearDownloads: Boolean,
        onDone: () -> Unit = {},
        onError: (Throwable) -> Unit = {},
    ) {
        viewModelScope.launch {
            try {
                if (clearHistory) historyRepository.clear(range)
                if (clearCookies || clearCache) {
                    tabManager.clearAllWebData(clearCookies = clearCookies, clearCache = clearCache)
                }
                if (clearDownloads) {
                    downloadManager.clearRecords(sinceTimestamp = sinceTimestampFor(range))
                }
                onDone()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                onError(error)
            }
        }
    }

    private fun sinceTimestampFor(range: ClearTimeRange): Long = when (range) {
        ClearTimeRange.LastHour -> System.currentTimeMillis() - 60L * 60L * 1000L
        ClearTimeRange.Today -> Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        ClearTimeRange.All -> 0L
    }

    internal suspend fun loadStorageStats(): BrowsingStorageStats = withContext(ioDispatcher) {
        val historyCount = runCatching {
            historyRepository.count()
        }.getOrDefault(0)
        val downloadCount = downloadManager.tasks.value.size
        val webViewDir = File(appContext.dataDir, "app_webview")
        val cacheDirs = listOf(
            appContext.cacheDir,
            appContext.codeCacheDir,
            File(webViewDir, "Default/Cache"),
            File(webViewDir, "Default/Code Cache"),
            File(webViewDir, "Cache"),
        )
        val cacheBytes = cacheDirs.sumOf { directorySizeBytes(it) }
        BrowsingStorageStats(
            historyCount = historyCount,
            downloadCount = downloadCount,
            cacheBytes = cacheBytes,
        )
    }

    private fun directorySizeBytes(root: File): Long {
        if (!root.exists()) return 0L
        return runCatching {
            root.walkTopDown()
                .filter { it.isFile }
                .sumOf { it.length().coerceAtLeast(0L) }
        }.getOrDefault(0L)
    }

    suspend fun exportBookmarksHtml(): String = withContext(ioDispatcher) {
        val all = bookmarkRepository.observeAll().first()
        NetscapeBookmarkCodec.export(all)
    }

    suspend fun importBookmarksHtml(html: String): Int = withContext(ioDispatcher) {
        val tree = NetscapeBookmarkCodec.importTree(html)
        var importedCount = 0

        suspend fun insertNodes(nodes: List<BookmarkTreeNode>, parentId: Long?) {
            for (node in nodes) {
                if (node.isFolder) {
                    val folderId = bookmarkRepository.addFolder(node.title, parentId)
                    insertNodes(node.children, folderId)
                } else if (node.url.isNotBlank()) {
                    bookmarkRepository.addBookmark(node.title, node.url, parentId)
                    importedCount++
                }
            }
        }

        insertNodes(tree, null)
        importedCount
    }

    suspend fun exportBackupJson(): String = withContext(ioDispatcher) {
        val customEngines = searchEngineRepository.getAll().filter { !it.builtIn }
        val payload = BackupPayload(
            schemaVersion = 1,
            settings = userSettingsRepository.userSettings.first(),
            customSearchEngines = customEngines,
            siteSettings = siteSettingRepository.getAll(),
            filterLists = filterListRepository.getAll(),
            proxySubscriptions = proxyRepository.getSubscriptions(),
            proxyNodes = proxyRepository.getNodes(),
            locationProfiles = locationProfileRepository.getAll(),
        )
        JsonBackupCodec.encode(payload)
    }

    suspend fun importBackupJson(raw: String, replaceExisting: Boolean = false) = withContext(ioDispatcher) {
        val payload = JsonBackupCodec.decode(raw)
        val restored = backupRestoreService.restore(payload, replaceExisting)
        restored.removedFilterIds.forEach { filterListFileStore.deleteCache(it) }
        userSettingsRepository.update { restored.settings }

        adBlockEngine.setEnabled(restored.settings.adBlockEnabled)
        adBlockEngine.setTrackingProtectionEnabled(restored.settings.trackingProtection)
        adBlockEngine.clearSiteWhitelist()
        restored.siteSettings.forEach { site ->
            adBlockEngine.setSiteWhitelisted(site.host, !site.adBlockEnabled)
        }
        restored.addedFilters.forEach { filterListFileStore.downloadAndSave(it) }
        adBlockEngine.reloadRules(filterListFileStore.loadAllEnabledLines())
    }

    suspend fun hasProxyCredentials(): Boolean =
        proxyRepository.getNodes().isNotEmpty() || proxyRepository.getSubscriptions().isNotEmpty()

    suspend fun parseBackupSummary(raw: String): BackupPayload? = withContext(ioDispatcher) {
        runCatching { JsonBackupCodec.decode(raw) }.getOrNull()
    }

    suspend fun readText(uri: Uri): String = withContext(ioDispatcher) {
        appContext.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
            ?: error("Cannot open input stream")
    }

    suspend fun writeText(uri: Uri, content: String) = withContext(ioDispatcher) {
        appContext.contentResolver.openOutputStream(uri)?.use { it.write(content.encodeToByteArray()) }
            ?: error("Cannot open output stream")
    }
}
