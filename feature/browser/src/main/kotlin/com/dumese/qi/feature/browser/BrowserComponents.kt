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
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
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
import com.dumese.qi.core.designsystem.theme.qiCardContainer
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
    onShortcutClick: (String) -> Unit = {},
    onShortcutNewTab: (String) -> Unit = {},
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
        val topBias = maxHeight * 0.19f
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(modifier = Modifier.height(topBias))
            if (isIncognito) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .background(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VisibilityOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(30.dp),
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.browser_incognito_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(16.dp))
                Surface(
                    shape = QiShapes.GroupOuter,
                    color = MaterialTheme.qiCardContainer,
                    modifier = Modifier
                        .widthIn(max = 440.dp)
                        .fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.browser_incognito_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                    )
                }
                Spacer(modifier = Modifier.height(28.dp))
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
            if (!isIncognito && topSites.isNotEmpty()) {
                Spacer(modifier = Modifier.height(28.dp))
                Column(
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    topSites.chunked(4).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            rowItems.forEach { site ->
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
                                        QiSiteAvatar(
                                            url = site.url,
                                            style = QiSiteAvatarStyle.TopSite,
                                        )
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
                                        minWidth = 176.dp,
                                    ) {
                                        ChromePopupMenuItem(
                                            text = stringResource(R.string.browser_open_in_new_tab),
                                            leadingIcon = Icons.Rounded.Add,
                                            onClick = {
                                                menuExpanded = false
                                                onShortcutNewTab(site.url)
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
    onNewTabQuick: () -> Unit,
    onNewIncognitoTabQuick: () -> Unit,
    onCloseTabQuick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
    proxyStatus: ProxyStatus = ProxyStatus(),
) {
    var showBackHistory by remember { mutableStateOf(false) }
    var backHistoryItems by remember { mutableStateOf<List<BackHistoryItem>>(emptyList()) }
    var showTabsQuickMenu by remember { mutableStateOf(false) }
    val density = LocalDensity.current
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
                                            pillOffsetX.animateTo(0f, tween(160, easing = FastOutSlowInEasing))
                                        }
                                    },
                                    onDragCancel = {
                                        scope.launch {
                                            pillOffsetX.animateTo(0f, tween(160, easing = FastOutSlowInEasing))
                                        }
                                    },
                                ) { change, dragAmount ->
                                    dragSumX += dragAmount.x
                                    dragSumY += dragAmount.y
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
                                .padding(start = 6.dp, end = 2.dp),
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
                                        .padding(start = 6.dp)
                                        .size(7.dp)
                                        .background(dotColor, CircleShape),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onSiteInfoClick),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (tab.isIncognito) {
                                    Icon(
                                        imageVector = Icons.Rounded.VisibilityOff,
                                        contentDescription = stringResource(R.string.browser_incognito_title),
                                        tint = subtleContentColor,
                                        modifier = Modifier.size(16.dp),
                                    )
                                } else {
                                    SecurityIcon(
                                        securityState = tab.securityState,
                                        isLightToolbar = isLightToolbar,
                                        defaultTint = subtleContentColor,
                                    )
                                }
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
                                modifier = Modifier.size(34.dp),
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
                                    color = contentColor,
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
                                color = contentColor,
                            )
                        }
                    }
                    ChromePopupMenu(
                        expanded = showTabsQuickMenu,
                        onDismissRequest = { showTabsQuickMenu = false },
                        minWidth = 210.dp,
                    ) {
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
                    }
                }

                Box(contentAlignment = Alignment.Center) {
                    val moreHighlight = if (isMenuVisible) {
                        if (isLightToolbar) Color.Black.copy(alpha = 0.09f)
                        else Color.White.copy(alpha = 0.18f)
                    } else {
                        Color.Transparent
                    }
                    IconButton(
                        onClick = onMoreClick,
                        modifier = Modifier
                            .size(44.dp)
                            .background(moreHighlight, CircleShape),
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
        SecurityState.Secure -> Icon(
            imageVector = Icons.Rounded.Lock,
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
