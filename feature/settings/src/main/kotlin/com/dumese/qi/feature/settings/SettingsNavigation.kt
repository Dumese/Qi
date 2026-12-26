package com.dumese.qi.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import dagger.hilt.android.lifecycle.HiltViewModel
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
    ) {
        viewModelScope.launch {
            if (clearHistory) historyRepository.clear(range)
            if (clearCookies || clearCache) {
                tabManager.clearAllWebData(clearCookies = clearCookies, clearCache = clearCache)
            }
            if (clearDownloads) {
                downloadManager.clearCompleted(sinceTimestamp = sinceTimestampFor(range))
            }
            onDone()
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

    suspend fun exportBookmarksHtml(): String {
        val all = bookmarkRepository.observeAll().first()
        return NetscapeBookmarkCodec.export(all)
    }

    suspend fun importBookmarksHtml(html: String): Int {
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
        return importedCount
    }

    suspend fun exportBackupJson(): String {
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
        return JsonBackupCodec.encode(payload)
    }

    suspend fun importBackupJson(raw: String, replaceExisting: Boolean = false) {
        val payload = JsonBackupCodec.decode(raw)
        if (replaceExisting) {
            searchEngineRepository.getAll().filter { !it.builtIn }.forEach {
                searchEngineRepository.deleteCustom(it.id)
            }
            siteSettingRepository.getAll().forEach { siteSettingRepository.delete(it.host) }
            filterListRepository.getAll().forEach {
                filterListRepository.delete(it.id)
                filterListFileStore.deleteCache(it.id)
            }
            proxyRepository.getSubscriptions().forEach { proxyRepository.deleteSubscription(it.id) }
            proxyRepository.getNodes().forEach { proxyRepository.deleteNode(it.id) }
            locationProfileRepository.getAll().forEach { locationProfileRepository.delete(it.id) }
        }

        // 重映射所有自增主键 ID，避免恢复后 UserSettings 与站点规则中的引用悬空
        val existingEngines = searchEngineRepository.getAll().filter { !it.builtIn }
        val engineIdMap = mutableMapOf<Long, Long>()
        payload.customSearchEngines.forEach { eng ->
            val match = if (replaceExisting) null else {
                existingEngines.firstOrNull { it.name == eng.name && it.template == eng.template }
            }
            val newId = match?.id ?: searchEngineRepository.addCustom(eng.name, eng.template)
            if (eng.id != 0L) engineIdMap[eng.id] = newId
        }

        payload.siteSettings.forEach { siteSettingRepository.upsert(it) }

        val existingFilterUrls = if (replaceExisting) emptySet() else {
            filterListRepository.getAll().map { it.url.lowercase() }.toSet()
        }
        val addedFilters = mutableListOf<FilterList>()
        payload.filterLists.forEach { fl ->
            if (fl.url.lowercase() !in existingFilterUrls) {
                val newId = filterListRepository.add(fl.copy(id = 0))
                if (fl.enabled) addedFilters.add(fl.copy(id = newId))
            }
        }

        val existingSubs = if (replaceExisting) emptyList() else proxyRepository.getSubscriptions()
        val subIdMap = mutableMapOf<Long, Long>()
        payload.proxySubscriptions.forEach { sub ->
            val existing = existingSubs.firstOrNull { it.url.equals(sub.url, ignoreCase = true) }
            val newId = existing?.id ?: proxyRepository.addSubscription(sub.copy(id = 0))
            if (sub.id != 0L) subIdMap[sub.id] = newId
        }

        val existingNodeKeys = if (replaceExisting) emptySet() else {
            proxyRepository.getNodes().map { Triple(it.name, it.protocol, it.outboundJson) }.toSet()
        }
        val nodeIdMap = mutableMapOf<Long, Long>()
        payload.proxyNodes.forEach { node ->
            val key = Triple(node.name, node.protocol, node.outboundJson)
            if (key !in existingNodeKeys) {
                val remapped = node.copy(
                    id = 0,
                    subscriptionId = node.subscriptionId?.let { subIdMap[it] },
                )
                val newId = proxyRepository.addNode(remapped)
                if (node.id != 0L) nodeIdMap[node.id] = newId
            }
        }

        val existingProfiles = if (replaceExisting) emptyList() else locationProfileRepository.getAll()
        val profileIdMap = mutableMapOf<Long, Long>()
        payload.locationProfiles.forEach { prof ->
            val match = existingProfiles.firstOrNull {
                it.name == prof.name && it.latitude == prof.latitude && it.longitude == prof.longitude
            }
            val newId = match?.id ?: locationProfileRepository.save(prof.copy(id = 0))
            if (prof.id != 0L) profileIdMap[prof.id] = newId
        }

        val remappedSettings = payload.settings.copy(
            searchEngineId = engineIdMap[payload.settings.searchEngineId] ?: payload.settings.searchEngineId,
            proxy = payload.settings.proxy.copy(
                selectedNodeId = payload.settings.proxy.selectedNodeId?.let { nodeIdMap[it] },
            ),
            location = payload.settings.location.copy(
                activeProfileId = payload.settings.location.activeProfileId?.let { profileIdMap[it] },
            ),
        )
        userSettingsRepository.update { remappedSettings }

        adBlockEngine.setEnabled(remappedSettings.adBlockEnabled)
        adBlockEngine.setTrackingProtectionEnabled(remappedSettings.trackingProtection)
        payload.siteSettings.forEach { site ->
            adBlockEngine.setSiteWhitelisted(site.host, !site.adBlockEnabled)
        }
        addedFilters.forEach { filterListFileStore.downloadAndSave(it) }
        adBlockEngine.reloadRules(filterListFileStore.loadAllEnabledLines())
    }

    suspend fun hasProxyCredentials(): Boolean =
        proxyRepository.getNodes().isNotEmpty() || proxyRepository.getSubscriptions().isNotEmpty()

    fun parseBackupSummary(raw: String): BackupPayload? = runCatching {
        JsonBackupCodec.decode(raw)
    }.getOrNull()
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
    var showAboutDialog by remember { mutableStateOf(false) }
    var showProxyExportWarning by remember { mutableStateOf(false) }
    var pendingImportJson by remember { mutableStateOf<Pair<String, BackupPayload>?>(null) }

    val exportedMsg = stringResource(R.string.settings_backup_exported)
    val importedMsg = stringResource(R.string.settings_backup_imported)
    val importedBookmarksFmt = stringResource(R.string.settings_bookmarks_imported_count)
    val backupErrorFmt = stringResource(R.string.settings_backup_error)
    val backupInvalidMsg = stringResource(R.string.settings_backup_invalid)
    val clearedMsg = stringResource(R.string.settings_data_cleared)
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
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.encodeToByteArray()) }
                        ?: error("Cannot open output stream")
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
                    val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
                        ?: error("Cannot open input stream")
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
                    context.contentResolver.openOutputStream(uri)?.use { it.write(html.encodeToByteArray()) }
                        ?: error("Cannot open output stream")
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
                    val html = context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
                        ?: error("Cannot open input stream")
                    val count = viewModel.importBookmarksHtml(html)
                    snackbarHostState.showSnackbar(importedBookmarksFmt.format(count))
                }.onFailure { err ->
                    snackbarHostState.showSnackbar(backupErrorFmt.format(err.message ?: "I/O error"))
                }
            }
        }
    }

    val pageBackground = MaterialTheme.colorScheme.surfaceContainer
    Scaffold(
        containerColor = pageBackground,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = pageBackground,
                    scrolledContainerColor = pageBackground,
                ),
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
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(bottom = 28.dp),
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
                    trailing = {
                        TextButton(onClick = { showAddEngineDialog = true }) {
                            Text(stringResource(R.string.settings_custom_engine_add))
                        }
                    },
                )
            }
            item {
                ChromeSettingSwitchRow(
                    position = ChromeCardPosition.Middle,
                    title = stringResource(R.string.settings_restore_tabs),
                    checked = settings.restoreTabsOnLaunch,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(restoreTabsOnLaunch = v) } },
                )
            }
            item {
                ChromeSettingCardRow(
                    position = ChromeCardPosition.Last,
                    title = stringResource(R.string.settings_language),
                    subtitle = currentLanguageLabel(),
                    onClick = { showLanguageDialog = true },
                )
            }

            item { SectionHeader(stringResource(R.string.settings_group_appearance)) }
            item {
                ChromeSettingCardRow(
                    position = ChromeCardPosition.First,
                    title = stringResource(R.string.settings_theme_mode),
                    subtitle = themeModeLabel(settings.themeMode),
                    onClick = { showThemeDialog = true },
                )
            }
            item {
                ChromeSettingSwitchRow(
                    position = ChromeCardPosition.Middle,
                    title = stringResource(R.string.settings_dynamic_color),
                    checked = settings.dynamicColor,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(dynamicColor = v) } },
                )
            }
            item {
                ChromeSettingCardRow(
                    position = ChromeCardPosition.Middle,
                    title = stringResource(R.string.settings_web_dark),
                    subtitle = webDarkModeLabel(settings.webDarkMode),
                    onClick = { showWebDarkDialog = true },
                )
            }
            item {
                ChromeSettingSwitchRow(
                    position = ChromeCardPosition.Last,
                    title = stringResource(R.string.settings_toolbar_autohide),
                    checked = settings.toolbarAutoHide,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(toolbarAutoHide = v) } },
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
                )
            }
            item {
                ChromeSettingSwitchRow(
                    position = ChromeCardPosition.Middle,
                    title = stringResource(R.string.settings_tracking_protection),
                    checked = settings.trackingProtection,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(trackingProtection = v) } },
                )
            }
            item {
                ChromeSettingSwitchRow(
                    position = ChromeCardPosition.Middle,
                    title = stringResource(R.string.settings_block_third_party_cookies),
                    checked = settings.blockThirdPartyCookies,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(blockThirdPartyCookies = v) } },
                )
            }
            item {
                ChromeSettingSwitchRow(
                    position = ChromeCardPosition.Middle,
                    title = stringResource(R.string.settings_safe_browsing),
                    checked = settings.safeBrowsing,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(safeBrowsing = v) } },
                )
            }
            item {
                ChromeSettingSwitchRow(
                    position = ChromeCardPosition.Middle,
                    title = stringResource(R.string.settings_webrtc_protection),
                    checked = settings.webRtcLeakProtection,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(webRtcLeakProtection = v) } },
                )
            }
            item {
                ChromeSettingSwitchRow(
                    position = ChromeCardPosition.Middle,
                    title = stringResource(R.string.settings_incognito_secure),
                    checked = settings.incognitoSecureFlag,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(incognitoSecureFlag = v) } },
                )
            }
            item {
                ChromeSettingCardRow(
                    position = ChromeCardPosition.Middle,
                    title = stringResource(R.string.settings_filter_lists),
                    onClick = onOpenFilterLists,
                    trailing = { ChevronIcon() },
                )
            }
            item {
                ChromeSettingCardRow(
                    position = ChromeCardPosition.Middle,
                    title = stringResource(R.string.settings_site_settings),
                    onClick = onOpenSiteSettings,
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
                )
            }
            item {
                ChromeSettingCardRow(
                    position = ChromeCardPosition.Last,
                    title = stringResource(R.string.settings_clear_data),
                    onClick = { showClearDialog = true },
                )
            }

            item { SectionHeader(stringResource(R.string.settings_group_downloads)) }
            item {
                ChromeSettingSliderRow(
                    position = ChromeCardPosition.First,
                    titleProvider = { v -> stringResource(R.string.settings_download_threads, v) },
                    value = settings.downloadThreads,
                    valueRange = 1..16,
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
                    onClick = {},
                )
            }

            item { SectionHeader(stringResource(R.string.settings_group_features)) }
            item {
                ChromeSettingCardRow(
                    position = ChromeCardPosition.First,
                    title = stringResource(R.string.settings_proxy),
                    onClick = onOpenProxy,
                    trailing = { ChevronIcon() },
                )
            }
            item {
                ChromeSettingCardRow(
                    position = ChromeCardPosition.Last,
                    title = stringResource(R.string.settings_location),
                    onClick = onOpenLocation,
                    trailing = { ChevronIcon() },
                )
            }

            item { SectionHeader(stringResource(R.string.settings_group_backup)) }
            item {
                ChromeSettingCardRow(
                    position = ChromeCardPosition.First,
                    title = stringResource(R.string.settings_export_bookmarks),
                    onClick = { exportBookmarksLauncher.launch("qi_bookmarks.html") },
                )
            }
            item {
                ChromeSettingCardRow(
                    position = ChromeCardPosition.Middle,
                    title = stringResource(R.string.settings_import_bookmarks),
                    onClick = { importBookmarksLauncher.launch(arrayOf("text/html", "*/*")) },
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
                )
            }
            item {
                ChromeSettingCardRow(
                    position = ChromeCardPosition.Last,
                    title = stringResource(R.string.settings_import_backup),
                    onClick = { importJsonLauncher.launch(arrayOf("application/json", "*/*")) },
                )
            }

            item { SectionHeader(stringResource(R.string.settings_group_about)) }
            item {
                ChromeSettingCardRow(
                    position = ChromeCardPosition.Single,
                    title = stringResource(R.string.settings_about_title),
                    subtitle = stringResource(R.string.settings_about_subtitle, appVersion),
                    onClick = { showAboutDialog = true },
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
                viewModel.clearBrowsingData(range, history, cookies, cache, downloads) {
                    scope.launch { snackbarHostState.showSnackbar(clearedMsg) }
                }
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
