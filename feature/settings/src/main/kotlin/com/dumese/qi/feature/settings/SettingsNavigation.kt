package com.dumese.qi.feature.settings

import android.content.Intent
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import com.dumese.qi.core.ui.component.chromeCardPosition
import com.dumese.qi.core.ui.component.chromeCardShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.RestorePage
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import com.dumese.qi.core.common.crash.CrashLogger
import com.dumese.qi.core.data.adblock.FilterListFileStore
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
import com.dumese.qi.core.model.ClearDataType
import com.dumese.qi.core.model.ClearTimeRange
import com.dumese.qi.core.model.FilterList
import com.dumese.qi.core.model.LocationSitePolicy
import com.dumese.qi.core.model.SearchEngine
import com.dumese.qi.core.model.SiteSetting
import com.dumese.qi.core.model.ThemeMode
import com.dumese.qi.core.model.UserSettings
import com.dumese.qi.core.model.WebDarkMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import javax.inject.Inject
import kotlin.math.roundToInt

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
    ) {
        viewModelScope.launch {
            if (clearHistory) historyRepository.clear(range)
            if (clearCookies || clearCache) {
                tabManager.clearAllWebData(clearCookies = clearCookies, clearCache = clearCache)
            }
            if (clearDownloads) {
                downloadManager.tasks.value.filter { !it.isActive }.forEach {
                    downloadManager.delete(it.id, deleteFile = false)
                }
            }
        }
    }

    suspend fun exportBookmarksHtml(): String {
        val all = bookmarkRepository.observeAll().first()
        return NetscapeBookmarkCodec.export(all)
    }

    suspend fun importBookmarksHtml(html: String): Int {
        val list = NetscapeBookmarkCodec.import(html)
        list.forEach { bookmarkRepository.addBookmark(it.title, it.url, null) }
        return list.size
    }

    suspend fun exportBackupJson(): String {
        val payload = BackupPayload(
            schemaVersion = 1,
            settings = userSettingsRepository.userSettings.first(),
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
        userSettingsRepository.update { payload.settings }
        if (replaceExisting) {
            siteSettingRepository.getAll().forEach { siteSettingRepository.delete(it.host) }
            filterListRepository.getAll().forEach { filterListRepository.delete(it.id) }
            proxyRepository.getSubscriptions().forEach { proxyRepository.deleteSubscription(it.id) }
            proxyRepository.getNodes().forEach { proxyRepository.deleteNode(it.id) }
            locationProfileRepository.getAll().forEach { locationProfileRepository.delete(it.id) }
        }
        payload.siteSettings.forEach { siteSettingRepository.upsert(it) }
        payload.filterLists.forEach { filterListRepository.add(it.copy(id = 0)) }
        val subIdMap = mutableMapOf<Long, Long>()
        payload.proxySubscriptions.forEach { sub ->
            val newId = proxyRepository.addSubscription(sub.copy(id = 0))
            if (sub.id != 0L) subIdMap[sub.id] = newId
        }
        val remappedNodes = payload.proxyNodes.map { node ->
            node.copy(
                id = 0,
                subscriptionId = node.subscriptionId?.let { subIdMap[it] },
            )
        }
        if (remappedNodes.isNotEmpty()) {
            proxyRepository.addNodes(remappedNodes)
        }
        payload.locationProfiles.forEach { locationProfileRepository.save(it.copy(id = 0)) }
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

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val json = viewModel.exportBackupJson()
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.encodeToByteArray()) }
                    snackbarHostState.showSnackbar(exportedMsg)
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
                        ?: return@launch
                    val parsed = viewModel.parseBackupSummary(raw) ?: return@launch
                    pendingImportJson = raw to parsed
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
                    snackbarHostState.showSnackbar(exportedMsg)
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
                        ?: return@launch
                    viewModel.importBookmarksHtml(html)
                    snackbarHostState.showSnackbar(importedMsg)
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
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.settings_back))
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
                    position = SettingCardPosition.First,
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
                    position = SettingCardPosition.Middle,
                    title = stringResource(R.string.settings_restore_tabs),
                    checked = settings.restoreTabsOnLaunch,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(restoreTabsOnLaunch = v) } },
                )
            }
            item {
                ChromeSettingCardRow(
                    position = SettingCardPosition.Last,
                    title = stringResource(R.string.settings_language),
                    subtitle = currentLanguageLabel(),
                    onClick = { showLanguageDialog = true },
                )
            }

            item { SectionHeader(stringResource(R.string.settings_group_appearance)) }
            item {
                ChromeSettingCardRow(
                    position = SettingCardPosition.First,
                    title = stringResource(R.string.settings_theme_mode),
                    subtitle = themeModeLabel(settings.themeMode),
                    onClick = { showThemeDialog = true },
                )
            }
            item {
                ChromeSettingSwitchRow(
                    position = SettingCardPosition.Middle,
                    title = stringResource(R.string.settings_dynamic_color),
                    checked = settings.dynamicColor,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(dynamicColor = v) } },
                )
            }
            item {
                ChromeSettingCardRow(
                    position = SettingCardPosition.Middle,
                    title = stringResource(R.string.settings_web_dark),
                    subtitle = webDarkModeLabel(settings.webDarkMode),
                    onClick = { showWebDarkDialog = true },
                )
            }
            item {
                ChromeSettingSwitchRow(
                    position = SettingCardPosition.Last,
                    title = stringResource(R.string.settings_toolbar_autohide),
                    checked = settings.toolbarAutoHide,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(toolbarAutoHide = v) } },
                )
            }

            item { SectionHeader(stringResource(R.string.settings_group_privacy)) }
            item {
                ChromeSettingSwitchRow(
                    position = SettingCardPosition.First,
                    title = stringResource(R.string.settings_adblock),
                    subtitle = stringResource(R.string.settings_adblock_rules, ruleCount),
                    checked = settings.adBlockEnabled,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(adBlockEnabled = v) } },
                )
            }
            item {
                ChromeSettingSwitchRow(
                    position = SettingCardPosition.Middle,
                    title = stringResource(R.string.settings_tracking_protection),
                    checked = settings.trackingProtection,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(trackingProtection = v) } },
                )
            }
            item {
                ChromeSettingSwitchRow(
                    position = SettingCardPosition.Middle,
                    title = stringResource(R.string.settings_block_third_party_cookies),
                    checked = settings.blockThirdPartyCookies,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(blockThirdPartyCookies = v) } },
                )
            }
            item {
                ChromeSettingSwitchRow(
                    position = SettingCardPosition.Middle,
                    title = stringResource(R.string.settings_safe_browsing),
                    checked = settings.safeBrowsing,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(safeBrowsing = v) } },
                )
            }
            item {
                ChromeSettingSwitchRow(
                    position = SettingCardPosition.Middle,
                    title = stringResource(R.string.settings_webrtc_protection),
                    checked = settings.webRtcLeakProtection,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(webRtcLeakProtection = v) } },
                )
            }
            item {
                ChromeSettingSwitchRow(
                    position = SettingCardPosition.Middle,
                    title = stringResource(R.string.settings_incognito_secure),
                    checked = settings.incognitoSecureFlag,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(incognitoSecureFlag = v) } },
                )
            }
            item {
                ChromeSettingCardRow(
                    position = SettingCardPosition.Middle,
                    title = stringResource(R.string.settings_filter_lists),
                    onClick = onOpenFilterLists,
                )
            }
            item {
                ChromeSettingCardRow(
                    position = SettingCardPosition.Middle,
                    title = stringResource(R.string.settings_site_settings),
                    onClick = onOpenSiteSettings,
                )
            }
            item {
                ChromeSettingCardRow(
                    position = SettingCardPosition.Middle,
                    title = stringResource(R.string.settings_clear_on_exit),
                    subtitle = if (settings.clearDataOnExit.isEmpty()) stringResource(R.string.settings_off)
                    else settings.clearDataOnExit.joinToString(", ") { it.name },
                    onClick = { showClearOnExitDialog = true },
                )
            }
            item {
                ChromeSettingCardRow(
                    position = SettingCardPosition.Last,
                    title = stringResource(R.string.settings_clear_data),
                    onClick = { showClearDialog = true },
                )
            }

            item { SectionHeader(stringResource(R.string.settings_group_features)) }
            item {
                ChromeSettingSliderRow(
                    position = SettingCardPosition.First,
                    title = stringResource(R.string.settings_download_threads, settings.downloadThreads),
                    value = settings.downloadThreads.toFloat(),
                    valueRange = 1f..16f,
                    steps = 14,
                    onValueChange = { v ->
                        viewModel.updateSettings { it.copy(downloadThreads = v.roundToInt().coerceIn(1, 16)) }
                    },
                )
            }
            item {
                ChromeSettingSliderRow(
                    position = SettingCardPosition.Middle,
                    title = stringResource(R.string.settings_max_concurrent_downloads, settings.maxConcurrentDownloads),
                    value = settings.maxConcurrentDownloads.toFloat(),
                    valueRange = 1f..8f,
                    steps = 6,
                    onValueChange = { v ->
                        viewModel.updateSettings { it.copy(maxConcurrentDownloads = v.roundToInt().coerceIn(1, 8)) }
                    },
                )
            }
            item {
                ChromeSettingCardRow(
                    position = SettingCardPosition.Middle,
                    title = stringResource(R.string.settings_proxy),
                    onClick = onOpenProxy,
                )
            }
            item {
                ChromeSettingCardRow(
                    position = SettingCardPosition.Last,
                    title = stringResource(R.string.settings_location),
                    onClick = onOpenLocation,
                )
            }

            item { SectionHeader(stringResource(R.string.settings_group_backup)) }
            item {
                ChromeSettingCardRow(
                    position = SettingCardPosition.First,
                    title = stringResource(R.string.settings_export_bookmarks),
                    onClick = { exportBookmarksLauncher.launch("qi_bookmarks.html") },
                )
            }
            item {
                ChromeSettingCardRow(
                    position = SettingCardPosition.Middle,
                    title = stringResource(R.string.settings_import_bookmarks),
                    onClick = { importBookmarksLauncher.launch(arrayOf("text/html", "*/*")) },
                )
            }
            item {
                ChromeSettingCardRow(
                    position = SettingCardPosition.Middle,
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
                    position = SettingCardPosition.Last,
                    title = stringResource(R.string.settings_import_backup),
                    onClick = { importJsonLauncher.launch(arrayOf("application/json", "*/*")) },
                )
            }

            item { SectionHeader(stringResource(R.string.settings_group_about)) }
            item {
                ChromeSettingCardRow(
                    position = SettingCardPosition.Single,
                    title = stringResource(R.string.settings_about_title),
                    subtitle = "Qi v0.1.0 · MIT License",
                    onClick = { showAboutDialog = true },
                )
            }
        }
    }

    if (showEngineDialog) {
        val currentId = searchEngines.firstOrNull { it.id == settings.searchEngineId }?.id
            ?: SearchEngine.defaultForLocale().id
        AlertDialog(
            onDismissRequest = { showEngineDialog = false },
            title = { Text(stringResource(R.string.settings_search_engine)) },
            text = {
                Column {
                    searchEngines.forEach { engine ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.updateSettings { it.copy(searchEngineId = engine.id) }
                                    showEngineDialog = false
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = engine.id == currentId,
                                onClick = {
                                    viewModel.updateSettings { it.copy(searchEngineId = engine.id) }
                                    showEngineDialog = false
                                },
                            )
                            Text(engine.name, modifier = Modifier.weight(1f).padding(start = 6.dp))
                            if (!engine.builtIn) {
                                IconButton(onClick = { viewModel.deleteCustomSearchEngine(engine.id) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = null)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showEngineDialog = false }) { Text(stringResource(R.string.settings_cancel)) }
            },
        )
    }

    if (showAddEngineDialog) {
        var name by remember { mutableStateOf("") }
        var template by remember { mutableStateOf("https://") }
        AlertDialog(
            onDismissRequest = { showAddEngineDialog = false },
            title = { Text(stringResource(R.string.settings_custom_engine_add)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.settings_custom_engine_name)) },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = template,
                        onValueChange = { template = it },
                        label = { Text(stringResource(R.string.settings_custom_engine_template)) },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.addCustomSearchEngine(name, template)
                        showAddEngineDialog = false
                    },
                    enabled = name.isNotBlank() && template.contains("%s") && template.startsWith("http"),
                ) { Text(stringResource(R.string.settings_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showAddEngineDialog = false }) { Text(stringResource(R.string.settings_cancel)) }
            },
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
        val locales = listOf(
            "" to "System",
            "en" to "English",
            "zh-CN" to "简体中文",
            "zh-TW" to "繁體中文",
            "ja" to "日本語",
        )
        val currentTag = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        OptionDialog(
            title = stringResource(R.string.settings_language),
            options = locales.map { it.second },
            selectedIndex = locales.indexOfFirst { it.first == currentTag }.coerceAtLeast(0),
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
        var selectedRange by remember { mutableStateOf(ClearTimeRange.All) }
        var clearHistory by remember { mutableStateOf(true) }
        var clearCookies by remember { mutableStateOf(false) }
        var clearCache by remember { mutableStateOf(false) }
        var clearDownloads by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(stringResource(R.string.settings_clear_data)) },
            text = {
                Column {
                    ClearTimeRange.entries.forEach { range ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable { selectedRange = range },
                        ) {
                            RadioButton(selected = selectedRange == range, onClick = { selectedRange = range })
                            Text(range.name)
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { clearHistory = !clearHistory }) {
                        Checkbox(checked = clearHistory, onCheckedChange = { clearHistory = it })
                        Text(stringResource(R.string.settings_clear_history))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { clearCookies = !clearCookies }) {
                        Checkbox(checked = clearCookies, onCheckedChange = { clearCookies = it })
                        Text(stringResource(R.string.settings_clear_cookies))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { clearCache = !clearCache }) {
                        Checkbox(checked = clearCache, onCheckedChange = { clearCache = it })
                        Text(stringResource(R.string.settings_clear_cache))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { clearDownloads = !clearDownloads }) {
                        Checkbox(checked = clearDownloads, onCheckedChange = { clearDownloads = it })
                        Text(stringResource(R.string.settings_clear_downloads))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearBrowsingData(selectedRange, clearHistory, clearCookies, clearCache, clearDownloads)
                        showClearDialog = false
                    },
                ) {
                    Text(stringResource(R.string.settings_clear_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text(stringResource(R.string.settings_cancel))
                }
            },
        )
    }

    if (showClearOnExitDialog) {
        var selected by remember(settings.clearDataOnExit) { mutableStateOf(settings.clearDataOnExit) }
        AlertDialog(
            onDismissRequest = { showClearOnExitDialog = false },
            title = { Text(stringResource(R.string.settings_clear_on_exit)) },
            text = {
                Column {
                    ClearDataType.entries.forEach { type ->
                        val checked = type in selected
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable {
                                selected = if (checked) selected - type else selected + type
                            },
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { on -> selected = if (on) selected + type else selected - type },
                            )
                            Text(type.name)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.updateSettings { it.copy(clearDataOnExit = selected) }
                        showClearOnExitDialog = false
                    },
                ) { Text(stringResource(R.string.settings_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showClearOnExitDialog = false }) { Text(stringResource(R.string.settings_cancel)) }
            },
        )
    }

    if (showAboutDialog) {
        val crashLogs = remember { CrashLogger.listLogs(context) }
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = { Text(stringResource(R.string.settings_about_title)) },
            text = {
                Text(
                    "Qi Browser v0.1.0\n\n" +
                        "Source code: MIT License\n" +
                        "Bundled proxy core: sing-box (GPL-3.0-or-later).\n" +
                        "Map picker: MapLibre (BSD-2) + Tianditu.\n\n" +
                        "Local crash logs: ${crashLogs.size}",
                )
            },
            dismissButton = if (crashLogs.isNotEmpty()) {
                {
                    Row {
                        TextButton(
                            onClick = {
                                val text = runCatching { crashLogs.first().readText() }.getOrDefault("")
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, text)
                                }
                                context.startActivity(Intent.createChooser(share, null))
                            },
                        ) { Text(stringResource(R.string.settings_export_crash_log)) }
                        TextButton(
                            onClick = {
                                CrashLogger.clearLogs(context)
                                showAboutDialog = false
                            },
                        ) { Text(stringResource(R.string.settings_clear_confirm)) }
                    }
                }
            } else null,
            confirmButton = {
                TextButton(onClick = { showAboutDialog = false }) {
                    Text(stringResource(R.string.settings_ok))
                }
            },
        )
    }

    if (showProxyExportWarning) {
        AlertDialog(
            onDismissRequest = { showProxyExportWarning = false },
            title = { Text(stringResource(R.string.settings_export_backup)) },
            text = { Text(stringResource(R.string.settings_backup_proxy_warning)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showProxyExportWarning = false
                        exportJsonLauncher.launch("qi_backup.json")
                    },
                ) { Text(stringResource(R.string.settings_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showProxyExportWarning = false }) {
                    Text(stringResource(R.string.settings_cancel))
                }
            },
        )
    }

    pendingImportJson?.let { (raw, payload) ->
        var replaceExisting by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { pendingImportJson = null },
            title = { Text(stringResource(R.string.settings_import_backup)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Schema v${payload.schemaVersion}\n" +
                            "Site settings: ${payload.siteSettings.size}\n" +
                            "Filter lists: ${payload.filterLists.size}\n" +
                            "Proxy subscriptions: ${payload.proxySubscriptions.size}\n" +
                            "Proxy nodes: ${payload.proxyNodes.size}\n" +
                            "Location profiles: ${payload.locationProfiles.size}",
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { replaceExisting = !replaceExisting },
                    ) {
                        Checkbox(checked = replaceExisting, onCheckedChange = { replaceExisting = it })
                        Text(stringResource(R.string.settings_backup_replace))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingImportJson = null
                        scope.launch {
                            runCatching {
                                viewModel.importBackupJson(raw, replaceExisting = replaceExisting)
                                snackbarHostState.showSnackbar(importedMsg)
                            }
                        }
                    },
                ) { Text(stringResource(R.string.settings_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingImportJson = null }) {
                    Text(stringResource(R.string.settings_cancel))
                }
            },
        )
    }
}

