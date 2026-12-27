package com.dumese.qi.feature.settings

import android.app.role.RoleManager
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.dumese.qi.core.model.BackupPayload
import com.dumese.qi.core.model.SearchEngine
import com.dumese.qi.core.model.ThemeMode
import com.dumese.qi.core.model.WebDarkMode
import com.dumese.qi.core.ui.component.QiEmptyState
import com.dumese.qi.core.ui.component.QiSearchTopBar
import com.dumese.qi.core.ui.component.QiSnackbarHost
import com.dumese.qi.core.ui.component.QiTopAppBar
import com.dumese.qi.core.ui.component.chromeCardPosition
import com.dumese.qi.core.ui.component.qiMaxContentWidth
import com.dumese.qi.core.designsystem.theme.isQiDarkAppearance
import com.dumese.qi.core.designsystem.theme.qiCardContainer
import com.dumese.qi.core.designsystem.theme.qiListBackdrop
import com.dumese.qi.core.designsystem.theme.qiPillContainer
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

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
    var storageStats by remember { mutableStateOf<BrowsingStorageStats?>(null) }

    LaunchedEffect(showClearDialog) {
        if (showClearDialog) {
            storageStats = viewModel.loadStorageStats()
        }
    }

    val roleManager = remember(context) { context.getSystemService(RoleManager::class.java) }
    var isDefaultBrowser by remember(roleManager) {
        mutableStateOf(
            roleManager != null &&
                roleManager.isRoleAvailable(RoleManager.ROLE_BROWSER) &&
                roleManager.isRoleHeld(RoleManager.ROLE_BROWSER),
        )
    }
    val defaultBrowserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        isDefaultBrowser = roleManager != null &&
            roleManager.isRoleAvailable(RoleManager.ROLE_BROWSER) &&
            roleManager.isRoleHeld(RoleManager.ROLE_BROWSER)
    }
    val canLockIncognito = remember(context) {
        val biometricManager = context.getSystemService(BiometricManager::class.java)
        biometricManager != null && biometricManager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL,
        ) == BiometricManager.BIOMETRIC_SUCCESS
    }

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

    val keyboardController = LocalSoftwareKeyboardController.current
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val isSearchActive = searchQuery.isNotBlank()

    BackHandler(enabled = searchQuery.isNotEmpty()) {
        searchQuery = ""
        keyboardController?.hide()
    }

    val activeSearchEngine = searchEngines.firstOrNull { it.id == settings.searchEngineId }
        ?: SearchEngine.defaultForLocale()
    val clearOnExitSummary = if (settings.clearDataOnExit.isEmpty()) {
        stringResource(R.string.settings_off)
    } else {
        settings.clearDataOnExit.map { clearDataTypeLabel(it) }.joinToString(", ")
    }
    val adBlockSummary = if (settings.adBlockEnabled) {
        pluralStringResource(R.plurals.settings_adblock_summary_on, ruleCount, ruleCount)
    } else {
        stringResource(R.string.settings_adblock_summary_off)
    }

    val allEntries = collectSearchableSettings(
        settings = settings,
        isDefaultBrowser = isDefaultBrowser,
        canLockIncognito = canLockIncognito,
        activeEngineName = activeSearchEngine.name,
        adBlockSummary = adBlockSummary,
        clearOnExitSummary = clearOnExitSummary,
        appVersion = appVersion,
    )
    val groupedEntries = remember(allEntries) { allEntries.groupBy { it.groupTitle } }
    val searchMatches = remember(allEntries, searchQuery) {
        if (searchQuery.isBlank()) emptyList()
        else SettingsFuzzyMatcher.search(allEntries, searchQuery)
    }

    val actions = SettingsActions(
        onUpdateSettings = viewModel::updateSettings,
        onRequestDefaultBrowser = {
            if (roleManager != null &&
                roleManager.isRoleAvailable(RoleManager.ROLE_BROWSER) &&
                !isDefaultBrowser
            ) {
                runCatching {
                    defaultBrowserLauncher.launch(roleManager.createRequestRoleIntent(RoleManager.ROLE_BROWSER))
                }.onFailure {
                    runCatching {
                        context.startActivity(Intent(AndroidSettings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
                    }
                }
            } else {
                runCatching {
                    context.startActivity(Intent(AndroidSettings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
                }
            }
        },
        canLockIncognito = canLockIncognito,
        onOpenEngineDialog = { showEngineDialog = true },
        onOpenLanguageDialog = { showLanguageDialog = true },
        onOpenThemeDialog = { showThemeDialog = true },
        onOpenWebDarkDialog = { showWebDarkDialog = true },
        onOpenTextZoomDialog = { showTextZoomDialog = true },
        onOpenAdBlock = {
            keyboardController?.hide()
            onOpenFilterLists()
        },
        onOpenSiteSettings = {
            keyboardController?.hide()
            onOpenSiteSettings()
        },
        onOpenClearOnExitDialog = { showClearOnExitDialog = true },
        onOpenClearDialog = { showClearDialog = true },
        onOpenProxy = {
            keyboardController?.hide()
            onOpenProxy()
        },
        onOpenLocation = {
            keyboardController?.hide()
            onOpenLocation()
        },
        onExportBookmarks = { exportBookmarksLauncher.launch("qi_bookmarks.html") },
        onImportBookmarks = { importBookmarksLauncher.launch(arrayOf("text/html", "*/*")) },
        onExportBackup = {
            scope.launch {
                if (viewModel.hasProxyCredentials()) {
                    showProxyExportWarning = true
                } else {
                    exportJsonLauncher.launch("qi_backup.json")
                }
            }
        },
        onImportBackup = { importJsonLauncher.launch(arrayOf("application/json", "*/*")) },
        onOpenAboutDialog = { showAboutDialog = true },
    )

    val normalListState = rememberLazyListState()
    val searchListState = rememberLazyListState()
    LaunchedEffect(searchQuery) {
        if (searchQuery.isNotBlank()) {
            searchListState.scrollToItem(0)
        }
    }

    val pageBackground = MaterialTheme.qiListBackdrop
    val darkAppearance = isQiDarkAppearance()
    val scrolledHeaderColor = if (darkAppearance) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val isHeaderScrolled by remember(scrollBehavior) {
        derivedStateOf { scrollBehavior.state.overlappedFraction > 0.01f }
    }
    LaunchedEffect(isSearchActive) {
        val activeState = if (isSearchActive) searchListState else normalListState
        if (activeState.firstVisibleItemIndex == 0 && activeState.firstVisibleItemScrollOffset == 0) {
            scrollBehavior.state.contentOffset = 0f
        }
    }
    val searchBarRowBg by animateColorAsState(
        targetValue = if (isHeaderScrolled) scrolledHeaderColor else pageBackground,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "settings_search_header_bg",
    )

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = pageBackground,
        snackbarHost = { QiSnackbarHost(snackbarHostState) },
        topBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                QiTopAppBar(
                    scrollBehavior = scrollBehavior,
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
                Surface(
                    color = searchBarRowBg,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        QiSearchTopBar(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = stringResource(R.string.settings_search_hint),
                            clearContentDescription = stringResource(R.string.settings_search_clear),
                            onSearch = { keyboardController?.hide() },
                            containerColor = if (darkAppearance) {
                                MaterialTheme.qiPillContainer
                            } else {
                                MaterialTheme.qiCardContainer
                            },
                            modifier = Modifier
                                .qiMaxContentWidth()
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .padding(top = 2.dp, bottom = 10.dp),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        if (isSearchActive && searchMatches.isEmpty()) {
            QiEmptyState(
                title = stringResource(R.string.settings_search_no_results),
                icon = Icons.Rounded.Search,
                modifier = Modifier
                    .padding(innerPadding)
                    .imePadding(),
            )
        } else {
            // 常规态与搜索态拆分独立 LazyListState，防止清除搜索词后被锚定到命中项中途位置
            key(isSearchActive) {
                LazyColumn(
                    state = if (isSearchActive) searchListState else normalListState,
                    modifier = Modifier
                        .qiMaxContentWidth()
                        .fillMaxSize()
                        .padding(top = innerPadding.calculateTopPadding())
                        .imePadding(),
                    contentPadding = PaddingValues(
                        top = if (isSearchActive) 8.dp else 0.dp,
                        bottom = innerPadding.calculateBottomPadding() + 28.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                if (isSearchActive) {
                    itemsIndexed(
                        items = searchMatches,
                        key = { _, match -> match.entry.id.name },
                    ) { idx, match ->
                        SettingEntryRow(
                            entry = match.entry,
                            position = chromeCardPosition(idx, searchMatches.size),
                            settings = settings,
                            actions = actions,
                            groupContext = match.entry.groupTitle,
                            highlightIndices = match.titleMatchIndices,
                        )
                    }
                } else {
                    groupedEntries.entries.forEachIndexed { groupIdx, (groupTitle, items) ->
                        item(key = "__header_${groupIdx}__") {
                            SectionHeader(groupTitle, isFirst = groupIdx == 0)
                        }
                        itemsIndexed(
                            items = items,
                            key = { _, entry -> entry.id.name },
                        ) { itemIdx, entry ->
                            SettingEntryRow(
                                entry = entry,
                                position = chromeCardPosition(itemIdx, items.size),
                                settings = settings,
                                actions = actions,
                            )
                        }
                    }
                }
                }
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
            storageStats = storageStats,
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
