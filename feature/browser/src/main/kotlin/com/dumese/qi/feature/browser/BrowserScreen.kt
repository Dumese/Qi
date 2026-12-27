package com.dumese.qi.feature.browser

import android.app.Activity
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
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.dumese.qi.core.designsystem.theme.isQiDarkAppearance
import com.dumese.qi.core.designsystem.theme.qiBrowserBarDefault
import com.dumese.qi.core.ui.component.QiSnackbarHost
import kotlin.math.abs
import androidx.core.view.WindowCompat
import com.dumese.qi.core.browser.BackHistoryItem
import com.dumese.qi.core.model.PermissionPolicy
import com.dumese.qi.core.model.ProxyDomainPolicy
import com.dumese.qi.core.model.ProxyRuntimeState
import com.dumese.qi.core.model.SearchEngine
import kotlin.math.roundToInt
import kotlinx.coroutines.launch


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
    onSelectOpenTab: (String) -> Unit = {},
    onSubmitInput: (String) -> Unit,
    onCopyUrl: () -> Unit,
    onShareUrl: () -> Unit,
    onShortcutClick: (String) -> Unit = {},
    onShortcutNewTab: (String) -> Unit = {},
    onPinShortcut: (title: String, url: String) -> Unit = { _, _ -> },
    onUnpinShortcut: (String) -> Unit = {},
    onAddShortcutClick: () -> Unit = {},
    onRemoveShortcut: (String) -> Unit = {},
    onToggleIncognitoCookies: (Boolean) -> Unit = {},
    onProceedUnsafeSsl: () -> Unit = {},
    onAllowBlockedHost: (String) -> Unit = {},
    onUpdateSiteProxyPolicy: (ProxyDomainPolicy?) -> Unit = {},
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
    onSwitchToOtherSection: () -> Unit = {},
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
    onCloseAllIncognitoClick: () -> Unit = {},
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

    val motionScheme = MaterialTheme.motionScheme
    val haptics = LocalHapticFeedback.current
    val uiScope = rememberCoroutineScope()

    LaunchedEffect(forceShowToolbar, uiState.tab.id) {
        if (forceShowToolbar && toolbarOffsetPx != 0f) {
            toolbarSnapAnim.snapTo(toolbarOffsetPx)
            toolbarSnapAnim.animateTo(
                targetValue = 0f,
                animationSpec = motionScheme.fastSpatialSpec(),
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
                animationSpec = motionScheme.fastSpatialSpec(),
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
    // 无痕模式始终锁定固定炭灰工具栏，普通深色模式忽略浅色网页主题色
    val allowPageThemeColor = !uiState.tab.isIncognito &&
        pageThemeColor != null &&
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
    val pullDistanceAnim = remember { Animatable(0f) }

    val snackbarBottomPad = when {
        uiState.isAddressBarEditing -> 12.dp
        bottomToolbar -> 64.dp
        else -> 16.dp
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            QiSnackbarHost(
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
                            incognitoBlockThirdPartyCookies = uiState.incognitoBlockThirdPartyCookies,
                            incognitoSecureFlag = uiState.incognitoSecureFlag,
                            onToggleIncognitoCookies = onToggleIncognitoCookies,
                            onShortcutClick = onShortcutClick,
                            onShortcutNewTab = onShortcutNewTab,
                            onPinShortcut = onPinShortcut,
                            onUnpinShortcut = onUnpinShortcut,
                            onAddShortcutClick = onAddShortcutClick,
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
                            onProceedUnsafe = onProceedUnsafeSsl,
                        )
                    }
                    uiState.tab.loadErrorUrl != null -> {
                        LoadErrorPage(
                            url = uiState.tab.loadErrorUrl.orEmpty(),
                            reason = uiState.tab.loadErrorMessage.orEmpty(),
                            showCheckProxy = uiState.proxyStatus.runtimeState == ProxyRuntimeState.Running ||
                                uiState.proxyStatus.runtimeState == ProxyRuntimeState.Error,
                            onReload = onRefreshPage,
                            onGoBack = onBackClick,
                            onOpenProxy = onOpenProxy,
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
                                    var crossedThreshold = false
                                    awaitPointerEventScope {
                                        while (true) {
                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                            val change = event.changes.firstOrNull() ?: continue
                                            if (event.changes.size > 1) {
                                                tracking = false
                                                crossedThreshold = false
                                                uiScope.launch {
                                                    pullDistanceAnim.animateTo(0f, motionScheme.fastSpatialSpec())
                                                }
                                                continue
                                            }
                                            if (change.pressed && !tracking) {
                                                if (webView.scrollY == 0 && !uiState.isMenuVisible && !uiState.isAddressBarEditing) {
                                                    tracking = true
                                                    crossedThreshold = false
                                                    startY = change.position.y
                                                    startX = change.position.x
                                                }
                                            } else if (change.pressed && tracking) {
                                                val dy = change.position.y - startY
                                                val dx = change.position.x - startX
                                                if (webView.scrollY > 0 || dy < -12f || abs(dx) > abs(dy) * 1.15f && pullDistanceAnim.value == 0f) {
                                                    tracking = false
                                                    crossedThreshold = false
                                                    uiScope.launch {
                                                        pullDistanceAnim.animateTo(0f, motionScheme.fastSpatialSpec())
                                                    }
                                                } else if (dy > 24f) {
                                                    val nextDist = ((dy - 24f) * 0.55f).coerceIn(0f, pullTriggerPx * 1.4f)
                                                    if (!crossedThreshold && nextDist >= pullTriggerPx) {
                                                        crossedThreshold = true
                                                        haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                                    } else if (crossedThreshold && nextDist < pullTriggerPx * 0.85f) {
                                                        crossedThreshold = false
                                                    }
                                                    uiScope.launch { pullDistanceAnim.snapTo(nextDist) }
                                                }
                                            } else if (!change.pressed && tracking) {
                                                if (pullDistanceAnim.value >= pullTriggerPx) {
                                                    onRefreshPage()
                                                }
                                                tracking = false
                                                crossedThreshold = false
                                                uiScope.launch {
                                                    pullDistanceAnim.animateTo(0f, motionScheme.fastSpatialSpec())
                                                }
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

                            val currentPullDistance = pullDistanceAnim.value
                            if (currentPullDistance > 4f) {
                                val effectiveTop = if (reserveTop && toolbarHeightPx > 0f) {
                                    toolbarHeightPx
                                } else {
                                    0f
                                }
                                val progress = (currentPullDistance / pullTriggerPx).coerceIn(0f, 1f)
                                val bubbleScale = (0.72f + 0.28f * progress).coerceIn(0.72f, 1.06f)
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shadowElevation = 4.dp,
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .offset {
                                            IntOffset(
                                                x = 0,
                                                y = (effectiveTop + currentPullDistance - 20.dp.toPx()).roundToInt(),
                                            )
                                        }
                                        .graphicsLayer {
                                            scaleX = bubbleScale
                                            scaleY = bubbleScale
                                            alpha = (progress * 1.4f).coerceIn(0f, 1f)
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
                        isIncognito = uiState.tab.isIncognito,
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
                        hasOtherSectionTabs = uiState.hasOtherSectionTabs,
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
                        onSwitchToOtherSection = onSwitchToOtherSection,
                        onNewTabQuick = onNewTabClick,
                        onNewIncognitoTabQuick = onNewIncognitoTabClick,
                        onCloseTabQuick = onCloseTabClick,
                        onCloseAllIncognitoQuick = onCloseAllIncognitoClick,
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
                incognitoTabCount = uiState.incognitoTabCount,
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
                onCloseAllIncognito = onCloseAllIncognitoClick,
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
                onSelectOpenTab = onSelectOpenTab,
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
            blockedRequests = uiState.blockedRequests,
            isSiteAdBlockEnabled = uiState.isSiteAdBlockEnabled,
            isDesktopMode = uiState.tab.isDesktopMode,
            siteSetting = uiState.currentSiteSetting,
            currentProxyPolicy = uiState.currentSiteProxyPolicy,
            showProxyRouting = uiState.proxyStatus.coreAvailable,
            onToggleSiteAdBlock = onToggleSiteAdBlock,
            onAllowBlockedHost = onAllowBlockedHost,
            onToggleDesktopMode = onToggleDesktopMode,
            onUpdateProxyPolicy = onUpdateSiteProxyPolicy,
            onUpdatePermission = onUpdateSitePermission,
            onOpenSiteSettings = onOpenSiteSettings,
            onDismiss = { showSiteInfoDialog = false },
        )
    }
}