@HiltViewModel
class SiteSettingsViewModel @Inject constructor(
    private val repo: SiteSettingRepository,
    private val adBlockEngine: AdBlockEngine,
) : ViewModel() {
    val sites: StateFlow<List<SiteSetting>> = repo.observeAll().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    fun update(setting: SiteSetting) {
        viewModelScope.launch {
            repo.upsert(setting)
            adBlockEngine.setSiteWhitelisted(setting.host, !setting.adBlockEnabled)
        }
    }

    fun delete(host: String) {
        viewModelScope.launch {
            repo.delete(host)
            adBlockEngine.setSiteWhitelisted(host, false)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SiteSettingsRoute(
    onBack: () -> Unit,
    viewModel: SiteSettingsViewModel = hiltViewModel(),
) {
    val sites by viewModel.sites.collectAsStateWithLifecycle()
    var editingSite by remember { mutableStateOf<SiteSetting?>(null) }

    val pageBackground = MaterialTheme.colorScheme.surfaceContainer
    Scaffold(
        containerColor = pageBackground,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = pageBackground,
                    scrolledContainerColor = pageBackground,
                ),
                title = { Text(stringResource(R.string.settings_site_settings)) },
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
        if (sites.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding).padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.settings_site_settings_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(items = sites, key = { _, s -> s.host }) { idx, site ->
                val shape = chromeCardShape(chromeCardPosition(idx, sites.size))
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(shape)
                        .clickable { editingSite = site },
                    shape = shape,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 58.dp)
                            .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = site.host,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = buildString {
                                    append(if (site.adBlockEnabled) "AdBlock ON" else "AdBlock OFF")
                                    site.desktopMode?.let { append(" · Desktop ${if (it) "ON" else "OFF"}") }
                                    site.forceDark?.let { append(" · Dark ${if (it) "ON" else "OFF"}") }
                                    if (site.externalAppAllowed) append(" · External ON")
                                    if (site.locationPolicy != LocationSitePolicy.UseGlobal) {
                                        append(" · Loc ${site.locationPolicy.name}")
                                    }
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = site.adBlockEnabled,
                            onCheckedChange = { viewModel.update(site.copy(adBlockEnabled = it)) },
                        )
                        IconButton(onClick = { viewModel.delete(site.host) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = null)
                        }
                    }
                }
            }
        }
    }

    editingSite?.let { site ->
        var adBlock by remember(site) { mutableStateOf(site.adBlockEnabled) }
        var externalAllowed by remember(site) { mutableStateOf(site.externalAppAllowed) }
        var desktopOverride by remember(site) { mutableStateOf(site.desktopMode) }
        var darkOverride by remember(site) { mutableStateOf(site.forceDark) }
        var locPolicy by remember(site) { mutableStateOf(site.locationPolicy) }

        AlertDialog(
            onDismissRequest = { editingSite = null },
            title = { Text(site.host) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.settings_site_adblock), modifier = Modifier.weight(1f))
                        Switch(checked = adBlock, onCheckedChange = { adBlock = it })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.settings_site_desktop_mode), modifier = Modifier.weight(1f))
                        Switch(checked = desktopOverride == true, onCheckedChange = { desktopOverride = if (it) true else null })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.settings_site_force_dark), modifier = Modifier.weight(1f))
                        Switch(checked = darkOverride == true, onCheckedChange = { darkOverride = if (it) true else null })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.settings_site_allow_external_apps), modifier = Modifier.weight(1f))
                        Switch(checked = externalAllowed, onCheckedChange = { externalAllowed = it })
                    }
                    Text(stringResource(R.string.settings_site_location_policy), style = MaterialTheme.typography.labelLarge)
                    listOf(
                        LocationSitePolicy.UseGlobal,
                        LocationSitePolicy.UseReal,
                        LocationSitePolicy.Block,
                    ).forEach { p ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { locPolicy = p },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = locPolicy == p, onClick = { locPolicy = p })
                            Text(p.name)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.update(
                            site.copy(
                                adBlockEnabled = adBlock,
                                desktopMode = desktopOverride,
                                forceDark = darkOverride,
                                externalAppAllowed = externalAllowed,
                                locationPolicy = locPolicy,
                            ),
                        )
                        editingSite = null
                    },
                ) { Text(stringResource(R.string.settings_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { editingSite = null }) {
                    Text(stringResource(R.string.settings_cancel))
                }
            },
        )
    }
}

