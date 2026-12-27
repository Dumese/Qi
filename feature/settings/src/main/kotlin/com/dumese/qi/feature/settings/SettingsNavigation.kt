package com.dumese.qi.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.WifiLock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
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
import com.dumese.qi.core.model.FilterList
import com.dumese.qi.core.model.SearchEngine
import com.dumese.qi.core.model.ThemeMode
import com.dumese.qi.core.model.UserSettings
import com.dumese.qi.core.model.WebDarkMode
import com.dumese.qi.core.ui.component.ChromeCardPosition
import com.dumese.qi.core.ui.component.QiTopAppBar
import com.dumese.qi.core.ui.component.qiMaxContentWidth
import com.dumese.qi.core.designsystem.theme.qiListBackdrop
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import com.dumese.qi.core.common.dispatcher.IoDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import android.net.Uri
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.util.Calendar
import javax.inject.Inject

@Serializable
data object SettingsNavKey : NavKey

@Serializable
data object SiteSettingsNavKey : NavKey

@Serializable
data object FilterListsNavKey : NavKey

fun EntryProviderScope<NavKey>.settingsEntries(
    onBack: () -> Unit = {},
    onOpenProxy: () -> Unit = {},
    onOpenLocation: () -> Unit = {},
    onOpenSiteSettings: () -> Unit = {},
    onOpenFilterLists: () -> Unit = {},
) {
    entry<SettingsNavKey> {
        SettingsRoute(
            onBack = onBack,
            onOpenProxy = onOpenProxy,
            onOpenLocation = onOpenLocation,
            onOpenSiteSettings = onOpenSiteSettings,
            onOpenFilterLists = onOpenFilterLists,
        )
    }
    entry<SiteSettingsNavKey> {
        SiteSettingsRoute(onBack = onBack)
    }
    entry<FilterListsNavKey> {
        FilterListsRoute(onBack = onBack)
    }
}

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsRoute(
    onBack: () -> Unit,
    onOpenProxy: () -> Unit,
    onOpenLocation: () -> Unit,
    onOpenSiteSettings: () -> Unit,
    onOpenFilterLists: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val searchEngines by viewModel.searchEngines.collectAsStateWithLifecycle()
    val ruleCount by viewModel.ruleCount.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showEngineDialog by remember { mutableStateOf(false) }
    var showAddEngineDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showWebDarkDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }
    var showClearOnExitDialog by remember { mutableStateOf(false) }
    var showTextZoomDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showProxyExportWarning by remember { mutableStateOf(false) }
    var pendingImportJson by remember { mutableStateOf<Pair<String, BackupPayload>?>(null) }

    val exportedMsg = stringResource(R.string.settings_backup_exported)
    val importedMsg = stringResource(R.string.settings_backup_imported)
    val importedBookmarksFmt = stringResource(R.string.settings_bookmarks_imported_count)
    val backupErrorFmt = stringResource(R.string.settings_backup_error)
    val backupInvalidMsg = stringResource(R.string.settings_backup_invalid)
    val clearedMsg = stringResource(R.string.settings_data_cleared)
    val clearFailedFmt = stringResource(R.string.settings_clear_failed)
    val appVersion = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty().ifBlank { "1.0" }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val json = viewModel.exportBackupJson()
                    viewModel.writeText(uri, json)
                    snackbarHostState.showSnackbar(exportedMsg)
                }.onFailure { err ->
                    snackbarHostState.showSnackbar(backupErrorFmt.format(err.message ?: "I/O error"))
                }
            }
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val raw = viewModel.readText(uri)
                    val parsed = viewModel.parseBackupSummary(raw)
                    if (parsed == null) {
                        snackbarHostState.showSnackbar(backupInvalidMsg)
                    } else {
                        pendingImportJson = raw to parsed
                    }
                }.onFailure { err ->
                    snackbarHostState.showSnackbar(backupErrorFmt.format(err.message ?: "I/O error"))
                }
            }
        }
    }

    val exportBookmarksLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/html"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val html = viewModel.exportBookmarksHtml()
                    viewModel.writeText(uri, html)
                    snackbarHostState.showSnackbar(exportedMsg)
                }.onFailure { err ->
                    snackbarHostState.showSnackbar(backupErrorFmt.format(err.message ?: "I/O error"))
                }
            }
        }
    }

    val importBookmarksLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val html = viewModel.readText(uri)
                    val count = viewModel.importBookmarksHtml(html)
                    snackbarHostState.showSnackbar(importedBookmarksFmt.format(count))
                }.onFailure { err ->
                    snackbarHostState.showSnackbar(backupErrorFmt.format(err.message ?: "I/O error"))
                }
            }
        }
    }

    val pageBackground = MaterialTheme.qiListBackdrop
    Scaffold(
        containerColor = pageBackground,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            QiTopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .qiMaxContentWidth()
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding()),
            contentPadding = PaddingValues(bottom = innerPadding.calculateBottomPadding() + 28.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item { SectionHeader(stringResource(R.string.settings_group_general), isFirst = true) }
            item {
                val active = searchEngines.firstOrNull { it.id == settings.searchEngineId }
                    ?: SearchEngine.defaultForLocale()
                ChromeSettingCardRow(
                    position = ChromeCardPosition.First,
                    title = stringResource(R.string.settings_search_engine),
                    subtitle = active.name,
                    onClick = { showEngineDialog = true },
                    icon = Icons.Rounded.Search,
                )
            }
            item {
                ChromeSettingSwitchRow(
                    position = ChromeCardPosition.Middle,
                    title = stringResource(R.string.settings_restore_tabs),
                    checked = settings.restoreTabsOnLaunch,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(restoreTabsOnLaunch = v) } },
                    icon = Icons.Rounded.Restore,
                )
            }
            item {
                ChromeSettingCardRow(
                    position = ChromeCardPosition.Last,
                    title = stringResource(R.string.settings_language),
                    subtitle = currentLanguageLabel(),
                    onClick = { showLanguageDialog = true },
                    icon = Icons.Rounded.Language,
                )
            }

            item { SectionHeader(stringResource(R.string.settings_group_appearance)) }
            item {
                ChromeSettingCardRow(
                    position = ChromeCardPosition.First,
                    title = stringResource(R.string.settings_theme_mode),
                    subtitle = themeModeLabel(settings.themeMode),
                    onClick = { showThemeDialog = true },
                    icon = Icons.Rounded.Palette,
                )
            }
            item {
                ChromeSettingSwitchRow(
                    position = ChromeCardPosition.Middle,
                    title = stringResource(R.string.settings_dynamic_color),
                    checked = settings.dynamicColor,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(dynamicColor = v) } },
                    icon = Icons.Rounded.AutoAwesome,
                )
            }
            item {
                ChromeSettingCardRow(
                    position = ChromeCardPosition.Middle,
                    title = stringResource(R.string.settings_web_dark),
                    subtitle = webDarkModeLabel(settings.webDarkMode),
                    onClick = { showWebDarkDialog = true },
                    icon = Icons.Rounded.DarkMode,
                )
            }
            item {
                ChromeSettingCardRow(
                    position = ChromeCardPosition.Middle,
                    title = stringResource(R.string.settings_text_zoom),
                    subtitle = stringResource(R.string.settings_text_zoom_value, settings.textZoom),
                    onClick = { showTextZoomDialog = true },
                    icon = Icons.Rounded.TextFields,
                )
            }
            item {
                ChromeSettingSwitchRow(
                    position = ChromeCardPosition.Middle,
                    title = stringResource(R.string.settings_toolbar_autohide),
                    checked = settings.toolbarAutoHide,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(toolbarAutoHide = v) } },
                    icon = Icons.Rounded.Visibility,
                )
            }
            item {
                ChromeSettingSwitchRow(
                    position = ChromeCardPosition.Last,
                    title = stringResource(R.string.settings_bottom_toolbar),
                    subtitle = stringResource(R.string.settings_bottom_toolbar_desc),
                    checked = settings.bottomToolbar,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(bottomToolbar = v) } },
                    icon = Icons.Rounded.VerticalAlignBottom,
                )
            }

            item { SectionHeader(stringResource(R.string.settings_group_privacy)) }
            item {
                ChromeSettingSwitchRow(
                    position = ChromeCardPosition.First,
                    title = stringResource(R.string.settings_adblock),
                    subtitle = stringResource(R.string.settings_adblock_rules, ruleCount),
                    checked = settings.adBlockEnabled,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(adBlockEnabled = v) } },
                    icon = Icons.Rounded.Shield,
                )
            }
            item {
                ChromeSettingSwitchRow(
                    position = ChromeCardPosition.Middle,
                    title = stringResource(R.string.settings_tracking_protection),
                    checked = settings.trackingProtection,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(trackingProtection = v) } },
                    icon = Icons.Rounded.Security,
                )
            }
            item {
                ChromeSettingSwitchRow(
                    position = ChromeCardPosition.Middle,
                    title = stringResource(R.string.settings_block_third_party_cookies),
                    checked = settings.blockThirdPartyCookies,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(blockThirdPartyCookies = v) } },
                    icon = Icons.Rounded.Cookie,
                )
            }
            item {
                ChromeSettingSwitchRow(
                    position = ChromeCardPosition.Middle,
                    title = stringResource(R.string.settings_safe_browsing),
                    checked = settings.safeBrowsing,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(safeBrowsing = v) } },
                    icon = Icons.Rounded.VerifiedUser,
                )
            }
            item {
                ChromeSettingSwitchRow(
                    position = ChromeCardPosition.Middle,
                    title = stringResource(R.string.settings_webrtc_protection),
                    checked = settings.webRtcLeakProtection,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(webRtcLeakProtection = v) } },
                    icon = Icons.Rounded.WifiLock,
                )
            }
            item {
                ChromeSettingSwitchRow(
                    position = ChromeCardPosition.Middle,
                    title = stringResource(R.string.settings_incognito_secure),
                    checked = settings.incognitoSecureFlag,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(incognitoSecureFlag = v) } },
                    icon = Icons.Rounded.VisibilityOff,
                )
            }
            item {
                ChromeSettingCardRow(
                    position = ChromeCardPosition.Middle,
                    title = stringResource(R.string.settings_filter_lists),
                    onClick = onOpenFilterLists,
                    icon = Icons.Rounded.FilterAlt,
                    trailing = { ChevronIcon() },
                )
            }
            item {
                ChromeSettingCardRow(
                    position = ChromeCardPosition.Middle,
                    title = stringResource(R.string.settings_site_settings),
                    onClick = onOpenSiteSettings,
                    icon = Icons.Rounded.Public,
                    trailing = { ChevronIcon() },
                )
            }
            item {
                val clearSummary = if (settings.clearDataOnExit.isEmpty()) {
                    stringResource(R.string.settings_off)
                } else {
                    settings.clearDataOnExit.map { clearDataTypeLabel(it) }.joinToString(", ")
                }
                ChromeSettingCardRow(
                    position = ChromeCardPosition.Middle,
                    title = stringResource(R.string.settings_clear_on_exit),
                    subtitle = clearSummary,
                    onClick = { showClearOnExitDialog = true },
                    icon = Icons.Rounded.CleaningServices,
                )
            }
            item {
                ChromeSettingCardRow(
                    position = ChromeCardPosition.Last,
                    title = stringResource(R.string.settings_clear_data),
                    onClick = { showClearDialog = true },
                    icon = Icons.Rounded.DeleteSweep,
                )
            }

            item { SectionHeader(stringResource(R.string.settings_group_downloads)) }
            item {
                ChromeSettingSliderRow(
                    position = ChromeCardPosition.First,
                    titleProvider = { v -> stringResource(R.string.settings_download_threads, v) },
                    value = settings.downloadThreads,
                    valueRange = 1..16,
                    icon = Icons.Rounded.Speed,
                    onValueCommit = { v ->
                        viewModel.updateSettings { it.copy(downloadThreads = v.coerceIn(1, 16)) }
                    },
                )
            }
            item {
                ChromeSettingSliderRow(
                    position = ChromeCardPosition.Middle,
                    titleProvider = { v -> stringResource(R.string.settings_max_concurrent_downloads, v) },
                    value = settings.maxConcurrentDownloads,
                    valueRange = 1..8,
                    icon = Icons.Rounded.CloudDownload,
                    onValueCommit = { v ->
                        viewModel.updateSettings { it.copy(maxConcurrentDownloads = v.coerceIn(1, 8)) }
                    },
                )
            }
            item {
                ChromeSettingCardRow(
                    position = ChromeCardPosition.Last,
                    title = stringResource(R.string.settings_download_location_title),
                    subtitle = stringResource(R.string.settings_download_location_desc),
                    onClick = null,
                    icon = Icons.Rounded.FolderOpen,
                    muted = true,
                )
            }

            item { SectionHeader(stringResource(R.string.settings_group_features)) }
            item {
                ChromeSettingCardRow(
                    position = ChromeCardPosition.First,
                    title = stringResource(R.string.settings_proxy),
                    onClick = onOpenProxy,
                    icon = Icons.Rounded.VpnKey,
                    trailing = { ChevronIcon() },
                )
            }
            item {
                ChromeSettingCardRow(
                    position = ChromeCardPosition.Last,
                    title = stringResource(R.string.settings_location),
                    onClick = onOpenLocation,
                    icon = Icons.Rounded.LocationOn,
                    trailing = { ChevronIcon() },
                )
            }

            item { SectionHeader(stringResource(R.string.settings_group_backup)) }
            item {
                ChromeSettingCardRow(
                    position = ChromeCardPosition.First,
                    title = stringResource(R.string.settings_export_bookmarks),
                    onClick = { exportBookmarksLauncher.launch("qi_bookmarks.html") },
                    icon = Icons.Rounded.UploadFile,
                )
            }
            item {
                ChromeSettingCardRow(
                    position = ChromeCardPosition.Middle,
                    title = stringResource(R.string.settings_import_bookmarks),
                    onClick = { importBookmarksLauncher.launch(arrayOf("text/html", "*/*")) },
                    icon = Icons.Rounded.FileDownload,
                )
            }
            item {
                ChromeSettingCardRow(
                    position = ChromeCardPosition.Middle,
                    title = stringResource(R.string.settings_export_backup),
                    onClick = {
                        scope.launch {
                            if (viewModel.hasProxyCredentials()) {
                                showProxyExportWarning = true
                            } else {
                                exportJsonLauncher.launch("qi_backup.json")
                            }
                        }
                    },
                    icon = Icons.Rounded.SettingsBackupRestore,
                )
            }
            item {
                ChromeSettingCardRow(
                    position = ChromeCardPosition.Last,
                    title = stringResource(R.string.settings_import_backup),
                    onClick = { importJsonLauncher.launch(arrayOf("application/json", "*/*")) },
                    icon = Icons.Rounded.Restore,
                )
            }

            item { SectionHeader(stringResource(R.string.settings_group_about)) }
            item {
                ChromeSettingCardRow(
                    position = ChromeCardPosition.Single,
                    title = stringResource(R.string.settings_about_title),
                    subtitle = stringResource(R.string.settings_about_subtitle, appVersion),
                    onClick = { showAboutDialog = true },
                    icon = Icons.Rounded.Info,
                )
            }
        }
    }

    if (showEngineDialog) {
        val currentId = searchEngines.firstOrNull { it.id == settings.searchEngineId }?.id
            ?: SearchEngine.defaultForLocale().id
        SearchEnginePickerDialog(
            searchEngines = searchEngines,
            currentId = currentId,
            onSelect = { id ->
                viewModel.updateSettings { it.copy(searchEngineId = id) }
                showEngineDialog = false
            },
            onAddCustom = {
                showEngineDialog = false
                showAddEngineDialog = true
            },
            onDeleteCustom = { id -> viewModel.deleteCustomSearchEngine(id) },
            onDismiss = { showEngineDialog = false },
        )
    }

    if (showAddEngineDialog) {
        AddSearchEngineDialog(
            onConfirm = { name, template ->
                viewModel.addCustomSearchEngine(name, template)
                showAddEngineDialog = false
            },
            onDismiss = { showAddEngineDialog = false },
        )
    }

    if (showThemeDialog) {
        OptionDialog(
            title = stringResource(R.string.settings_theme_mode),
            options = ThemeMode.entries.map { themeModeLabel(it) },
            selectedIndex = settings.themeMode.ordinal,
            onSelect = { idx ->
                viewModel.updateSettings { it.copy(themeMode = ThemeMode.entries[idx]) }
                showThemeDialog = false
            },
            onDismiss = { showThemeDialog = false },
        )
    }

    if (showWebDarkDialog) {
        OptionDialog(
            title = stringResource(R.string.settings_web_dark),
            options = WebDarkMode.entries.map { webDarkModeLabel(it) },
            selectedIndex = settings.webDarkMode.ordinal,
            onSelect = { idx ->
                viewModel.updateSettings { it.copy(webDarkMode = WebDarkMode.entries[idx]) }
                showWebDarkDialog = false
            },
            onDismiss = { showWebDarkDialog = false },
        )
    }

    if (showLanguageDialog) {
        val systemLabel = stringResource(R.string.settings_language_system)
        val locales = listOf(
            "" to systemLabel,
            "en" to "English",
            "zh-CN" to "简体中文",
            "zh-TW" to "繁體中文",
            "ja" to "日本語",
        )
        OptionDialog(
            title = stringResource(R.string.settings_language),
            options = locales.map { it.second },
            selectedIndex = matchLocaleOptionIndex(AppCompatDelegate.getApplicationLocales().toLanguageTags()),
            onSelect = { idx ->
                val tag = locales[idx].first
                val list = if (tag.isEmpty()) LocaleListCompat.getEmptyLocaleList()
                else LocaleListCompat.forLanguageTags(tag)
                AppCompatDelegate.setApplicationLocales(list)
                showLanguageDialog = false
            },
            onDismiss = { showLanguageDialog = false },
        )
    }

    if (showClearDialog) {
        ClearBrowsingDataDialog(
            onConfirm = { range, history, cookies, cache, downloads ->
                viewModel.clearBrowsingData(
                    range = range,
                    clearHistory = history,
                    clearCookies = cookies,
                    clearCache = cache,
                    clearDownloads = downloads,
                    onDone = {
                        scope.launch { snackbarHostState.showSnackbar(clearedMsg) }
                    },
                    onError = { error ->
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                clearFailedFmt.format(
                                    error.message ?: error.javaClass.simpleName,
                                ),
                            )
                        }
                    },
                )
                showClearDialog = false
            },
            onDismiss = { showClearDialog = false },
        )
    }

    if (showClearOnExitDialog) {
        ClearOnExitDialog(
            initialSelection = settings.clearDataOnExit,
            onConfirm = { selected ->
                viewModel.updateSettings { it.copy(clearDataOnExit = selected) }
                showClearOnExitDialog = false
            },
            onDismiss = { showClearOnExitDialog = false },
        )
    }

    if (showTextZoomDialog) {
        TextZoomDialog(
            initialZoom = settings.textZoom,
            onConfirm = { zoom ->
                viewModel.updateSettings { it.copy(textZoom = zoom) }
                showTextZoomDialog = false
            },
            onDismiss = { showTextZoomDialog = false },
        )
    }

    if (showAboutDialog) {
        AboutQiDialog(
            context = context,
            appVersion = appVersion,
            onDismiss = { showAboutDialog = false },
        )
    }

    if (showProxyExportWarning) {
        ProxyExportWarningDialog(
            onConfirm = {
                showProxyExportWarning = false
                exportJsonLauncher.launch("qi_backup.json")
            },
            onDismiss = { showProxyExportWarning = false },
        )
    }

    pendingImportJson?.let { (raw, payload) ->
        ImportBackupSummaryDialog(
            payload = payload,
            onConfirm = { replaceExisting ->
                pendingImportJson = null
                scope.launch {
                    runCatching {
                        viewModel.importBackupJson(raw, replaceExisting = replaceExisting)
                        snackbarHostState.showSnackbar(importedMsg)
                    }.onFailure { err ->
                        snackbarHostState.showSnackbar(backupErrorFmt.format(err.message ?: "Import failed"))
                    }
                }
            },
            onDismiss = { pendingImportJson = null },
        )
    }
}
