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
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.dumese.qi.core.designsystem.theme.isQiDarkAppearance
import com.dumese.qi.core.designsystem.theme.qiBrowserBarDefault
import com.dumese.qi.core.ui.motion.LocalTabSwitcherTransition
import com.dumese.qi.core.ui.motion.TabTransitionSpec
import com.dumese.qi.core.ui.motion.captureViewportSnapshotAsync
import com.dumese.qi.core.ui.motion.estimateTabCardRect
import kotlin.math.abs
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
    isSystemBarsActive: Boolean = true,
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
    val shortcutAddedMessage = stringResource(R.string.browser_shortcut_added)
    val shortcutUnsupportedMessage = stringResource(R.string.browser_shortcut_unsupported)
    val printUnavailableMessage = stringResource(R.string.browser_print_unavailable)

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
            onSubmitInput = viewModel::submitInput,
            onCopyUrl = { copyUrl(uiState.tab.url) },
            onShareUrl = { shareUrl(uiState.tab.url, uiState.tab.title) },
            onShortcutClick = viewModel::openUrl,
            onShortcutNewTab = { url -> viewModel.openUrlInNewTab(url, isIncognito = false) },
            onRemoveShortcut = viewModel::hideTopSite,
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
    isSystemBarsActive: Boolean = true,
    onOpenAddressBar: () -> Unit,
    onCloseAddressBar: () -> Unit,
    onQueryChanged: (String) -> Unit,
    onDeleteHistorySuggestion: (id: Long, currentQuery: String) -> Unit,
    onSelectSearchEngine: (SearchEngine) -> Unit,
    onSubmitInput: (String) -> Unit,
    onCopyUrl: () -> Unit,
    onShareUrl: () -> Unit,
    onShortcutClick: (String) -> Unit = {},
    onShortcutNewTab: (String) -> Unit = {},
    onRemoveShortcut: (String) -> Unit = {},
    onAddToHomeScreen: () -> Unit = {},
    onPrintPage: () -> Unit = {},
    onHomeClick: () -> Unit = {},
    onBackClick: () -> Unit,
    onGetBackHistory: () -> List<BackHistoryItem>,
    onNavigateHistory: (Int) -> Unit,
    onReloadOrStopClick: () -> Unit,
    onRefreshPage: () -> Unit,
    onForwardClick: () -> Unit,
    onSwitchTabByOffset: (Int) -> Boolean,
    onOpenFindInPage: () -> Unit,
    onFindQueryChange: (String) -> Unit,
    onFindPrev: () -> Unit,
    onFindNext: () -> Unit,
    onCloseFindInPage: () -> Unit,
    onUpdateSitePermission: (resource: String, policy: PermissionPolicy) -> Unit,
    onOpenSiteSettings: () -> Unit,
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
        uiState.tab.loadErrorUrl != null ||
        uiState.isAddressBarEditing ||
        uiState.findState.isActive

    val isToolbarSettledShown = forceShowToolbar || toolbarOffsetPx <= 0.5f
    val isToolbarSettledHidden = !forceShowToolbar && toolbarHeightPx > 0f && toolbarOffsetPx >= toolbarHeightPx - 0.5f
    var settledShownInset by remember { mutableStateOf(true) }
    LaunchedEffect(isToolbarSettledShown, isToolbarSettledHidden) {
        if (isToolbarSettledShown) settledShownInset = true
        else if (isToolbarSettledHidden) settledShownInset = false
    }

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

    val isWebContentVisible = !uiState.tab.isNewTab &&
        !uiState.tab.isCrashed &&
        uiState.tab.sslErrorUrl == null &&
        uiState.tab.loadErrorUrl == null
    val darkAppearance = isQiDarkAppearance()
    val pageThemeColor = uiState.tab.themeColorArgb?.let(::Color)
    // 深色与无痕外观下忽略浅色网页主题色，避免出现白底强光条与前景反色
    val allowPageThemeColor = pageThemeColor != null &&
        (!darkAppearance || pageThemeColor.luminance() <= 0.5f)
    val targetBarColor = when {
        !isWebContentVisible -> MaterialTheme.qiBrowserBarDefault
        allowPageThemeColor -> pageThemeColor
        else -> MaterialTheme.qiBrowserBarDefault
    }
    val statusBarColor by animateColorAsState(
        targetValue = targetBarColor,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "browser_bar_color",
    )
    val isLightToolbar = targetBarColor.luminance() > 0.5f
    val bottomToolbar = uiState.bottomToolbar
    val statusBarLightIcons = if (uiState.isAddressBarEditing) {
        !darkAppearance
    } else {
        isLightToolbar
    }
    val navBarLightIcons = if (bottomToolbar && !uiState.isAddressBarEditing) {
        isLightToolbar
    } else {
        !darkAppearance
    }
    val statusBarView = LocalView.current
    if (!statusBarView.isInEditMode && isSystemBarsActive) {
        SideEffect {
            val window = (statusBarView.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, statusBarView)
            controller.isAppearanceLightStatusBars = statusBarLightIcons
            controller.isAppearanceLightNavigationBars = navBarLightIcons
        }
    }

    val density = LocalDensity.current
    val pullTriggerPx = with(density) { 80.dp.toPx() }
    var pullDistancePx by remember { mutableFloatStateOf(0f) }

    val snackbarBottomPad = when {
        uiState.isAddressBarEditing -> 12.dp
        bottomToolbar -> 64.dp
        else -> 16.dp
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(bottom = snackbarBottomPad),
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
                            topSites = uiState.topSites,
                            onShortcutClick = onShortcutClick,
                            onShortcutNewTab = onShortcutNewTab,
                            onRemoveShortcut = onRemoveShortcut,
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
                    uiState.tab.loadErrorUrl != null -> {
                        LoadErrorPage(
                            url = uiState.tab.loadErrorUrl.orEmpty(),
                            reason = uiState.tab.loadErrorMessage.orEmpty(),
                            onReload = onRefreshPage,
                            onGoBack = onBackClick,
                        )
                    }
                    webView != null -> {
                        val estimatedToolbarPx = with(density) { 58.dp.toPx() }
                        val reserveTop = !bottomToolbar && settledShownInset
                        val reserveBottom = bottomToolbar && settledShownInset
                        // 仅在工具栏完全吸附后调整一次容器高度，滚动拖拽阶段仅走 GPU translationY，避免每帧重排 WebView
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(webView, uiState.tab.id, forceShowToolbar) {
                                    var tracking = false
                                    var startY = 0f
                                    var startX = 0f
                                    awaitPointerEventScope {
                                        while (true) {
                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                            val change = event.changes.firstOrNull() ?: continue
                                            if (event.changes.size > 1) {
                                                tracking = false
                                                pullDistancePx = 0f
                                                continue
                                            }
                                            if (change.pressed && !tracking) {
                                                if (webView.scrollY == 0 && !uiState.isMenuVisible && !uiState.isAddressBarEditing) {
                                                    tracking = true
                                                    startY = change.position.y
                                                    startX = change.position.x
                                                }
                                            } else if (change.pressed && tracking) {
                                                val dy = change.position.y - startY
                                                val dx = change.position.x - startX
                                                if (webView.scrollY > 0 || dy < -12f || abs(dx) > abs(dy) * 1.15f && pullDistancePx == 0f) {
                                                    tracking = false
                                                    pullDistancePx = 0f
                                                } else if (dy > 24f) {
                                                    pullDistancePx = ((dy - 24f) * 0.55f).coerceIn(0f, pullTriggerPx * 1.4f)
                                                }
                                            } else if (!change.pressed && tracking) {
                                                if (pullDistancePx >= pullTriggerPx) {
                                                    onRefreshPage()
                                                }
                                                tracking = false
                                                pullDistancePx = 0f
                                            }
                                        }
                                    }
                                },
                        ) {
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
                                    .graphicsLayer {
                                        val effectiveHeight = if (toolbarHeightPx > 0f) toolbarHeightPx else estimatedToolbarPx
                                        translationY = if (!bottomToolbar && !isToolbarSettledShown && !isToolbarSettledHidden) {
                                            (effectiveHeight - toolbarOffsetPx) - (if (reserveTop) effectiveHeight else 0f)
                                        } else {
                                            0f
                                        }
                                    }
                                    .layout { measurable, constraints ->
                                        val effectiveHeight = if (toolbarHeightPx > 0f) toolbarHeightPx else estimatedToolbarPx
                                        val topGap = if (reserveTop) effectiveHeight.roundToInt() else 0
                                        val bottomGap = if (reserveBottom) effectiveHeight.roundToInt() else 0
                                        val contentHeight = (constraints.maxHeight - topGap - bottomGap).coerceAtLeast(0)
                                        val placeable = measurable.measure(
                                            constraints.copy(minHeight = contentHeight, maxHeight = contentHeight),
                                        )
                                        layout(constraints.maxWidth, constraints.maxHeight) {
                                            placeable.place(0, topGap)
                                        }
                                    },
                            )

                            if (pullDistancePx > 4f) {
                                val effectiveTop = if (reserveTop && toolbarHeightPx > 0f) {
                                    toolbarHeightPx
                                } else {
                                    0f
                                }
                                val progress = (pullDistancePx / pullTriggerPx).coerceIn(0f, 1f)
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shadowElevation = 4.dp,
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .offset {
                                            IntOffset(
                                                x = 0,
                                                y = (effectiveTop + pullDistancePx - 20.dp.toPx()).roundToInt(),
                                            )
                                        }
                                        .size(38.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (progress >= 1f) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(20.dp),
                                                strokeWidth = 2.2.dp,
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.Refresh,
                                                contentDescription = stringResource(R.string.browser_reload),
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier
                                                    .size(20.dp)
                                                    .graphicsLayer {
                                                        rotationZ = progress * 270f
                                                        alpha = (0.35f + 0.65f * progress).coerceIn(0f, 1f)
                                                    },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (!uiState.isAddressBarEditing && uiState.customView == null) {
                val barModifier = if (bottomToolbar) {
                    Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .onSizeChanged { toolbarHeightPx = it.height.toFloat() }
                        .graphicsLayer { translationY = toolbarOffsetPx }
                } else {
                    Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .onSizeChanged { toolbarHeightPx = it.height.toFloat() }
                        .graphicsLayer { translationY = -toolbarOffsetPx }
                }
                if (uiState.findState.isActive) {
                    FindInPageBar(
                        state = uiState.findState,
                        onQueryChange = onFindQueryChange,
                        onFindPrev = onFindPrev,
                        onFindNext = onFindNext,
                        onClose = onCloseFindInPage,
                        modifier = barModifier,
                    )
                } else {
                    BrowserToolbar(
                        tab = uiState.tab,
                        tabCount = uiState.displayedTabCount,
                        sniffedCount = uiState.sniffedCount,
                        bottomToolbar = bottomToolbar,
                        proxyStatus = uiState.proxyStatus,
                        toolbarColor = statusBarColor,
                        isLightToolbar = isLightToolbar,
                        isMenuVisible = uiState.isMenuVisible,
                        onHomeClick = onHomeClick,
                        onGetBackHistory = onGetBackHistory,
                        onNavigateHistory = onNavigateHistory,
                        onAddressClick = onOpenAddressBar,
                        onSiteInfoClick = { showSiteInfoDialog = true },
                        onReloadOrStopClick = onReloadOrStopClick,
                        onSnifferClick = onOpenSniffer,
                        onTabsClick = onTabsClick,
                        onSwitchTabByOffset = onSwitchTabByOffset,
                        onNewTabQuick = onNewTabClick,
                        onNewIncognitoTabQuick = onNewIncognitoTabClick,
                        onCloseTabQuick = onCloseTabClick,
                        onMoreClick = onOpenMenu,
                        modifier = barModifier,
                    )
                }
            }

            if (uiState.customView == null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .windowInsetsTopHeight(WindowInsets.statusBars)
                        .background(statusBarColor),
                )
                if (bottomToolbar) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .windowInsetsBottomHeight(WindowInsets.navigationBars)
                            .background(statusBarColor),
                    )
                }
            }

            ChromeMoreMenuOverlay(
                expanded = uiState.isMenuVisible && !uiState.isAddressBarEditing && uiState.customView == null,
                bottomToolbar = bottomToolbar,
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
                onFindInPage = onOpenFindInPage,
                onAddToHomeScreen = onAddToHomeScreen,
                onPrintPage = onPrintPage,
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
                bottomToolbar = bottomToolbar,
                isFromNewTab = uiState.tab.isNewTab,
                isIncognito = uiState.tab.isIncognito,
                ntpSearchBoxTopPx = ntpSearchBoxTopPx,
                currentTitle = uiState.tab.title,
                currentUrl = uiState.tab.url,
                clipboardUrl = clipboardUrl,
                suggestions = uiState.suggestions,
                searchEngines = uiState.searchEngines,
                activeSearchEngine = uiState.activeSearchEngine,
                onQueryChanged = onQueryChanged,
                onDeleteHistorySuggestion = onDeleteHistorySuggestion,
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
            isIncognito = uiState.tab.isIncognito,
            securityState = uiState.tab.securityState,
            sslErrorMessage = uiState.tab.sslErrorMessage,
            blockedCount = uiState.tab.blockedCount,
            isSiteAdBlockEnabled = uiState.isSiteAdBlockEnabled,
            isDesktopMode = uiState.tab.isDesktopMode,
            siteSetting = uiState.currentSiteSetting,
            onToggleSiteAdBlock = onToggleSiteAdBlock,
            onToggleDesktopMode = onToggleDesktopMode,
            onUpdatePermission = onUpdateSitePermission,
            onOpenSiteSettings = onOpenSiteSettings,
            onDismiss = { showSiteInfoDialog = false },
        )
    }
}
