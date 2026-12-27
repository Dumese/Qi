package com.dumese.qi.feature.browser

import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.dumese.qi.core.browser.BackHistoryItem
import com.dumese.qi.core.browser.FindInPageState
import com.dumese.qi.core.browser.SecurityState
import com.dumese.qi.core.browser.TabState
import com.dumese.qi.core.common.url.UrlResolver
import com.dumese.qi.core.designsystem.component.QiLogo
import com.dumese.qi.core.designsystem.theme.QiShapes
import com.dumese.qi.core.designsystem.theme.isQiDarkAppearance
import com.dumese.qi.core.designsystem.theme.qiBrowserBarDefault
import com.dumese.qi.core.designsystem.theme.qiElevatedOverlay
import com.dumese.qi.core.designsystem.theme.qiPillContainer
import com.dumese.qi.core.designsystem.theme.qiStatusColors
import com.dumese.qi.core.designsystem.theme.tabularNumbers
import com.dumese.qi.core.model.ProxyRuntimeState
import com.dumese.qi.core.proxy.ProxyStatus
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import com.dumese.qi.core.ui.component.QiSiteAvatar
import com.dumese.qi.core.ui.component.QiSiteAvatarStyle
import kotlin.math.abs
import kotlinx.coroutines.launch

@Composable
internal fun WebViewContainer(
    webView: WebView,
    onScrollDelta: (dy: Int, scrollY: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            FrameLayout(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
            }
        },
        update = { container ->
            if (webView.parent !== container) {
                (webView.parent as? ViewGroup)?.removeView(webView)
                container.removeAllViews()
                container.addView(
                    webView,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    ),
                )
            }
            webView.setOnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
                onScrollDelta(scrollY - oldScrollY, scrollY)
            }
        },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun NewTabPage(
    isIncognito: Boolean,
    onSearchClick: () -> Unit,
    modifier: Modifier = Modifier,
    topSites: List<TopSiteShortcut> = emptyList(),
    incognitoBlockThirdPartyCookies: Boolean = true,
    incognitoSecureFlag: Boolean = true,
    onToggleIncognitoCookies: (Boolean) -> Unit = {},
    onShortcutClick: (String) -> Unit = {},
    onShortcutNewTab: (String) -> Unit = {},
    onPinShortcut: (title: String, url: String) -> Unit = { _, _ -> },
    onUnpinShortcut: (String) -> Unit = {},
    onAddShortcutClick: () -> Unit = {},
    onRemoveShortcut: (String) -> Unit = {},
    onSearchBoxPositioned: (topPx: Float) -> Unit = {},
) {
    val darkAppearance = isQiDarkAppearance()
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        // 构图重心上移至屏幕高度约 19%，而非机械居中
        val topBias = maxHeight * if (isIncognito) 0.12f else 0.19f
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(modifier = Modifier.height(topBias))
            if (isIncognito) {
                IncognitoHeaderHero()
                Spacer(modifier = Modifier.height(22.dp))
            } else {
                QiLogo(
                    size = 56.dp,
                    contentDescription = "Qi",
                )
                Spacer(modifier = Modifier.height(28.dp))
            }
            Surface(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .height(52.dp)
                    .onGloballyPositioned { coords ->
                        val top = coords.boundsInRoot().top
                        if (top > 0f) onSearchBoxPositioned(top)
                    }
                    .clip(QiShapes.Pill)
                    .clickable(onClick = onSearchClick),
                shape = QiShapes.Pill,
                color = MaterialTheme.qiPillContainer,
                border = if (darkAppearance) {
                    null
                } else {
                    androidx.compose.foundation.BorderStroke(
                        0.5.dp,
                        MaterialTheme.colorScheme.outlineVariant,
                    )
                },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.browser_address_hint),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (isIncognito) {
                Spacer(modifier = Modifier.height(22.dp))
                IncognitoNtpDetails(
                    blockThirdPartyCookies = incognitoBlockThirdPartyCookies,
                    incognitoSecureFlag = incognitoSecureFlag,
                    onToggleThirdPartyCookies = onToggleIncognitoCookies,
                )
            } else {
                Spacer(modifier = Modifier.height(28.dp))
                val tiles: List<TopSiteShortcut?> = if (topSites.size < 8) {
                    topSites + listOf(null)
                } else {
                    topSites
                }
                Column(
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    tiles.chunked(4).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            rowItems.forEach { site ->
                                if (site == null) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(QiShapes.Tile)
                                            .clickable(onClick = onAddShortcutClick)
                                            .padding(vertical = 8.dp, horizontal = 4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(48.dp)
                                                .background(
                                                    color = MaterialTheme.qiPillContainer,
                                                    shape = CircleShape,
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Add,
                                                contentDescription = stringResource(R.string.browser_add_shortcut),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = stringResource(R.string.browser_add_shortcut),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                } else {
                                    var menuExpanded by remember(site.host) { mutableStateOf(false) }
                                    Box(
                                        modifier = Modifier.weight(1f),
                                        contentAlignment = Alignment.TopCenter,
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(QiShapes.Tile)
                                                .combinedClickable(
                                                    onClick = { onShortcutClick(site.url) },
                                                    onLongClick = { menuExpanded = true },
                                                )
                                                .padding(vertical = 8.dp, horizontal = 4.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            Box {
                                                QiSiteAvatar(
                                                    url = site.url,
                                                    style = QiSiteAvatarStyle.TopSite,
                                                )
                                                if (site.isPinned) {
                                                    Box(
                                                        modifier = Modifier
                                                            .align(Alignment.BottomEnd)
                                                            .size(16.dp)
                                                            .background(
                                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                                shape = CircleShape,
                                                            ),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.PushPin,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                            modifier = Modifier.size(10.dp),
                                                        )
                                                    }
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = site.title.ifBlank { site.host },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.Center,
                                            )
                                        }
                                        ChromePopupMenu(
                                            expanded = menuExpanded,
                                            onDismissRequest = { menuExpanded = false },
                                            minWidth = 192.dp,
                                        ) {
                                            ChromePopupMenuItem(
                                                text = stringResource(R.string.browser_open_in_background_tab),
                                                leadingIcon = Icons.Rounded.Add,
                                                onClick = {
                                                    menuExpanded = false
                                                    onShortcutNewTab(site.url)
                                                },
                                            )
                                            ChromePopupMenuItem(
                                                text = stringResource(
                                                    if (site.isPinned) R.string.browser_unpin_shortcut
                                                    else R.string.browser_pin_shortcut,
                                                ),
                                                leadingIcon = Icons.Rounded.PushPin,
                                                onClick = {
                                                    menuExpanded = false
                                                    if (site.isPinned) onUnpinShortcut(site.host)
                                                    else onPinShortcut(site.title, site.url)
                                                },
                                            )
                                            ChromePopupMenuItem(
                                                text = stringResource(R.string.browser_remove),
                                                leadingIcon = Icons.Rounded.Delete,
                                                tint = MaterialTheme.colorScheme.error,
                                                onClick = {
                                                    menuExpanded = false
                                                    onRemoveShortcut(site.host)
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                            repeat(4 - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(72.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BrowserToolbar(
    tab: TabState,
    tabCount: Int,
    hasOtherSectionTabs: Boolean = false,
    sniffedCount: Int,
    bottomToolbar: Boolean,
    toolbarColor: Color,
    isLightToolbar: Boolean,
    isMenuVisible: Boolean,
    onHomeClick: () -> Unit,
    onGetBackHistory: () -> List<BackHistoryItem>,
    onNavigateHistory: (Int) -> Unit,
    onAddressClick: () -> Unit,
    onSiteInfoClick: () -> Unit,
    onReloadOrStopClick: () -> Unit,
    onSnifferClick: () -> Unit,
    onTabsClick: () -> Unit,
    onSwitchTabByOffset: (Int) -> Boolean,
    onSwitchToOtherSection: () -> Unit = {},
    onNewTabQuick: () -> Unit,
    onNewIncognitoTabQuick: () -> Unit,
    onCloseTabQuick: () -> Unit,
    onCloseAllIncognitoQuick: () -> Unit = {},
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
    proxyStatus: ProxyStatus = ProxyStatus(),
) {
    var showBackHistory by remember { mutableStateOf(false) }
    var backHistoryItems by remember { mutableStateOf<List<BackHistoryItem>>(emptyList()) }
    var showTabsQuickMenu by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val motionScheme = MaterialTheme.motionScheme
    val scope = rememberCoroutineScope()
    val pillOffsetX = remember { Animatable(0f) }
    val swipeTabThresholdPx = with(density) { 56.dp.toPx() }
    val swipeTabsThresholdPx = with(density) { 48.dp.toPx() }

    val darkAppearance = isQiDarkAppearance()
    // 浅色工具栏在深色主题下仍必须使用深色前景色，防止落入深色 onSurface 造成白底白字
    val contentColor = when {
        !isLightToolbar -> Color.White
        darkAppearance -> Color(0xFF1F242D)
        else -> MaterialTheme.colorScheme.onSurface
    }
    val subtleContentColor = when {
        !isLightToolbar -> Color.White.copy(alpha = 0.85f)
        darkAppearance -> Color(0xFF5F6673)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val isDefaultBar = toolbarColor == MaterialTheme.qiBrowserBarDefault
    val pillColor = when {
        tab.isNewTab || isDefaultBar -> MaterialTheme.qiPillContainer
        isLightToolbar -> Color.Black.copy(alpha = 0.07f)
        else -> Color.White.copy(alpha = 0.16f)
    }

    val progressBarSlot: @Composable () -> Unit = {
        val displayProgress = remember { Animatable(0f) }
        val progressAlpha = remember { Animatable(0f) }
        LaunchedEffect(tab.isLoading, tab.progress) {
            if (tab.isLoading) {
                if (progressAlpha.value < 1f) {
                    progressAlpha.snapTo(1f)
                }
                displayProgress.animateTo(
                    targetValue = (tab.progress.coerceIn(0, 100)) / 100f,
                    animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing),
                )
            } else if (progressAlpha.value > 0f) {
                displayProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 110, easing = FastOutSlowInEasing),
                )
                progressAlpha.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 180, easing = LinearEasing),
                )
                displayProgress.snapTo(0f)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp),
        ) {
            if (isLightToolbar && !tab.isNewTab) {
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                )
            }
            if (progressAlpha.value > 0.01f) {
                LinearProgressIndicator(
                    progress = { displayProgress.value },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = progressAlpha.value },
                    color = if (isLightToolbar) MaterialTheme.colorScheme.primary else Color.White,
                    trackColor = pillColor,
                )
            }
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = toolbarColor,
    ) {
        Column {
            if (bottomToolbar) {
                progressBarSlot()
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (tab.isNewTab) {
                    if (tab.isIncognito) {
                        Surface(
                            shape = QiShapes.Pill,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.padding(start = 10.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VisibilityOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = stringResource(R.string.browser_incognito_title),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                } else {
                    Box(contentAlignment = Alignment.Center) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .combinedClickable(
                                    enabled = !tab.isNewTab,
                                    onClick = onHomeClick,
                                    onLongClick = {
                                        backHistoryItems = onGetBackHistory()
                                        if (backHistoryItems.isNotEmpty()) {
                                            showBackHistory = true
                                        }
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Home,
                                contentDescription = stringResource(R.string.browser_home),
                                tint = contentColor,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        ChromePopupMenu(
                            expanded = showBackHistory,
                            onDismissRequest = { showBackHistory = false },
                            minWidth = 220.dp,
                        ) {
                            backHistoryItems.forEach { item ->
                                ChromePopupMenuItem(
                                    text = item.title,
                                    onClick = {
                                        showBackHistory = false
                                        onNavigateHistory(item.indexOffset)
                                    },
                                )
                            }
                        }
                    }

                    // 地址胶囊支持水平滑动切换相邻标签、竖滑打开标签切换器
                    var dragSumX by remember { mutableFloatStateOf(0f) }
                    var dragSumY by remember { mutableFloatStateOf(0f) }
                    var dragHapticFired by remember { mutableStateOf(false) }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .graphicsLayer { translationX = pillOffsetX.value }
                            .pointerInput(bottomToolbar, tabCount) {
                                detectDragGestures(
                                    onDragStart = {
                                        dragSumX = 0f
                                        dragSumY = 0f
                                        dragHapticFired = false
                                    },
                                    onDragEnd = {
                                        val isVertical = abs(dragSumY) > abs(dragSumX) * 1.2f
                                        val openTabsSwipe = if (bottomToolbar) {
                                            dragSumY < -swipeTabsThresholdPx
                                        } else {
                                            dragSumY > swipeTabsThresholdPx
                                        }
                                        if (isVertical && openTabsSwipe) {
                                            onTabsClick()
                                        } else if (abs(dragSumX) >= swipeTabThresholdPx) {
                                            // 左滑看下一个标签，右滑看上一个标签
                                            val offset = if (dragSumX < 0f) 1 else -1
                                            onSwitchTabByOffset(offset)
                                        }
                                        scope.launch {
                                            pillOffsetX.animateTo(0f, motionScheme.fastSpatialSpec())
                                        }
                                    },
                                    onDragCancel = {
                                        scope.launch {
                                            pillOffsetX.animateTo(0f, motionScheme.fastSpatialSpec())
                                        }
                                    },
                                ) { change, dragAmount ->
                                    dragSumX += dragAmount.x
                                    dragSumY += dragAmount.y
                                    val isVertical = abs(dragSumY) > abs(dragSumX) * 1.2f
                                    val crossedVertical = isVertical && if (bottomToolbar) {
                                        dragSumY <= -swipeTabsThresholdPx
                                    } else {
                                        dragSumY >= swipeTabsThresholdPx
                                    }
                                    val crossedHorizontal = !isVertical && tabCount > 1 && abs(dragSumX) >= swipeTabThresholdPx
                                    if (!dragHapticFired && (crossedVertical || crossedHorizontal)) {
                                        dragHapticFired = true
                                        haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                    }
                                    if (abs(dragSumX) > abs(dragSumY) && tabCount > 1) {
                                        change.consume()
                                        val clamped = (dragSumX * 0.45f).coerceIn(-swipeTabThresholdPx, swipeTabThresholdPx)
                                        scope.launch { pillOffsetX.snapTo(clamped) }
                                    }
                                }
                            }
                            .clip(CircleShape)
                            .clickable(onClick = onAddressClick),
                        shape = CircleShape,
                        color = pillColor,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (proxyStatus.runtimeState != ProxyRuntimeState.Stopped) {
                                val dotColor = when (proxyStatus.runtimeState) {
                                    ProxyRuntimeState.Running -> MaterialTheme.qiStatusColors.success
                                    ProxyRuntimeState.Starting -> MaterialTheme.qiStatusColors.warning
                                    ProxyRuntimeState.Error -> MaterialTheme.colorScheme.error
                                    ProxyRuntimeState.Stopped -> MaterialTheme.colorScheme.outline
                                }
                                Box(
                                    modifier = Modifier
                                        .padding(start = 8.dp)
                                        .size(7.dp)
                                        .background(dotColor, CircleShape),
                                )
                            }
                            if (tab.isIncognito) {
                                Box(
                                    modifier = Modifier
                                        .padding(start = 6.dp)
                                        .size(24.dp)
                                        .background(
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            shape = CircleShape,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.VisibilityOff,
                                        contentDescription = stringResource(R.string.browser_incognito_title),
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onSiteInfoClick),
                                contentAlignment = Alignment.Center,
                            ) {
                                // 无痕模式下同样保留安全连接 / Tune 图标，无痕徽章独立前置避免掩盖证书风险
                                SecurityIcon(
                                    securityState = tab.securityState,
                                    isLightToolbar = isLightToolbar,
                                    defaultTint = subtleContentColor,
                                )
                            }
                            if (tab.isLocationSpoofed && !tab.isNewTab) {
                                Icon(
                                    imageVector = Icons.Rounded.LocationOn,
                                    contentDescription = stringResource(R.string.browser_location),
                                    tint = if (isLightToolbar) MaterialTheme.colorScheme.primary else Color.White,
                                    modifier = Modifier.size(15.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                            val displayText = when {
                                !tab.isLoading && tab.url.isNotBlank() -> UrlResolver.extractHost(tab.url)
                                tab.title.isNotBlank() -> tab.title
                                else -> UrlResolver.extractHost(tab.url)
                            }
                            Text(
                                text = displayText,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = contentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = onReloadOrStopClick,
                                modifier = Modifier.size(38.dp),
                            ) {
                                Icon(
                                    imageVector = if (tab.isLoading) Icons.Rounded.Close else Icons.Rounded.Refresh,
                                    contentDescription = stringResource(
                                        if (tab.isLoading) R.string.browser_stop else R.string.browser_reload,
                                    ),
                                    modifier = Modifier.size(18.dp),
                                    tint = subtleContentColor,
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = sniffedCount > 0 && !tab.isNewTab,
                    enter = scaleIn(tween(180)) + fadeIn(tween(150)),
                    exit = scaleOut(tween(140)) + fadeOut(tween(120)),
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onSnifferClick),
                        contentAlignment = Alignment.Center,
                    ) {
                        val usePrimaryAccent = isDefaultBar || isLightToolbar
                        Icon(
                            imageVector = Icons.Rounded.Movie,
                            contentDescription = stringResource(R.string.browser_sniffer),
                            tint = if (usePrimaryAccent) MaterialTheme.colorScheme.primary else Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                        Surface(
                            shape = QiShapes.Favicon,
                            color = if (usePrimaryAccent) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                Color.White
                            },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 3.dp, end = 1.dp),
                        ) {
                            Text(
                                text = if (sniffedCount > 99) "99+" else sniffedCount.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = if (usePrimaryAccent) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    toolbarColor
                                },
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                    }
                }

                Box(contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .combinedClickable(
                                onClick = onTabsClick,
                                onLongClick = { showTabsQuickMenu = true },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .border(
                                    width = 1.8.dp,
                                    color = if (tab.isIncognito) MaterialTheme.colorScheme.primary else contentColor,
                                    shape = QiShapes.Favicon,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = tabCount.coerceAtMost(99).toString(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = if (tab.isIncognito) MaterialTheme.colorScheme.primary else contentColor,
                            )
                        }
                    }
                    ChromePopupMenu(
                        expanded = showTabsQuickMenu,
                        onDismissRequest = { showTabsQuickMenu = false },
                        minWidth = 224.dp,
                    ) {
                        if (hasOtherSectionTabs) {
                            ChromePopupMenuItem(
                                text = stringResource(
                                    if (tab.isIncognito) R.string.browser_switch_to_normal_tabs
                                    else R.string.browser_switch_to_incognito_tabs,
                                ),
                                leadingIcon = Icons.Rounded.SwapHoriz,
                                onClick = {
                                    showTabsQuickMenu = false
                                    onSwitchToOtherSection()
                                },
                            )
                        }
                        ChromePopupMenuItem(
                            text = stringResource(R.string.browser_new_tab),
                            leadingIcon = Icons.Rounded.Add,
                            onClick = {
                                showTabsQuickMenu = false
                                onNewTabQuick()
                            },
                        )
                        ChromePopupMenuItem(
                            text = stringResource(R.string.browser_new_incognito_tab),
                            leadingIcon = Icons.Rounded.VisibilityOff,
                            onClick = {
                                showTabsQuickMenu = false
                                onNewIncognitoTabQuick()
                            },
                        )
                        ChromePopupMenuItem(
                            text = stringResource(R.string.browser_close_tab),
                            leadingIcon = Icons.Rounded.Close,
                            onClick = {
                                showTabsQuickMenu = false
                                onCloseTabQuick()
                            },
                        )
                        if (tab.isIncognito) {
                            ChromePopupMenuItem(
                                text = stringResource(R.string.browser_close_all_incognito),
                                leadingIcon = Icons.Rounded.Delete,
                                tint = MaterialTheme.colorScheme.error,
                                onClick = {
                                    showTabsQuickMenu = false
                                    onCloseAllIncognitoQuick()
                                },
                            )
                        }
                    }
                }

                Box(contentAlignment = Alignment.Center) {
                    // 菜单展开时不再保留按钮圆底，避免从菜单右上圆角后方露出残影
                    IconButton(
                        onClick = onMoreClick,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.browser_more),
                            tint = contentColor,
                        )
                    }
                }
            }

            if (!bottomToolbar) {
                progressBarSlot()
            }
        }
    }
}

/**
 * Chrome 风格页内查找栏：替换主工具栏展示关键词输入、命中计数与上下跳转按钮。
 */
@Composable
internal fun FindInPageBar(
    state: FindInPageState,
    isIncognito: Boolean = false,
    onQueryChange: (String) -> Unit,
    onFindPrev: () -> Unit,
    onFindNext: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.qiElevatedOverlay,
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(horizontal = 8.dp)
                    .size(20.dp),
            )
            Box(modifier = Modifier.weight(1f)) {
                if (state.query.isEmpty()) {
                    Text(
                        text = stringResource(R.string.browser_find_hint),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IncognitoImeScope(isIncognito = isIncognito) {
                    BasicTextField(
                        value = state.query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onFindNext() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester),
                    )
                }
            }
            if (state.query.isNotEmpty()) {
                val countText = if (state.numberOfMatches > 0) {
                    "${state.activeMatchOrdinal + 1}/${state.numberOfMatches}"
                } else {
                    "0/0"
                }
                Text(
                    text = countText,
                    style = MaterialTheme.typography.labelMedium.tabularNumbers(),
                    color = if (state.numberOfMatches > 0) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }
            IconButton(
                onClick = onFindPrev,
                enabled = state.numberOfMatches > 0,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = stringResource(R.string.browser_find_prev),
                )
            }
            IconButton(
                onClick = onFindNext,
                enabled = state.numberOfMatches > 0,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.browser_find_next),
                )
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.browser_find_close),
                )
            }
        }
    }
}

@Composable
private fun SecurityIcon(
    securityState: SecurityState,
    isLightToolbar: Boolean,
    defaultTint: Color,
) {
    when (securityState) {
        // 参考 Chrome：正常 HTTPS 使用 Tune 调谐图标提示可点击管理站点设置与广告拦截
        SecurityState.Secure -> Icon(
            imageVector = Icons.Rounded.Tune,
            contentDescription = stringResource(R.string.browser_secure),
            tint = defaultTint,
            modifier = Modifier.size(16.dp),
        )
        SecurityState.Insecure -> Icon(
            imageVector = Icons.Rounded.Info,
            contentDescription = stringResource(R.string.browser_insecure),
            tint = if (isLightToolbar) MaterialTheme.qiStatusColors.warning else Color.White,
            modifier = Modifier.size(16.dp),
        )
        SecurityState.Error -> Icon(
            imageVector = Icons.Rounded.Warning,
            contentDescription = stringResource(R.string.browser_ssl_error_title),
            tint = if (isLightToolbar) MaterialTheme.colorScheme.error else Color.White,
            modifier = Modifier.size(16.dp),
        )
        SecurityState.None -> Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = defaultTint,
            modifier = Modifier.size(16.dp),
        )
    }
}
