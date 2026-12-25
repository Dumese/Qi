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
import android.view.WindowManager
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.dumese.qi.core.ui.motion.LocalTabSwitcherTransition
import com.dumese.qi.core.ui.motion.TabTransitionSpec
import com.dumese.qi.core.ui.motion.captureViewportSnapshotAsync
import com.dumese.qi.core.ui.motion.estimateTabCardRect
import androidx.compose.ui.unit.IntOffset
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
import com.dumese.qi.core.browser.SecurityState
import com.dumese.qi.core.common.url.UrlResolver
import com.dumese.qi.core.designsystem.theme.QiTheme
import com.dumese.qi.core.download.DownloadFileNameResolver
import com.dumese.qi.core.model.SearchEngine
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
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

    // Apply FLAG_SECURE while viewing incognito tabs (when enabled in settings)
    val shouldSecureWindow = uiState.tab.isIncognito && uiState.incognitoSecureFlag
    DisposableEffect(window, shouldSecureWindow) {
        if (window != null && shouldSecureWindow) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            onDispose {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        } else {
            onDispose {}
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
    var pendingExternalApp by remember { mutableStateOf<BrowserRequest.ExternalApp?>(null) }
    var pendingLongPress by remember { mutableStateOf<BrowserRequest.LongPress?>(null) }
    var pendingWebPermission by remember { mutableStateOf<BrowserRequest.WebPermission?>(null) }
    var pendingGeolocation by remember { mutableStateOf<BrowserRequest.Geolocation?>(null) }
    var pendingDownload by remember { mutableStateOf<BrowserRequest.Download?>(null) }
    var activeFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var pendingRuntimePermissionAction by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }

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
        val allGranted = grants.values.isNotEmpty() && grants.values.all { it }
        pendingRuntimePermissionAction?.invoke(allGranted)
        pendingRuntimePermissionAction = null
    }

    val downloadStartedMessage = stringResource(R.string.browser_download_started)
    val downloadViewAction = stringResource(R.string.browser_download_view)

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        // Download proceeds even if notification permission is denied
    }

    LaunchedEffect(viewModel) {
        viewModel.requests.collect { req ->
            when (req) {
                is BrowserRequest.ExternalApp -> pendingExternalApp = req
                is BrowserRequest.LongPress -> pendingLongPress = req
                is BrowserRequest.WebPermission -> pendingWebPermission = req
                is BrowserRequest.Geolocation -> pendingGeolocation = req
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
                    pendingDownload = req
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
            onHomeClick = viewModel::goHome,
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
            onToggleProxy = viewModel::toggleProxyFromMenu,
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
                viewModel.exitApp { activity?.finishAffinity() }
            },
        )

        // External app confirmation dialog
        pendingExternalApp?.let { ext ->
            var alwaysAllow by remember(ext) { mutableStateOf(false) }
            AlertDialog(
                onDismissRequest = { pendingExternalApp = null },
                title = { Text(stringResource(R.string.browser_external_app_title)) },
                text = {
                    Column {
                        Text(stringResource(R.string.browser_external_app_message, ext.appLabel))
                        if (ext.host.isNotBlank()) {
                            androidx.compose.foundation.layout.Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(top = 8.dp),
                            ) {
                                androidx.compose.material3.Checkbox(
                                    checked = alwaysAllow,
                                    onCheckedChange = { alwaysAllow = it },
                                )
                                Text(text = ext.host)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            if (alwaysAllow && ext.host.isNotBlank()) {
                                viewModel.allowExternalAppForHost(ext.host)
                            }
                            pendingExternalApp = null
                            try {
                                context.startActivity(ext.intent)
                            } catch (_: Exception) {
                                // Ignore if app vanished
                            }
                        },
                    ) {
                        Text(stringResource(R.string.browser_allow))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingExternalApp = null }) {
                        Text(stringResource(R.string.browser_cancel))
                    }
                },
            )
        }

        // Chrome 风格底部抽屉：长按链接/图片菜单
        pendingLongPress?.let { lp ->
            val targetUrl = lp.url.ifBlank { lp.imageUrl }
            val hasImage = lp.imageUrl.isNotBlank()
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { pendingLongPress = null },
                sheetState = sheetState,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(bottom = 16.dp),
                ) {
                    Text(
                        text = targetUrl,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                    )
                    SheetActionRow(stringResource(R.string.browser_new_tab)) {
                        pendingLongPress = null
                        viewModel.openUrlInNewTab(targetUrl, isIncognito = lp.isIncognito)
                    }
                    SheetActionRow(stringResource(R.string.browser_new_incognito_tab)) {
                        pendingLongPress = null
                        viewModel.openUrlInNewTab(targetUrl, isIncognito = true)
                    }
                    SheetActionRow(stringResource(R.string.browser_copy)) {
                        pendingLongPress = null
                        copyUrl(targetUrl)
                    }
                    SheetActionRow(stringResource(R.string.browser_share)) {
                        pendingLongPress = null
                        shareUrl(targetUrl, "")
                    }
                    SheetActionRow(stringResource(R.string.browser_download_start)) {
                        pendingLongPress = null
                        val dlUrl = if (hasImage) lp.imageUrl else targetUrl
                        viewModel.enqueueSimpleDownload(dlUrl, lp.isIncognito) {
                            scope.launch {
                                snackbarHostState.showSnackbar(downloadStartedMessage)
                            }
                        }
                    }
                }
            }
        }

        // Web permission confirmation dialog
        pendingWebPermission?.let { perm ->
            val androidPermissions = remember(perm) {
                buildList {
                    if (PermissionRequest.RESOURCE_VIDEO_CAPTURE in perm.resources) {
                        add(Manifest.permission.CAMERA)
                    }
                    if (PermissionRequest.RESOURCE_AUDIO_CAPTURE in perm.resources) {
                        add(Manifest.permission.RECORD_AUDIO)
                    }
                }.distinct()
            }
            val label = remember(perm) {
                perm.resources.joinToString(", ") { res ->
                    when (res) {
                        PermissionRequest.RESOURCE_VIDEO_CAPTURE -> "Camera"
                        PermissionRequest.RESOURCE_AUDIO_CAPTURE -> "Microphone"
                        PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID -> "Protected Media"
                        else -> res
                    }
                }
            }
            AlertDialog(
                onDismissRequest = {
                    perm.request.deny()
                    pendingWebPermission = null
                },
                title = { Text(stringResource(R.string.browser_permission_title)) },
                text = { Text(stringResource(R.string.browser_permission_message, perm.origin, label)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            pendingWebPermission = null
                            val missing = androidPermissions.filter {
                                ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
                            }
                            if (missing.isEmpty()) {
                                perm.request.grant(perm.resources.toTypedArray())
                            } else {
                                pendingRuntimePermissionAction = { granted ->
                                    if (granted) perm.request.grant(perm.resources.toTypedArray())
                                    else perm.request.deny()
                                }
                                runtimePermissionLauncher.launch(missing.toTypedArray())
                            }
                        },
                    ) {
                        Text(stringResource(R.string.browser_allow))
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            perm.request.deny()
                            pendingWebPermission = null
                        },
                    ) {
                        Text(stringResource(R.string.browser_deny))
                    }
                },
            )
        }

        // Geolocation permission confirmation dialog
        pendingGeolocation?.let { geo ->
            AlertDialog(
                onDismissRequest = {
                    geo.callback.invoke(geo.origin, false, false)
                    pendingGeolocation = null
                },
                title = { Text(stringResource(R.string.browser_permission_title)) },
                text = { Text(stringResource(R.string.browser_location_message, geo.origin)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            pendingGeolocation = null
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
                                pendingRuntimePermissionAction = { granted ->
                                    geo.callback.invoke(geo.origin, granted, false)
                                }
                                runtimePermissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION,
                                    ),
                                )
                            }
                        },
                    ) {
                        Text(stringResource(R.string.browser_allow))
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            geo.callback.invoke(geo.origin, false, false)
                            pendingGeolocation = null
                        },
                    ) {
                        Text(stringResource(R.string.browser_deny))
                    }
                },
            )
        }

        // New download dialog
        pendingDownload?.let { dl ->
            var fileName by remember(dl) {
                mutableStateOf(
                    DownloadFileNameResolver.resolve(
                        contentDisposition = dl.contentDisposition,
                        url = dl.url,
                        mimeType = dl.mimeType,
                    ),
                )
            }
            var threadCount by remember(dl) { mutableIntStateOf(uiState.downloadThreads.coerceIn(1, 16)) }
            AlertDialog(
                onDismissRequest = { pendingDownload = null },
                title = { Text(stringResource(R.string.browser_new_download_title)) },
                text = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = fileName,
                            onValueChange = { fileName = it },
                            label = { Text(stringResource(R.string.browser_download_filename)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = stringResource(R.string.browser_download_threads, threadCount),
                            modifier = Modifier.padding(top = 12.dp),
                        )
                        Slider(
                            value = threadCount.toFloat(),
                            onValueChange = { threadCount = it.roundToInt().coerceIn(1, 16) },
                            valueRange = 1f..16f,
                            steps = 14,
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val req = dl
                            val name = fileName
                            val threads = threadCount
                            pendingDownload = null
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.POST_NOTIFICATIONS,
                                ) != PackageManager.PERMISSION_GRANTED
                            ) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            viewModel.startDownload(req, name, threads) {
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
                    ) {
                        Text(stringResource(R.string.browser_download_start))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDownload = null }) {
                        Text(stringResource(R.string.browser_cancel))
                    }
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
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
                                .offset {
                                    IntOffset(0, (toolbarHeightPx - toolbarOffsetPx).roundToInt())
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
        val securityLabel = when (uiState.tab.securityState) {
            SecurityState.Secure -> stringResource(R.string.browser_secure)
            SecurityState.Insecure -> stringResource(R.string.browser_insecure)
            SecurityState.Error -> stringResource(R.string.browser_ssl_error_title)
            SecurityState.None -> ""
        }
        val infoSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSiteInfoDialog = false },
            sheetState = infoSheetState,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 12.dp),
            ) {
                Text(
                    text = UrlResolver.extractHost(uiState.tab.url).ifBlank { uiState.tab.url },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(12.dp))
                if (securityLabel.isNotBlank()) {
                    Text(
                        text = securityLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }
                Text(
                    text = pluralStringResource(R.plurals.browser_blocked_count, uiState.tab.blockedCount, uiState.tab.blockedCount),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun SheetActionRow(
    label: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
