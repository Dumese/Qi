package com.dumese.qi.feature.browser

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dumese.qi.core.ui.motion.LocalTabSwitcherTransition
import com.dumese.qi.core.ui.motion.TabTransitionSpec
import com.dumese.qi.core.ui.motion.captureViewportSnapshotAsync
import com.dumese.qi.core.ui.motion.estimateTabCardRect
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dumese.qi.core.browser.BrowserRequest
import com.dumese.qi.core.common.url.UrlResolver
import com.dumese.qi.core.designsystem.theme.QiTheme
import com.dumese.qi.core.model.PermissionPolicy
import kotlinx.coroutines.launch


private data class RuntimePermissionRequest(
    val permissions: Array<String>,
    val onResult: (Boolean) -> Unit,
)

@Composable
internal fun BrowserRoute(
    isSystemBarsActive: Boolean = true,
    quickSearchToken: Int = 0,
    onOpenTabs: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSniffer: () -> Unit,
    onOpenProxy: () -> Unit,
    onOpenLocation: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSiteSettings: () -> Unit,
    viewModel: BrowserViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as? Activity
    val window = activity?.window
    val rootView = LocalView.current
    val density = LocalDensity.current
    val tabTransition = LocalTabSwitcherTransition.current
    val statusBarTopPx = WindowInsets.statusBars.getTop(density).toFloat()
    val navBarBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
    val localView = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showAddShortcutDialog by remember { mutableStateOf(false) }

    LaunchedEffect(quickSearchToken) {
        if (quickSearchToken > 0) {
            viewModel.openAddressBar()
        }
    }

    // Attach Activity context to retained WebView wrapper and forward pause/resume
    DisposableEffect(activity, lifecycleOwner) {
        if (activity != null) {
            viewModel.attachToActivity(activity)
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.onActivityResume()
                Lifecycle.Event.ON_PAUSE -> viewModel.onActivityPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (activity != null) {
                viewModel.detachFromActivity(activity)
            }
        }
    }

    // Handle fullscreen video system bars & orientation
    val isFullscreen = uiState.customView != null
    DisposableEffect(isFullscreen, window, activity) {
        if (window != null && isFullscreen) {
            val controller = WindowCompat.getInsetsController(window, localView)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            val prevOrientation = activity.requestedOrientation
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            onDispose {
                controller.show(WindowInsetsCompat.Type.systemBars())
                activity.requestedOrientation = prevOrientation
            }
        } else {
            onDispose {}
        }
    }

    // Pending UI requests from WebView
    val pendingExternalApps = remember { mutableStateListOf<BrowserRequest.ExternalApp>() }
    val pendingLongPresses = remember { mutableStateListOf<BrowserRequest.LongPress>() }
    val pendingWebPermissions = remember { mutableStateListOf<BrowserRequest.WebPermission>() }
    val pendingGeolocations = remember { mutableStateListOf<BrowserRequest.Geolocation>() }
    val pendingDownloads = remember { mutableStateListOf<BrowserRequest.Download>() }
    var activeFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val pendingRuntimePermissions = remember { mutableStateListOf<RuntimePermissionRequest>() }
    var currentRuntimePermissionRequest by remember { mutableStateOf<RuntimePermissionRequest?>(null) }
    var runtimePermissionInFlight by remember { mutableStateOf(false) }

    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val callback = activeFileCallback
        activeFileCallback = null
        val uris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
        callback?.onReceiveValue(uris)
    }

    val runtimePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val request = currentRuntimePermissionRequest
        currentRuntimePermissionRequest = null
        runtimePermissionInFlight = false
        val allGranted = grants.values.isNotEmpty() && grants.values.all { it }
        request?.onResult?.invoke(allGranted)
    }

    LaunchedEffect(pendingRuntimePermissions.size, runtimePermissionInFlight) {
        if (!runtimePermissionInFlight && pendingRuntimePermissions.isNotEmpty()) {
            val request = pendingRuntimePermissions.removeAt(0)
            currentRuntimePermissionRequest = request
            runtimePermissionInFlight = true
            try {
                runtimePermissionLauncher.launch(request.permissions)
            } catch (_: Exception) {
                currentRuntimePermissionRequest = null
                runtimePermissionInFlight = false
                request.onResult(false)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            val runtimeRequest = currentRuntimePermissionRequest
            currentRuntimePermissionRequest = null
            runtimePermissionInFlight = false
            pendingRuntimePermissions.forEach { queued ->
                runCatching { queued.onResult(false) }
            }
            pendingRuntimePermissions.clear()
            runtimeRequest?.onResult?.let { runCatching { it(false) } }
            pendingExternalApps.clear()
            pendingLongPresses.clear()
            pendingWebPermissions.forEach { runCatching { it.request.deny() } }
            pendingWebPermissions.clear()
            pendingGeolocations.forEach {
                runCatching { it.callback.invoke(it.origin, false, false) }
            }
            pendingGeolocations.clear()
            pendingDownloads.clear()
            activeFileCallback?.onReceiveValue(null)
            activeFileCallback = null
        }
    }

    val downloadStartedMessage = stringResource(R.string.browser_download_started)
    val downloadViewAction = stringResource(R.string.browser_download_view)
    val exitCleanupFailedFmt = stringResource(R.string.browser_exit_cleanup_failed)

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        // Download proceeds even if notification permission is denied
    }

    LaunchedEffect(viewModel) {
        viewModel.requests.collect { req ->
            when (req) {
                is BrowserRequest.ExternalApp -> pendingExternalApps.add(req)
                is BrowserRequest.LongPress -> pendingLongPresses.add(req)
                is BrowserRequest.WebPermission -> pendingWebPermissions.add(req)
                is BrowserRequest.Geolocation -> pendingGeolocations.add(req)
                is BrowserRequest.FileChooser -> {
                    activeFileCallback?.onReceiveValue(null)
                    activeFileCallback = req.filePathCallback
                    try {
                        fileChooserLauncher.launch(req.fileChooserParams.createIntent())
                    } catch (_: Exception) {
                        activeFileCallback?.onReceiveValue(null)
                        activeFileCallback = null
                    }
                }
                is BrowserRequest.Download -> {
                    pendingDownloads.add(req)
                }
                is BrowserRequest.Message -> {
                    scope.launch {
                        snackbarHostState.showSnackbar(req.text)
                    }
                }
            }
        }
    }

    // Clipboard URL suggestion refreshed when entering edit mode
    var clipboardUrl by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(uiState.isAddressBarEditing) {
        if (uiState.isAddressBarEditing) {
            // 配合略快的输入框滑升曲线（220ms），避免剪贴板 toast 卡住首帧又缩短等待感
            kotlinx.coroutines.delay(210L)
            val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clipText = manager?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
            clipboardUrl = if (!clipText.isNullOrBlank() &&
                UrlResolver.isHttpOrHttpsUrl(clipText) &&
                clipText != uiState.tab.url
            ) {
                clipText
            } else {
                null
            }
        }
    }

    val newTabLabel = stringResource(R.string.browser_new_tab)
    val incognitoNewTabLabel = stringResource(R.string.browser_new_incognito_tab)
    val copiedMessage = stringResource(R.string.browser_copied)
    val bookmarkAddedMessage = stringResource(R.string.browser_bookmark_added)
    val bookmarkRemovedMessage = stringResource(R.string.browser_bookmark_removed)
    val returnedHomeMessage = stringResource(R.string.browser_returned_home)
    val undoLabel = stringResource(R.string.browser_undo)
    val shortcutAddedMessage = stringResource(R.string.browser_shortcut_added)
    val shortcutUnsupportedMessage = stringResource(R.string.browser_shortcut_unsupported)
    val printUnavailableMessage = stringResource(R.string.browser_print_unavailable)
    val openedInNewTabMessage = stringResource(R.string.browser_opened_in_new_tab)
    val switchTabLabel = stringResource(R.string.browser_switch_tab)
    val incognitoClearedMessage = stringResource(R.string.browser_incognito_closed_cleared)
    val hostAllowedFmt = stringResource(R.string.browser_site_host_allowed)

    fun openBackgroundTabWithSnackbar(url: String, isIncognito: Boolean) {
        val createdId = viewModel.openUrlInNewTab(url, isIncognito = isIncognito, select = false)
        scope.launch {
            val res = snackbarHostState.showSnackbar(
                message = openedInNewTabMessage,
                actionLabel = switchTabLabel,
                duration = androidx.compose.material3.SnackbarDuration.Short,
            )
            if (res == SnackbarResult.ActionPerformed) {
                viewModel.selectTab(createdId)
            }
        }
    }

    fun copyUrl(url: String) {
        if (url.isBlank()) return
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        manager?.setPrimaryClip(ClipData.newPlainText("URL", url))
        scope.launch {
            snackbarHostState.showSnackbar(copiedMessage)
        }
    }

    fun shareUrl(url: String, title: String) {
        if (url.isBlank()) return
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, url)
            if (title.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, title)
        }
        context.startActivity(Intent.createChooser(shareIntent, null))
    }

    fun addToHomeScreen(url: String, title: String) {
        if (!UrlResolver.isHttpOrHttpsUrl(url)) return
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            scope.launch { snackbarHostState.showSnackbar(shortcutUnsupportedMessage) }
            return
        }
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse(url)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        } ?: return
        val host = UrlResolver.extractHost(url)
        val label = title.ifBlank { host }.take(40)
        val favicon = viewModel.loadShortcutFavicon(url)
        val icon = if (favicon != null) {
            IconCompat.createWithBitmap(favicon)
        } else {
            IconCompat.createWithResource(context, context.applicationInfo.icon)
        }
        val shortcut = ShortcutInfoCompat.Builder(context, "qi_site_${url.hashCode()}")
            .setShortLabel(label)
            .setLongLabel(label)
            .setIcon(icon)
            .setIntent(launchIntent)
            .build()
        val requested = ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
        scope.launch {
            snackbarHostState.showSnackbar(
                if (requested) shortcutAddedMessage else shortcutUnsupportedMessage,
            )
        }
    }

    fun printCurrentPage(activeWebView: android.webkit.WebView?, title: String) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
        if (activeWebView == null || printManager == null) {
            scope.launch { snackbarHostState.showSnackbar(printUnavailableMessage) }
            return
        }
        val jobName = title.ifBlank { UrlResolver.extractHost(activeWebView.url.orEmpty()) }
            .ifBlank { "Qi" }
        val adapter = activeWebView.createPrintDocumentAdapter(jobName)
        printManager.print(jobName, adapter, PrintAttributes.Builder().build())
    }

    // System back priority: fullscreen video -> more menu -> find in page -> address bar edit -> WebView back
    BackHandler(
        enabled = isFullscreen ||
            uiState.isMenuVisible ||
            uiState.findState.isActive ||
            uiState.isAddressBarEditing ||
            !uiState.tab.isNewTab,
    ) {
        when {
            isFullscreen -> viewModel.hideCustomView()
            uiState.isMenuVisible -> viewModel.closeMenu()
            uiState.findState.isActive -> viewModel.closeFindInPage()
            uiState.isAddressBarEditing -> viewModel.closeAddressBar()
            else -> viewModel.goBack()
        }
    }

    val webView = remember(uiState.tab.id, uiState.tab.isNewTab, uiState.tab.isCrashed) {
        if (!uiState.tab.isNewTab && !uiState.tab.isCrashed) {
            viewModel.getOrCreateWebView()
        } else {
            null
        }
    }

    // 浏览器页的系统栏图标明暗由 BrowserScreen 根据工具栏背景与编辑态统一接管
    QiTheme(incognito = uiState.tab.isIncognito, syncSystemBars = false) {
        BrowserScreen(
            uiState = uiState,
            webView = webView,
            clipboardUrl = clipboardUrl,
            snackbarHostState = snackbarHostState,
            isSystemBarsActive = isSystemBarsActive,
            onOpenAddressBar = viewModel::openAddressBar,
            onCloseAddressBar = viewModel::closeAddressBar,
            onQueryChanged = viewModel::updateSuggestions,
            onDeleteHistorySuggestion = viewModel::deleteHistorySuggestion,
            onSelectSearchEngine = viewModel::selectSearchEngine,
            onSelectOpenTab = viewModel::selectTab,
            onSubmitInput = viewModel::submitInput,
            onCopyUrl = { copyUrl(uiState.tab.url) },
            onShareUrl = { shareUrl(uiState.tab.url, uiState.tab.title) },
            onShortcutClick = viewModel::openUrl,
            onShortcutNewTab = { url -> openBackgroundTabWithSnackbar(url, isIncognito = false) },
            onPinShortcut = viewModel::pinShortcut,
            onUnpinShortcut = viewModel::unpinShortcut,
            onAddShortcutClick = { showAddShortcutDialog = true },
            onRemoveShortcut = viewModel::hideTopSite,
            onToggleIncognitoCookies = viewModel::setIncognitoBlockThirdPartyCookies,
            onProceedUnsafeSsl = viewModel::proceedPastSslError,
            onAllowBlockedHost = { host ->
                viewModel.allowBlockedRequestHost(host)
                scope.launch { snackbarHostState.showSnackbar(hostAllowedFmt.format(host)) }
            },
            onUpdateSiteProxyPolicy = viewModel::setCurrentSiteProxyPolicy,
            onAddToHomeScreen = { addToHomeScreen(uiState.tab.url, uiState.tab.title) },
            onPrintPage = { printCurrentPage(webView, uiState.tab.title) },
            onHomeClick = {
                val hadPage = viewModel.goHome()
                if (hadPage) {
                    scope.launch {
                        val res = snackbarHostState.showSnackbar(
                            message = returnedHomeMessage,
                            actionLabel = undoLabel,
                            duration = androidx.compose.material3.SnackbarDuration.Short,
                        )
                        if (res == SnackbarResult.ActionPerformed) {
                            viewModel.undoGoHome()
                        }
                    }
                }
            },
            onBackClick = { viewModel.goBack() },
            onGetBackHistory = viewModel::getBackHistory,
            onNavigateHistory = viewModel::navigateHistoryBySteps,
            onReloadOrStopClick = {
                if (uiState.tab.isLoading) viewModel.stopLoading() else viewModel.reload()
            },
            onRefreshPage = { viewModel.reload() },
            onForwardClick = { viewModel.goForward() },
            onSwitchTabByOffset = viewModel::switchTabByOffset,
            onSwitchToOtherSection = { viewModel.switchToOtherSection() },
            onOpenFindInPage = viewModel::openFindInPage,
            onFindQueryChange = viewModel::findInPage,
            onFindPrev = { viewModel.findNext(forward = false) },
            onFindNext = { viewModel.findNext(forward = true) },
            onCloseFindInPage = viewModel::closeFindInPage,
            onUpdateSitePermission = viewModel::updateCurrentSitePermission,
            onOpenSiteSettings = onOpenSiteSettings,
            onToggleBookmark = {
                viewModel.toggleCurrentBookmark { added ->
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            if (added) bookmarkAddedMessage else bookmarkRemovedMessage,
                        )
                    }
                }
            },
            onNewTabClick = { viewModel.newTab(isIncognito = false) },
            onNewIncognitoTabClick = { viewModel.newTab(isIncognito = true) },
            onCloseTabClick = viewModel::closeCurrentTab,
            onCloseAllIncognitoClick = {
                viewModel.closeAllIncognitoTabs()
                scope.launch { snackbarHostState.showSnackbar(incognitoClearedMessage) }
            },
            onReloadFromCrash = viewModel::recoverFromCrash,
            onTabsClick = {
                viewModel.captureActiveThumbnail()
                val controller = tabTransition
                if (controller != null && rootView.width > 0 && rootView.height > 0) {
                    val toolbarPx = with(density) { 56.dp.toPx() }
                    val topCropPx = if (uiState.bottomToolbar) {
                        statusBarTopPx.toInt().coerceIn(0, rootView.height)
                    } else {
                        (statusBarTopPx + toolbarPx).toInt().coerceIn(0, rootView.height)
                    }
                    val fullRect = if (uiState.bottomToolbar) {
                        Rect(
                            left = 0f,
                            top = statusBarTopPx,
                            right = rootView.width.toFloat(),
                            bottom = (rootView.height - navBarBottomPx - toolbarPx).coerceAtLeast(statusBarTopPx + 1f),
                        )
                    } else {
                        Rect(
                            left = 0f,
                            top = statusBarTopPx + toolbarPx,
                            right = rootView.width.toFloat(),
                            bottom = rootView.height.toFloat(),
                        )
                    }
                    val cardRect = controller.cardRects[uiState.tab.id] ?: estimateTabCardRect(
                        indexInSection = viewModel.activeTabIndexInSection(),
                        screenWidthPx = rootView.width.toFloat(),
                        statusBarHeightPx = statusBarTopPx,
                        density = density,
                    )
                    val tabId = uiState.tab.id
                    val tabUrl = uiState.tab.url
                    val cachedSnapshot = if (uiState.tab.isNewTab) {
                        controller.previewSnapshots[tabId]
                    } else {
                        viewModel.loadActiveThumbnail() ?: controller.previewSnapshots[tabId]
                    }
                    val specTitle = when {
                        uiState.tab.title.isNotBlank() -> uiState.tab.title
                        uiState.tab.url.isNotBlank() -> UrlResolver.extractHost(uiState.tab.url)
                        uiState.tab.isIncognito -> incognitoNewTabLabel
                        else -> newTabLabel
                    }
                    if (cachedSnapshot != null) {
                        controller.startShrink(
                            TabTransitionSpec(
                                tabId = tabId,
                                isShrinking = true,
                                isIncognito = uiState.tab.isIncognito,
                                isNewTab = uiState.tab.isNewTab,
                                displayedTabCount = uiState.displayedTabCount,
                                title = specTitle,
                                url = tabUrl,
                                bitmap = cachedSnapshot,
                                fullRect = fullRect,
                                cardRect = cardRect,
                            ),
                        )
                        onOpenTabs()
                        // 后台异步通过 PixelCopy 刷新最新视口快照，不阻塞首帧
                        captureViewportSnapshotAsync(window, rootView, topCropPx) { fresh ->
                            controller.updateSnapshot(tabId, fresh)
                        }
                    } else {
                        val isIncognito = uiState.tab.isIncognito
                        val isNewTab = uiState.tab.isNewTab
                        val count = uiState.displayedTabCount
                        captureViewportSnapshotAsync(window, rootView, topCropPx) { fresh ->
                            controller.savePreviewSnapshot(tabId, fresh)
                            controller.startShrink(
                                TabTransitionSpec(
                                    tabId = tabId,
                                    isShrinking = true,
                                    isIncognito = isIncognito,
                                    isNewTab = isNewTab,
                                    displayedTabCount = count,
                                    title = specTitle,
                                    url = tabUrl,
                                    bitmap = fresh,
                                    fullRect = fullRect,
                                    cardRect = cardRect,
                                ),
                            )
                            onOpenTabs()
                        }
                    }
                    return@BrowserScreen
                }
                onOpenTabs()
            },
            onOpenMenu = viewModel::openMenu,
            onCloseMenu = viewModel::closeMenu,
            onOpenBookmarks = {
                viewModel.closeMenu()
                scope.launch {
                    kotlinx.coroutines.delay(185L)
                    onOpenBookmarks()
                }
            },
            onOpenHistory = {
                viewModel.closeMenu()
                scope.launch {
                    kotlinx.coroutines.delay(185L)
                    onOpenHistory()
                }
            },
            onOpenDownloads = {
                viewModel.closeMenu()
                scope.launch {
                    kotlinx.coroutines.delay(185L)
                    onOpenDownloads()
                }
            },
            onOpenSniffer = onOpenSniffer,
            onToggleDesktopMode = viewModel::toggleDesktopMode,
            onToggleSiteAdBlock = viewModel::toggleAdBlockForCurrentSite,
            onCycleWebDarkMode = viewModel::cycleWebDarkMode,
            onToggleProxy = {
                viewModel.toggleProxyFromMenu {
                    viewModel.closeMenu()
                    scope.launch {
                        kotlinx.coroutines.delay(185L)
                        onOpenProxy()
                    }
                }
            },
            onOpenProxy = {
                viewModel.closeMenu()
                scope.launch {
                    kotlinx.coroutines.delay(185L)
                    onOpenProxy()
                }
            },
            onOpenLocation = {
                viewModel.closeMenu()
                scope.launch {
                    kotlinx.coroutines.delay(185L)
                    onOpenLocation()
                }
            },
            onOpenSettings = {
                viewModel.closeMenu()
                scope.launch {
                    kotlinx.coroutines.delay(185L)
                    onOpenSettings()
                }
            },
            onExitApp = {
                viewModel.closeMenu()
                viewModel.exitApp(
                    onFinish = { activity?.finishAffinity() },
                    onError = { error ->
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                exitCleanupFailedFmt.format(
                                    error.message ?: error.javaClass.simpleName,
                                ),
                            )
                        }
                    },
                )
            },
        )

        pendingExternalApps.firstOrNull()?.let { ext ->
            ExternalAppDialog(
                request = ext,
                onAllow = { alwaysAllow ->
                    if (alwaysAllow && ext.allowRemember && ext.host.isNotBlank()) {
                        viewModel.allowExternalAppForHost(ext.host)
                    }
                    pendingExternalApps.removeFirstOrNull()
                    try {
                        context.startActivity(ext.intent)
                    } catch (_: Exception) {
                        // Ignore if app vanished
                    }
                },
                onDismiss = { pendingExternalApps.removeFirstOrNull() },
            )
        }

        pendingLongPresses.firstOrNull()?.let { lp ->
            LongPressSheet(
                request = lp,
                onLoadImagePreview = viewModel::loadImagePreview,
                onOpenInNewTab = { url, isIncognito, select ->
                    pendingLongPresses.removeFirstOrNull()
                    if (select) {
                        viewModel.openUrlInNewTab(url, isIncognito = isIncognito, select = true)
                    } else {
                        openBackgroundTabWithSnackbar(url, isIncognito = isIncognito)
                    }
                },
                onCopyUrl = { url ->
                    pendingLongPresses.removeFirstOrNull()
                    copyUrl(url)
                },
                onShareUrl = { url ->
                    pendingLongPresses.removeFirstOrNull()
                    shareUrl(url, "")
                },
                onDownload = { url, isIncognito ->
                    pendingLongPresses.removeFirstOrNull()
                    viewModel.enqueueSimpleDownload(url, isIncognito) {
                        scope.launch { snackbarHostState.showSnackbar(downloadStartedMessage) }
                    }
                },
                onDismiss = { pendingLongPresses.removeFirstOrNull() },
            )
        }

        pendingWebPermissions.firstOrNull()?.let { perm ->
            WebPermissionDialog(
                permission = perm,
                onAllow = { androidPermissions, rememberChoice ->
                    pendingWebPermissions.removeFirstOrNull()
                    if (rememberChoice) {
                        viewModel.updatePermissionPolicy(
                            origin = perm.origin,
                            resources = perm.resources,
                            policy = PermissionPolicy.Allow,
                        )
                    }
                    val missing = androidPermissions.filter {
                        ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
                    }
                    if (missing.isEmpty()) {
                        perm.request.grant(perm.resources.toTypedArray())
                    } else {
                        pendingRuntimePermissions.add(
                            RuntimePermissionRequest(missing.toTypedArray()) { granted ->
                                if (granted) perm.request.grant(perm.resources.toTypedArray())
                                else perm.request.deny()
                            },
                        )
                    }
                },
                onDeny = { rememberChoice ->
                    if (rememberChoice) {
                        viewModel.updatePermissionPolicy(
                            origin = perm.origin,
                            resources = perm.resources,
                            policy = PermissionPolicy.Deny,
                        )
                    }
                    perm.request.deny()
                    pendingWebPermissions.removeFirstOrNull()
                },
            )
        }

        pendingGeolocations.firstOrNull()?.let { geo ->
            GeolocationDialog(
                request = geo,
                onAllow = {
                    pendingGeolocations.removeFirstOrNull()
                    val fineGranted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.ACCESS_FINE_LOCATION,
                    ) == PackageManager.PERMISSION_GRANTED
                    val coarseGranted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (fineGranted || coarseGranted) {
                        geo.callback.invoke(geo.origin, true, false)
                    } else {
                        pendingRuntimePermissions.add(
                            RuntimePermissionRequest(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION,
                                ),
                            ) { granted ->
                                geo.callback.invoke(geo.origin, granted, false)
                            },
                        )
                    }
                },
                onDeny = {
                    geo.callback.invoke(geo.origin, false, false)
                    pendingGeolocations.removeFirstOrNull()
                },
            )
        }

        pendingDownloads.firstOrNull()?.let { dl ->
            NewDownloadDialog(
                request = dl,
                defaultThreads = uiState.downloadThreads,
                onStart = { name, threads ->
                    pendingDownloads.removeFirstOrNull()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS,
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    viewModel.startDownload(dl, name, threads) {
                        scope.launch {
                            val res = snackbarHostState.showSnackbar(
                                message = downloadStartedMessage,
                                actionLabel = downloadViewAction,
                            )
                            if (res == SnackbarResult.ActionPerformed) {
                                onOpenDownloads()
                            }
                        }
                    }
                },
                onDismiss = { pendingDownloads.removeFirstOrNull() },
            )
        }

        if (showAddShortcutDialog) {
            AddPinnedShortcutDialog(
                onConfirm = { title, url ->
                    showAddShortcutDialog = false
                    viewModel.pinShortcut(title, url)
                },
                onDismiss = { showAddShortcutDialog = false },
            )
        }
    }
}
