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
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import com.dumese.qi.core.ui.motion.LocalTabSwitcherTransition
import com.dumese.qi.core.ui.motion.TabTransitionSpec
import com.dumese.qi.core.ui.motion.captureViewportSnapshotAsync
import com.dumese.qi.core.ui.motion.estimateTabCardRect
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dumese.qi.core.browser.BackHistoryItem
import com.dumese.qi.core.browser.BrowserRequest
import com.dumese.qi.core.common.url.UrlResolver
import com.dumese.qi.core.designsystem.theme.QiTheme
import com.dumese.qi.core.model.PermissionPolicy
import com.dumese.qi.core.model.SearchEngine
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private data class RuntimePermissionRequest(
    val permissions: Array<String>,
    val onResult: (Boolean) -> Unit,
)

@Composable
internal fun BrowserRoute(
    onOpenTabs: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSniffer: () -> Unit,
    onOpenProxy: () -> Unit,
    onOpenLocation: () -> Unit,
    onOpenSettings: () -> Unit,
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
    val localView = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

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
            val prevOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            onDispose {
                controller.show(WindowInsetsCompat.Type.systemBars())
                activity?.requestedOrientation = prevOrientation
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

    // System back priority: fullscreen video -> more menu -> address bar edit -> WebView back
    BackHandler(enabled = isFullscreen || uiState.isMenuVisible || uiState.isAddressBarEditing || !uiState.tab.isNewTab) {
        when {
            isFullscreen -> viewModel.hideCustomView()
            uiState.isMenuVisible -> viewModel.closeMenu()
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

    QiTheme(incognito = uiState.tab.isIncognito) {
        BrowserScreen(
            uiState = uiState,
            webView = webView,
            clipboardUrl = clipboardUrl,
            snackbarHostState = snackbarHostState,
            onOpenAddressBar = viewModel::openAddressBar,
            onCloseAddressBar = viewModel::closeAddressBar,
            onQueryChanged = viewModel::updateSuggestions,
            onSelectSearchEngine = viewModel::selectSearchEngine,
            onSubmitInput = viewModel::submitInput,
            onCopyUrl = { copyUrl(uiState.tab.url) },
            onShareUrl = { shareUrl(uiState.tab.url, uiState.tab.title) },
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
            onForwardClick = { viewModel.goForward() },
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
            onReloadFromCrash = viewModel::recoverFromCrash,
            onTabsClick = {
                viewModel.captureActiveThumbnail()
                val controller = tabTransition
                if (controller != null && rootView.width > 0 && rootView.height > 0) {
                    val toolbarBottomPx = statusBarTopPx + with(density) { 56.dp.toPx() }
                    val topCropPx = toolbarBottomPx.toInt().coerceIn(0, rootView.height)
                    val fullRect = Rect(
                        left = 0f,
                        top = toolbarBottomPx,
                        right = rootView.width.toFloat(),
                        bottom = rootView.height.toFloat(),
                    )
                    val cardRect = controller.cardRects[uiState.tab.id] ?: estimateTabCardRect(
                        indexInSection = viewModel.activeTabIndexInSection(),
                        screenWidthPx = rootView.width.toFloat(),
                        statusBarHeightPx = statusBarTopPx,
                        density = density,
                    )
                    val tabId = uiState.tab.id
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
                        // 首次无缓存时等待异步 PixelCopy 完成后再启动缩进，避免主线程卡顿与占位闪烁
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
                onOpenInNewTab = { url, isIncognito ->
                    pendingLongPresses.removeFirstOrNull()
                    viewModel.openUrlInNewTab(url, isIncognito = isIncognito)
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
    }
}

@Composable
internal fun BrowserScreen(
    uiState: BrowserUiState,
    webView: android.webkit.WebView?,
    clipboardUrl: String?,
    snackbarHostState: SnackbarHostState,
    onOpenAddressBar: () -> Unit,
    onCloseAddressBar: () -> Unit,
    onQueryChanged: (String) -> Unit,
    onSelectSearchEngine: (SearchEngine) -> Unit,
    onSubmitInput: (String) -> Unit,
    onCopyUrl: () -> Unit,
    onShareUrl: () -> Unit,
    onHomeClick: () -> Unit = {},
    onBackClick: () -> Unit,
    onGetBackHistory: () -> List<BackHistoryItem>,
    onNavigateHistory: (Int) -> Unit,
    onReloadOrStopClick: () -> Unit,
    onForwardClick: () -> Unit,
    onToggleBookmark: () -> Unit,
    onNewTabClick: () -> Unit,
    onNewIncognitoTabClick: () -> Unit,
    onCloseTabClick: () -> Unit,
    onReloadFromCrash: () -> Unit,
    onTabsClick: () -> Unit,
    onOpenMenu: () -> Unit,
    onCloseMenu: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSniffer: () -> Unit,
    onToggleDesktopMode: () -> Unit,
    onToggleSiteAdBlock: () -> Unit = {},
    onCycleWebDarkMode: () -> Unit = {},
    onToggleProxy: () -> Unit = {},
    onOpenProxy: () -> Unit,
    onOpenLocation: () -> Unit,
    onOpenSettings: () -> Unit,
    onExitApp: () -> Unit = {},
) {
    var toolbarHeightPx by remember { mutableFloatStateOf(0f) }
    var toolbarOffsetPx by remember { mutableFloatStateOf(0f) }
    val toolbarSnapAnim = remember { Animatable(0f) }
    var lastScrollEventToken by remember { mutableIntStateOf(0) }
    var showSiteInfoDialog by remember { mutableStateOf(false) }
    var ntpSearchBoxTopPx by remember { mutableStateOf<Float?>(null) }

    val forceShowToolbar = !uiState.toolbarAutoHide ||
        uiState.tab.isNewTab ||
        uiState.tab.isLoading ||
        uiState.tab.isCrashed ||
        uiState.tab.sslErrorUrl != null ||
        uiState.isAddressBarEditing

    LaunchedEffect(forceShowToolbar, uiState.tab.id) {
        if (forceShowToolbar && toolbarOffsetPx != 0f) {
            toolbarSnapAnim.snapTo(toolbarOffsetPx)
            toolbarSnapAnim.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
            ) {
                toolbarOffsetPx = value
            }
        }
    }

    // 与 Chrome 一致：滚动停止后若工具栏停在中间位置，按阈值平滑吸附至全显或全隐
    // 滚动期间直接写 mutableFloatStateOf，避免每像素启动协程
    LaunchedEffect(lastScrollEventToken, forceShowToolbar, toolbarHeightPx) {
        if (forceShowToolbar || toolbarHeightPx <= 0f || lastScrollEventToken == 0) return@LaunchedEffect
        kotlinx.coroutines.delay(140L)
        val cur = toolbarOffsetPx
        if (cur > 1f && cur < toolbarHeightPx - 1f) {
            val target = if (cur >= toolbarHeightPx * 0.45f) toolbarHeightPx else 0f
            toolbarSnapAnim.snapTo(cur)
            toolbarSnapAnim.animateTo(
                targetValue = target,
                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
            ) {
                toolbarOffsetPx = value
            }
        }
    }

    val isDarkChrome = uiState.tab.isIncognito ||
        com.dumese.qi.core.designsystem.theme.LocalQiThemeConfig.current.darkTheme == true
    val isWebContentVisible = !uiState.tab.isNewTab &&
        !uiState.tab.isCrashed &&
        uiState.tab.sslErrorUrl == null
    val pageThemeColor = uiState.tab.themeColorArgb
    val statusBarColor = when {
        !isWebContentVisible -> MaterialTheme.colorScheme.surface
        pageThemeColor != null -> Color(pageThemeColor)
        isDarkChrome -> Color(0xFF1C1B1F)
        else -> Color.White
    }
    val statusBarLightIcons = statusBarColor.luminance() > 0.5f
    val statusBarView = LocalView.current
    if (!statusBarView.isInEditMode) {
        SideEffect {
            val window = (statusBarView.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, statusBarView).isAppearanceLightStatusBars =
                statusBarLightIcons
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(bottom = 64.dp),
            )
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                when {
                    uiState.tab.isNewTab -> {
                        NewTabPage(
                            isIncognito = uiState.tab.isIncognito,
                            onSearchClick = onOpenAddressBar,
                            onSearchBoxPositioned = { ntpSearchBoxTopPx = it },
                        )
                    }
                    uiState.tab.isCrashed -> {
                        CrashPage(
                            onReload = onReloadFromCrash,
                            onGoHome = onNewTabClick,
                        )
                    }
                    uiState.tab.sslErrorUrl != null -> {
                        SslErrorPage(
                            url = uiState.tab.sslErrorUrl.orEmpty(),
                            reason = uiState.tab.sslErrorMessage.orEmpty(),
                            onGoBack = onBackClick,
                        )
                    }
                    webView != null -> {
                        val estimatedToolbarPx = with(LocalDensity.current) { 58.dp.toPx() }
                        WebViewContainer(
                            webView = webView,
                            onScrollDelta = { dy, scrollY ->
                                if (!forceShowToolbar && toolbarHeightPx > 0f) {
                                    toolbarOffsetPx = if (scrollY <= 0) {
                                        0f
                                    } else {
                                        (toolbarOffsetPx + dy).coerceIn(0f, toolbarHeightPx)
                                    }
                                    lastScrollEventToken++
                                }
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .layout { measurable, constraints ->
                                    val effectiveHeight = if (toolbarHeightPx > 0f) toolbarHeightPx else estimatedToolbarPx
                                    val topGap = (effectiveHeight - toolbarOffsetPx)
                                        .roundToInt()
                                        .coerceIn(0, constraints.maxHeight)
                                    val contentHeight = (constraints.maxHeight - topGap).coerceAtLeast(0)
                                    val placeable = measurable.measure(
                                        constraints.copy(minHeight = contentHeight, maxHeight = contentHeight),
                                    )
                                    layout(constraints.maxWidth, constraints.maxHeight) {
                                        placeable.place(0, topGap)
                                    }
                                },
                        )
                    }
                }
            }

            if (!uiState.isAddressBarEditing && uiState.customView == null) {
                TopToolbar(
                    tab = uiState.tab,
                    tabCount = uiState.displayedTabCount,
                    sniffedCount = uiState.sniffedCount,
                    proxyStatus = uiState.proxyStatus,
                    toolbarColor = statusBarColor,
                    isLightToolbar = statusBarLightIcons,
                    isMenuVisible = uiState.isMenuVisible,
                    isBookmarked = uiState.isBookmarked,
                    isSiteAdBlockEnabled = uiState.isSiteAdBlockEnabled,
                    webDarkMode = uiState.webDarkMode,
                    onHomeClick = onHomeClick,
                    onBackClick = onBackClick,
                    onGetBackHistory = onGetBackHistory,
                    onNavigateHistory = onNavigateHistory,
                    onAddressClick = onOpenAddressBar,
                    onReloadOrStopClick = onReloadOrStopClick,
                    onSnifferClick = onOpenSniffer,
                    onTabsClick = onTabsClick,
                    onNewTabQuick = onNewTabClick,
                    onNewIncognitoTabQuick = onNewIncognitoTabClick,
                    onCloseTabQuick = onCloseTabClick,
                    onMoreClick = onOpenMenu,
                    onDismissMenu = onCloseMenu,
                    onForward = onForwardClick,
                    onToggleBookmark = onToggleBookmark,
                    onSiteInfo = { showSiteInfoDialog = true },
                    onShare = onShareUrl,
                    onBookmarks = onOpenBookmarks,
                    onHistory = onOpenHistory,
                    onDownloads = onOpenDownloads,
                    onToggleDesktopMode = onToggleDesktopMode,
                    onToggleSiteAdBlock = onToggleSiteAdBlock,
                    onCycleWebDarkMode = onCycleWebDarkMode,
                    onToggleProxy = onToggleProxy,
                    onProxy = onOpenProxy,
                    onLocation = onOpenLocation,
                    onSettings = onOpenSettings,
                    onExit = onExitApp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .onSizeChanged { toolbarHeightPx = it.height.toFloat() }
                        .graphicsLayer { translationY = -toolbarOffsetPx },
                )
            }

            if (uiState.customView == null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .windowInsetsTopHeight(WindowInsets.statusBars)
                        .background(statusBarColor),
                )
            }

            ChromeMoreMenuOverlay(
                expanded = uiState.isMenuVisible && !uiState.isAddressBarEditing && uiState.customView == null,
                tab = uiState.tab,
                isBookmarked = uiState.isBookmarked,
                isSiteAdBlockEnabled = uiState.isSiteAdBlockEnabled,
                webDarkMode = uiState.webDarkMode,
                proxyStatus = uiState.proxyStatus,
                onDismiss = onCloseMenu,
                onForward = onForwardClick,
                onToggleBookmark = onToggleBookmark,
                onDownloads = onOpenDownloads,
                onSiteInfo = { showSiteInfoDialog = true },
                onReloadOrStop = onReloadOrStopClick,
                onNewTab = onNewTabClick,
                onNewIncognitoTab = onNewIncognitoTabClick,
                onHistory = onOpenHistory,
                onBookmarks = onOpenBookmarks,
                onShare = onShareUrl,
                onToggleSiteAdBlock = onToggleSiteAdBlock,
                onToggleProxy = onToggleProxy,
                onProxy = onOpenProxy,
                onLocation = onOpenLocation,
                onToggleDesktopMode = onToggleDesktopMode,
                onCycleWebDarkMode = onCycleWebDarkMode,
                onSettings = onOpenSettings,
                onExit = onExitApp,
            )

            AddressEditOverlay(
                visible = uiState.isAddressBarEditing,
                isFromNewTab = uiState.tab.isNewTab,
                ntpSearchBoxTopPx = ntpSearchBoxTopPx,
                currentUrl = uiState.tab.url,
                clipboardUrl = clipboardUrl,
                suggestions = uiState.suggestions,
                searchEngines = uiState.searchEngines,
                activeSearchEngine = uiState.activeSearchEngine,
                onQueryChanged = onQueryChanged,
                onSelectSearchEngine = onSelectSearchEngine,
                onSubmit = onSubmitInput,
                onCopyCurrentUrl = onCopyUrl,
                onShareCurrentUrl = onShareUrl,
                onDismiss = onCloseAddressBar,
            )

            FullscreenVideoOverlay(customViewState = uiState.customView)
        }
    }

    if (showSiteInfoDialog) {
        SiteInfoSheet(
            url = uiState.tab.url,
            securityState = uiState.tab.securityState,
            blockedCount = uiState.tab.blockedCount,
            onDismiss = { showSiteInfoDialog = false },
        )
    }
}