@HiltViewModel
class FilterListsViewModel @Inject constructor(
    private val repo: FilterListRepository,
    private val fileStore: FilterListFileStore,
    private val adBlockEngine: AdBlockEngine,
) : ViewModel() {
    val lists: StateFlow<List<FilterList>> = repo.observeAll().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    fun add(name: String, url: String) {
        viewModelScope.launch {
            val cleanUrl = url.trim()
            val list = FilterList(name = name.ifBlank { cleanUrl }, url = cleanUrl)
            val id = repo.add(list)
            fileStore.downloadAndSave(list.copy(id = id))
            reloadEngine()
        }
    }

    fun refresh(item: FilterList) {
        viewModelScope.launch {
            fileStore.downloadAndSave(item)
            reloadEngine()
        }
    }

    fun toggle(item: FilterList) {
        viewModelScope.launch {
            repo.update(item.copy(enabled = !item.enabled))
            reloadEngine()
        }
    }

    fun delete(id: Long) {
        viewModelScope.launch {
            repo.delete(id)
            fileStore.deleteCache(id)
            reloadEngine()
        }
    }

    private suspend fun reloadEngine() {
        adBlockEngine.reloadRules(fileStore.loadAllEnabledLines())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FilterListsRoute(
    onBack: () -> Unit,
    viewModel: FilterListsViewModel = hiltViewModel(),
) {
    val lists by viewModel.lists.collectAsStateWithLifecycle()
    var showAdd by remember { mutableStateOf(false) }

    val pageBackground = MaterialTheme.colorScheme.surfaceContainer
    Scaffold(
        containerColor = pageBackground,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = pageBackground,
                    scrolledContainerColor = pageBackground,
                ),
                title = { Text(stringResource(R.string.settings_filter_lists)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showAdd = true }) {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.settings_custom_engine_add),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        if (lists.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding).padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.settings_filter_lists_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(items = lists, key = { _, item -> item.id }) { idx, item ->
                val shape = chromeCardShape(chromeCardPosition(idx, lists.size))
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = shape,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 58.dp)
                            .padding(start = 20.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (item.ruleCount > 0) "${item.url} · ${item.ruleCount}" else item.url,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        IconButton(onClick = { viewModel.refresh(item) }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null)
                        }
                        Switch(checked = item.enabled, onCheckedChange = { viewModel.toggle(item) })
                        IconButton(onClick = { viewModel.delete(item.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = null)
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text(stringResource(R.string.settings_filter_lists)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.settings_filter_name)) },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text(stringResource(R.string.settings_filter_url)) },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.add(name, url)
                        showAdd = false
                    },
                    enabled = url.startsWith("http"),
                ) { Text(stringResource(R.string.settings_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showAdd = false }) {
                    Text(stringResource(R.string.settings_cancel))
                }
            },
        )
    }
}

private enum class SettingCardPosition { Single, First, Middle, Last }

private fun settingCardShape(position: SettingCardPosition): RoundedCornerShape = when (position) {
    SettingCardPosition.Single -> RoundedCornerShape(20.dp)
    SettingCardPosition.First -> RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 4.dp, bottomEnd = 4.dp)
    SettingCardPosition.Middle -> RoundedCornerShape(4.dp)
    SettingCardPosition.Last -> RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
}

@Composable
private fun SectionHeader(title: String, isFirst: Boolean = false) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(
            start = 28.dp,
            end = 28.dp,
            top = if (isFirst) 12.dp else 20.dp,
            bottom = 8.dp,
        ),
    )
}

@Composable
private fun ChromeSettingCardRow(
    position: SettingCardPosition,
    title: String,
    subtitle: String? = null,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    val shape = settingCardShape(position)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 58.dp)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (trailing != null) {
                trailing()
            }
        }
    }
}

@Composable
private fun ChromeSettingSwitchRow(
    position: SettingCardPosition,
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    ChromeSettingCardRow(
        position = position,
        title = title,
        subtitle = subtitle,
        onClick = { onCheckedChange(!checked) },
        trailing = {
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
            )
        },
    )
}

@Composable
private fun ChromeSettingSliderRow(
    position: SettingCardPosition,
    title: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChange: (Float) -> Unit,
) {
    val shape = settingCardShape(position)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Slider(
                value = value,
                onValueChange = onValueChange,
                valueRange = valueRange,
                steps = steps,
            )
        }
    }
}

@Composable
private fun themeModeLabel(mode: ThemeMode): String = when (mode) {
    ThemeMode.System -> stringResource(R.string.settings_theme_system)
    ThemeMode.Light -> stringResource(R.string.settings_theme_light)
    ThemeMode.Dark -> stringResource(R.string.settings_theme_dark)
}

@Composable
private fun webDarkModeLabel(mode: WebDarkMode): String = when (mode) {
    WebDarkMode.FollowApp -> stringResource(R.string.settings_web_dark_follow)
    WebDarkMode.ForceDark -> stringResource(R.string.settings_on)
    WebDarkMode.Off -> stringResource(R.string.settings_off)
}

@Composable
private fun OptionDialog(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEachIndexed { idx, label ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(idx) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = idx == selectedIndex, onClick = { onSelect(idx) })
                        Text(label, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) }
        },
    )
}

private fun currentLanguageLabel(): String {
    return when (AppCompatDelegate.getApplicationLocales().toLanguageTags()) {
        "en" -> "English"
        "zh-CN" -> "简体中文"
        "zh-TW" -> "繁體中文"
        "ja" -> "日本語"
        else -> "System"
    }
}
