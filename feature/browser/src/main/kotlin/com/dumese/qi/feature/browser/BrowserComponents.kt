package com.dumese.qi.feature.browser

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.withFrameNanos
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.Switch
import androidx.compose.foundation.shape.CircleShape
import com.dumese.qi.core.model.ProxyRuntimeState
import com.dumese.qi.core.model.WebDarkMode
import com.dumese.qi.core.proxy.ProxyStatus
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.dumese.qi.core.browser.BackHistoryItem
import com.dumese.qi.core.browser.CustomViewState
import com.dumese.qi.core.browser.SecurityState
import com.dumese.qi.core.browser.TabState
import com.dumese.qi.core.common.url.UrlResolver
import com.dumese.qi.core.designsystem.component.QiLogo
import com.dumese.qi.core.model.AddressSuggestion
import com.dumese.qi.core.model.SearchEngine
import kotlin.math.roundToInt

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

@Composable
internal fun NewTabPage(
    isIncognito: Boolean,
    onSearchClick: () -> Unit,
    modifier: Modifier = Modifier,
    onSearchBoxPositioned: (topPx: Float) -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (isIncognito) {
            Icon(
                imageVector = Icons.Rounded.VisibilityOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(56.dp),
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.browser_incognito_title),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.browser_incognito_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        } else {
            QiLogo(
                size = 64.dp,
                contentDescription = "Qi",
            )
        }
        Spacer(modifier = Modifier.height(32.dp))
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .onGloballyPositioned { coords ->
                    val top = coords.boundsInRoot().top
                    if (top > 0f) onSearchBoxPositioned(top)
                }
                .clip(RoundedCornerShape(26.dp))
                .clickable(onClick = onSearchClick),
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 2.dp,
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
        Spacer(modifier = Modifier.height(72.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TopToolbar(
    tab: TabState,
    tabCount: Int,
    sniffedCount: Int,
    toolbarColor: Color,
    isLightToolbar: Boolean,
    isMenuVisible: Boolean,
    isBookmarked: Boolean,
    isSiteAdBlockEnabled: Boolean,
    webDarkMode: WebDarkMode,
    onHomeClick: () -> Unit,
    onBackClick: () -> Unit,
    onGetBackHistory: () -> List<BackHistoryItem>,
    onNavigateHistory: (Int) -> Unit,
    onAddressClick: () -> Unit,
    onReloadOrStopClick: () -> Unit,
    onSnifferClick: () -> Unit,
    onTabsClick: () -> Unit,
    onNewTabQuick: () -> Unit,
    onNewIncognitoTabQuick: () -> Unit,
    onCloseTabQuick: () -> Unit,
    onMoreClick: () -> Unit,
    onDismissMenu: () -> Unit,
    onForward: () -> Unit,
    onToggleBookmark: () -> Unit,
    onSiteInfo: () -> Unit,
    onShare: () -> Unit,
    onBookmarks: () -> Unit,
    onHistory: () -> Unit,
    onDownloads: () -> Unit,
    onToggleDesktopMode: () -> Unit,
    onToggleSiteAdBlock: () -> Unit,
    onCycleWebDarkMode: () -> Unit,
    onToggleProxy: () -> Unit,
    onProxy: () -> Unit,
    onLocation: () -> Unit,
    onSettings: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    proxyStatus: ProxyStatus = ProxyStatus(),
) {
    var showBackHistory by remember { mutableStateOf(false) }
    var backHistoryItems by remember { mutableStateOf<List<BackHistoryItem>>(emptyList()) }
    var showTabsQuickMenu by remember { mutableStateOf(false) }

    val contentColor = if (isLightToolbar) MaterialTheme.colorScheme.onSurface else Color.White
    val subtleContentColor = if (isLightToolbar) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        Color.White.copy(alpha = 0.85f)
    }
    val pillColor = when {
        tab.isNewTab -> MaterialTheme.colorScheme.surfaceContainerHighest
        isLightToolbar && toolbarColor == Color.White -> Color(0xFFF1F3F4)
        isLightToolbar -> Color.Black.copy(alpha = 0.08f)
        else -> Color.White.copy(alpha = 0.18f)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = toolbarColor,
    ) {
        Column {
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
                // Chrome-style Home button (long-press shows back history)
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

                // Chrome-style capsule address bar
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(onClick = onAddressClick),
                    shape = RoundedCornerShape(20.dp),
                    color = pillColor,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 12.dp, end = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (proxyStatus.runtimeState != ProxyRuntimeState.Stopped) {
                            val dotColor = when (proxyStatus.runtimeState) {
                                ProxyRuntimeState.Running -> Color(0xFF2E7D32)
                                ProxyRuntimeState.Starting -> Color(0xFFEF6C00)
                                ProxyRuntimeState.Error -> MaterialTheme.colorScheme.error
                                ProxyRuntimeState.Stopped -> MaterialTheme.colorScheme.outline
                            }
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .background(dotColor, CircleShape),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        if (tab.isIncognito) {
                            Icon(
                                imageVector = Icons.Rounded.VisibilityOff,
                                contentDescription = stringResource(R.string.browser_incognito_title),
                                tint = subtleContentColor,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        } else {
                            SecurityIcon(
                                securityState = tab.securityState,
                                tint = if (tab.securityState == SecurityState.Error && isLightToolbar) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    subtleContentColor
                                },
                            )
                            Spacer(modifier = Modifier.width(8.dp))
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
                            style = MaterialTheme.typography.bodyMedium,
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

                // Sniffer resource badge (appears only when resources detected)
                if (sniffedCount > 0 && !tab.isNewTab) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onSnifferClick),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Movie,
                            contentDescription = "Sniffer",
                            tint = if (isLightToolbar) MaterialTheme.colorScheme.primary else Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                        Surface(
                            shape = CircleShape,
                            color = if (isLightToolbar) MaterialTheme.colorScheme.primary else Color.White,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 4.dp, end = 2.dp),
                        ) {
                            Text(
                                text = if (sniffedCount > 99) "99+" else sniffedCount.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (isLightToolbar) MaterialTheme.colorScheme.onPrimary else toolbarColor,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 0.dp),
                            )
                        }
                    }
                }

                // Tab count square button with long-press quick menu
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
                                    shape = RoundedCornerShape(6.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = tabCount.coerceAtMost(99).toString(),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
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

                // More button (Chrome-style overflow menu overlay renders at root for smooth 120fps physics)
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

            // Chrome 风格进度条：加载结束时先走完 100% 再平滑淡出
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
    }
}

@Composable
private fun SecurityIcon(
    securityState: SecurityState,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    when (securityState) {
        SecurityState.Secure -> Icon(
            imageVector = Icons.Rounded.Lock,
            contentDescription = stringResource(R.string.browser_secure),
            tint = tint,
            modifier = Modifier.size(16.dp),
        )
        SecurityState.Insecure -> Icon(
            imageVector = Icons.Rounded.Info,
            contentDescription = stringResource(R.string.browser_insecure),
            tint = tint,
            modifier = Modifier.size(16.dp),
        )
        SecurityState.Error -> Icon(
            imageVector = Icons.Rounded.Warning,
            contentDescription = stringResource(R.string.browser_ssl_error_title),
            tint = tint,
            modifier = Modifier.size(16.dp),
        )
        SecurityState.None -> Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
internal fun AddressEditOverlay(
    visible: Boolean,
    isFromNewTab: Boolean,
    ntpSearchBoxTopPx: Float?,
    currentUrl: String,
    clipboardUrl: String?,
    suggestions: List<AddressSuggestion>,
    searchEngines: List<SearchEngine> = SearchEngine.BuiltIn,
    activeSearchEngine: SearchEngine,
    onQueryChanged: (String) -> Unit,
    onSelectSearchEngine: (SearchEngine) -> Unit,
    onSubmit: (String) -> Unit,
    onCopyCurrentUrl: () -> Unit,
    onShareCurrentUrl: () -> Unit,
    onDismiss: () -> Unit,
) {
    val glide = remember { Animatable(0f) }
    var isMounted by remember { mutableStateOf(visible) }

    val density = LocalDensity.current
    val statusBarTopPx = WindowInsets.statusBars.getTop(density).toFloat()
    val restingTopBarTopPx = statusBarTopPx + with(density) { 10.dp.toPx() }
    val travelY = if (isFromNewTab && ntpSearchBoxTopPx != null && ntpSearchBoxTopPx > restingTopBarTopPx) {
        ntpSearchBoxTopPx - restingTopBarTopPx
    } else {
        0f
    }

    var fieldValue by remember(currentUrl, visible) {
        mutableStateOf(
            TextFieldValue(
                text = currentUrl,
                selection = TextRange(0, currentUrl.length),
            ),
        )
    }
    var showEngineMenu by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(visible) {
        if (visible) {
            isMounted = true
            // 等待首帧布局完成，确保滑动每一帧都平滑渲染
            withFrameNanos { }
            glide.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
            )
            focusRequester.requestFocus()
        } else if (isMounted) {
            glide.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing),
            )
            isMounted = false
        }
    }

    if (!isMounted && !visible) return

    // 所有逐帧动画值都延迟到 draw/layout 阶段读取，避免整个输入框与建议列表 60/120fps 重组
    val isVisibleNow by androidx.compose.runtime.rememberUpdatedState(visible)
    val suggestionSlideMaxPx = with(density) { (-8.dp).toPx() }
    val startPadRestPx = with(density) { (if (travelY > 0f) 24.dp else 48.dp).toPx() }
    val endPadRestPx = with(density) { (if (travelY > 0f) 24.dp else 92.dp).toPx() }
    val padTargetPx = with(density) { 12.dp.toPx() }
    val pillHeightRestPx = with(density) { (if (travelY > 0f) 52.dp else 40.dp).toPx() }
    val pillHeightTargetPx = with(density) { 44.dp.toPx() }
    val topPadRestPx = with(density) { (if (travelY > 0f) 10.dp else 8.dp).toPx() }
    val topPadTargetPx = with(density) { 10.dp.toPx() }
    val bottomPadPx = with(density) { 10.dp.toPx() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                // 与 Chrome 145 一致：进入瞬间清场为纯底色，退出末段才快速淡出，杜绝双层搜索框与 Logo 重影
                val p = glide.value
                alpha = if (isVisibleNow) (p / 0.06f).coerceIn(0f, 1f) else (p / 0.22f).coerceIn(0f, 1f)
            }
            .background(MaterialTheme.colorScheme.surface)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding(),
        ) {
            // 胶囊内部集成搜索引擎徽标（对齐 Chrome 145），布局阶段插值避免每帧重组
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val inv = 1f - glide.value
                        translationY = if (travelY > 0f) travelY * inv else 0f
                    }
                    .layout { measurable, constraints ->
                        val inv = 1f - glide.value
                        val startPx = (padTargetPx + (startPadRestPx - padTargetPx) * inv).roundToInt()
                        val endPx = (padTargetPx + (endPadRestPx - padTargetPx) * inv).roundToInt()
                        val topPx = (topPadTargetPx + (topPadRestPx - topPadTargetPx) * inv).roundToInt()
                        val heightPx = (pillHeightTargetPx + (pillHeightRestPx - pillHeightTargetPx) * inv).roundToInt()
                        val innerWidth = (constraints.maxWidth - startPx - endPx).coerceAtLeast(0)
                        val placeable = measurable.measure(
                            constraints.copy(
                                minWidth = innerWidth,
                                maxWidth = innerWidth,
                                minHeight = heightPx,
                                maxHeight = heightPx,
                            ),
                        )
                        layout(constraints.maxWidth, heightPx + topPx + bottomPadPx.roundToInt()) {
                            placeable.placeRelative(startPx, topPx)
                        }
                    },
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    shape = RoundedCornerShape(percent = 50),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 6.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .clickable { showEngineMenu = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isFromNewTab) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .graphicsLayer { alpha = 1f - glide.value },
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .graphicsLayer { alpha = if (isFromNewTab) glide.value else 1f }
                                    .background(
                                        color = MaterialTheme.colorScheme.surface,
                                        shape = CircleShape,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = activeSearchEngine.name.take(1),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            ChromePopupMenu(
                                expanded = showEngineMenu,
                                onDismissRequest = { showEngineMenu = false },
                                minWidth = 176.dp,
                            ) {
                                searchEngines.forEach { engine ->
                                    ChromePopupMenuItem(
                                        text = engine.name,
                                        tint = if (engine.id == activeSearchEngine.id) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        onClick = {
                                            showEngineMenu = false
                                            onSelectSearchEngine(engine)
                                        },
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        Box(modifier = Modifier.weight(1f)) {
                            if (fieldValue.text.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.browser_address_hint),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                            BasicTextField(
                                value = fieldValue,
                                onValueChange = {
                                    fieldValue = it
                                    onQueryChanged(it.text)
                                },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(
                                    imeAction = ImeAction.Go,
                                    keyboardType = KeyboardType.Uri,
                                ),
                                keyboardActions = KeyboardActions(
                                    onGo = {
                                        if (fieldValue.text.isNotBlank()) {
                                            onSubmit(fieldValue.text)
                                        }
                                    },
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester),
                            )
                        }
                        if (fieldValue.text.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    fieldValue = TextFieldValue("")
                                    onQueryChanged("")
                                },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.browser_clear),
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // Suggestions & quick actions fade in cleanly once the pill glides near the top
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .graphicsLayer {
                        val cAlpha = ((glide.value - 0.38f) / 0.62f).coerceIn(0f, 1f)
                        alpha = cAlpha
                        translationY = suggestionSlideMaxPx * (1f - cAlpha)
                    }
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Quick actions for current page URL
                if (currentUrl.isNotBlank() && suggestions.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            TextButton(onClick = onCopyCurrentUrl) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.browser_copy))
                            }
                            TextButton(onClick = onShareCurrentUrl) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.browser_share))
                            }
                            TextButton(
                                onClick = {
                                    fieldValue = TextFieldValue(
                                        text = currentUrl,
                                        selection = TextRange(currentUrl.length),
                                    )
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.browser_edit))
                            }
                        }
                    }
                }

                // Clipboard URL suggestion card (matches Chrome 145 rounded suggestion card)
                if (!clipboardUrl.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSubmit(clipboardUrl) },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentPaste,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.browser_clipboard_visit),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = clipboardUrl,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                // Local suggestions (bookmarks & history, grouped rounded cards matching Chrome 145)
                if (suggestions.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 360.dp),
                        ) {
                            items(items = suggestions, key = { it.key }) { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onSubmit(item.url) }
                                        .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = when (item) {
                                            is AddressSuggestion.BookmarkItem -> Icons.Rounded.Bookmark
                                            is AddressSuggestion.HistoryItem -> Icons.Rounded.History
                                        },
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = item.url,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            fieldValue = TextFieldValue(
                                                text = item.url,
                                                selection = TextRange(item.url.length),
                                            )
                                            onQueryChanged(item.url)
                                        },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.NorthWest,
                                            contentDescription = stringResource(R.string.browser_edit),
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val ChromeEmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
private val ChromeEmphasizedAccelerate = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ChromeMoreMenuOverlay(
    expanded: Boolean,
    tab: TabState,
    isBookmarked: Boolean,
    isSiteAdBlockEnabled: Boolean = true,
    webDarkMode: WebDarkMode = WebDarkMode.FollowApp,
    proxyStatus: ProxyStatus = ProxyStatus(),
    onDismiss: () -> Unit,
    onForward: () -> Unit,
    onToggleBookmark: () -> Unit,
    onDownloads: () -> Unit,
    onSiteInfo: () -> Unit,
    onReloadOrStop: () -> Unit,
    onNewTab: () -> Unit,
    onNewIncognitoTab: () -> Unit,
    onHistory: () -> Unit,
    onBookmarks: () -> Unit,
    onShare: () -> Unit,
    onToggleSiteAdBlock: () -> Unit = {},
    onToggleProxy: () -> Unit = {},
    onProxy: () -> Unit,
    onLocation: () -> Unit,
    onToggleDesktopMode: () -> Unit,
    onCycleWebDarkMode: () -> Unit = {},
    onSettings: () -> Unit,
    onExit: () -> Unit = {},
) {
    val visibleState = remember { MutableTransitionState(false) }
    visibleState.targetState = expanded
    if (!visibleState.currentState && !visibleState.targetState) return

    val transition = rememberTransition(visibleState, label = "chrome_more_menu")
    val isEntering = visibleState.targetState

    val containerAlphaState = transition.animateFloat(
        transitionSpec = {
            if (targetState) tween(durationMillis = 55, easing = LinearEasing)
            else tween(durationMillis = 120, delayMillis = 45, easing = LinearEasing)
        },
        label = "menu_alpha",
    ) { if (it) 1f else 0f }

    val scaleXState = transition.animateFloat(
        transitionSpec = {
            if (targetState) tween(durationMillis = 220, easing = ChromeEmphasizedDecelerate)
            else tween(durationMillis = 170, easing = CubicBezierEasing(0.2f, 0f, 0.6f, 1f))
        },
        label = "menu_scale_x",
    ) { if (it) 1f else if (isEntering) 0.44f else 0.56f }

    val scaleYState = transition.animateFloat(
        transitionSpec = {
            if (targetState) tween(durationMillis = 240, easing = ChromeEmphasizedDecelerate)
            else tween(durationMillis = 170, easing = CubicBezierEasing(0.2f, 0f, 0.6f, 1f))
        },
        label = "menu_scale_y",
    ) { if (it) 1f else if (isEntering) 0.22f else 0.48f }

    val density = LocalDensity.current
    val slideOffsetPx = with(density) { (if (isEntering) -8.dp else -14.dp).toPx() }
    val containerOffsetYState = transition.animateFloat(
        transitionSpec = {
            if (targetState) tween(durationMillis = 240, easing = ChromeEmphasizedDecelerate)
            else tween(durationMillis = 170, easing = CubicBezierEasing(0.2f, 0f, 0.6f, 1f))
        },
        label = "menu_offset_y",
    ) { if (it) 0f else slideOffsetPx }

    val itemProgressState = transition.animateFloat(
        transitionSpec = {
            if (targetState) tween(durationMillis = 250, easing = ChromeEmphasizedDecelerate)
            else tween(durationMillis = 120, easing = LinearEasing)
        },
        label = "menu_items_progress",
    ) { if (it) 1f else 0f }
    val itemProgressProvider = remember(itemProgressState) { { itemProgressState.value } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
    ) {
        Surface(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 6.dp, end = 6.dp)
                .width(284.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0.95f, 0.04f)
                    alpha = containerAlphaState.value
                    scaleX = scaleXState.value
                    scaleY = scaleYState.value
                    translationY = containerOffsetYState.value
                },
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shadowElevation = 8.dp,
            tonalElevation = 2.dp,
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 6.dp),
            ) {
                var rowIndex = 0

                // Chrome 145 always shows the 5-icon top quick action row (Forward/Star muted on NTP)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                        .graphicsLayer {
                            alpha = if (isEntering) {
                                ((itemProgressProvider() - 0.14f) / 0.86f).coerceIn(0f, 1f)
                            } else 1f
                        },
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MenuQuickIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = stringResource(R.string.browser_forward),
                        enabled = !tab.isNewTab && tab.canGoForward,
                        onClick = {
                            onDismiss()
                            onForward()
                        },
                    )
                    MenuQuickIconButton(
                        icon = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = stringResource(R.string.browser_bookmark_action),
                        enabled = !tab.isNewTab,
                        onClick = {
                            onDismiss()
                            onToggleBookmark()
                        },
                        onLongClick = {
                            onDismiss()
                            onBookmarks()
                        },
                    )
                    MenuQuickIconButton(
                        icon = Icons.Rounded.Download,
                        contentDescription = stringResource(R.string.browser_downloads),
                        enabled = true,
                        onClick = {
                            onDismiss()
                            onDownloads()
                        },
                    )
                    MenuQuickIconButton(
                        icon = Icons.Rounded.Info,
                        contentDescription = stringResource(R.string.browser_secure),
                        enabled = !tab.isNewTab,
                        onClick = {
                            onDismiss()
                            onSiteInfo()
                        },
                    )
                    MenuQuickIconButton(
                        icon = if (tab.isLoading) Icons.Rounded.Close else Icons.Rounded.Refresh,
                        contentDescription = stringResource(
                            if (tab.isLoading) R.string.browser_stop else R.string.browser_reload,
                        ),
                        enabled = !tab.isNewTab,
                        onClick = {
                            onDismiss()
                            onReloadOrStop()
                        },
                    )
                }

                ChromeMenuItemRow(
                    index = rowIndex++,
                    progressProvider = itemProgressProvider,
                    isEntering = isEntering,
                    icon = Icons.Rounded.Add,
                    label = stringResource(R.string.browser_new_tab),
                    onClick = {
                        onDismiss()
                        onNewTab()
                    },
                )
                ChromeMenuItemRow(
                    index = rowIndex++,
                    progressProvider = itemProgressProvider,
                    isEntering = isEntering,
                    icon = Icons.Rounded.VisibilityOff,
                    label = stringResource(R.string.browser_new_incognito_tab),
                    onClick = {
                        onDismiss()
                        onNewIncognitoTab()
                    },
                )

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )

                ChromeMenuItemRow(
                    index = rowIndex++,
                    progressProvider = itemProgressProvider,
                    isEntering = isEntering,
                    icon = Icons.Rounded.History,
                    label = stringResource(R.string.browser_history),
                    onClick = {
                        onDismiss()
                        onHistory()
                    },
                )
                ChromeMenuItemRow(
                    index = rowIndex++,
                    progressProvider = itemProgressProvider,
                    isEntering = isEntering,
                    icon = Icons.Rounded.Bookmark,
                    label = stringResource(R.string.browser_bookmarks),
                    onClick = {
                        onDismiss()
                        onBookmarks()
                    },
                )
                ChromeMenuItemRow(
                    index = rowIndex++,
                    progressProvider = itemProgressProvider,
                    isEntering = isEntering,
                    icon = Icons.Rounded.Download,
                    label = stringResource(R.string.browser_downloads),
                    onClick = {
                        onDismiss()
                        onDownloads()
                    },
                )
                if (!tab.isNewTab) {
                    ChromeMenuItemRow(
                        index = rowIndex++,
                        progressProvider = itemProgressProvider,
                        isEntering = isEntering,
                        icon = Icons.Rounded.Share,
                        label = stringResource(R.string.browser_share),
                        onClick = {
                            onDismiss()
                            onShare()
                        },
                    )
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )

                if (!tab.isNewTab) {
                    ChromeMenuItemRow(
                        index = rowIndex++,
                        progressProvider = itemProgressProvider,
                        isEntering = isEntering,
                        icon = Icons.Rounded.Shield,
                        iconTint = if (isSiteAdBlockEnabled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        label = pluralStringResource(R.plurals.browser_blocked_count_short, tab.blockedCount, tab.blockedCount),
                        trailing = {
                            Text(
                                text = stringResource(
                                    if (isSiteAdBlockEnabled) R.string.browser_site_adblock_off
                                    else R.string.browser_site_adblock_on,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        },
                        onClick = onToggleSiteAdBlock,
                    )
                }

                val isProxyRunning = proxyStatus.runtimeState == ProxyRuntimeState.Running
                val dotColor = when (proxyStatus.runtimeState) {
                    ProxyRuntimeState.Running -> Color(0xFF2E7D32)
                    ProxyRuntimeState.Starting -> Color(0xFFEF6C00)
                    ProxyRuntimeState.Error -> MaterialTheme.colorScheme.error
                    ProxyRuntimeState.Stopped -> MaterialTheme.colorScheme.outline
                }
                ChromeMenuItemRow(
                    index = rowIndex++,
                    progressProvider = itemProgressProvider,
                    isEntering = isEntering,
                    leading = {
                        Box(modifier = Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                            Box(modifier = Modifier.size(10.dp).background(dotColor, CircleShape))
                        }
                    },
                    label = stringResource(R.string.browser_proxy),
                    subtitle = proxyStatus.selectedNodeName ?: proxyStatus.mode.name,
                    trailing = {
                        Switch(
                            checked = isProxyRunning,
                            onCheckedChange = {
                                if (isProxyRunning) {
                                    onToggleProxy()
                                } else {
                                    onDismiss()
                                    onProxy()
                                }
                            },
                        )
                    },
                    onClick = {
                        onDismiss()
                        onProxy()
                    },
                )
                ChromeMenuItemRow(
                    index = rowIndex++,
                    progressProvider = itemProgressProvider,
                    isEntering = isEntering,
                    icon = Icons.Rounded.LocationOn,
                    label = stringResource(R.string.browser_location),
                    onClick = {
                        onDismiss()
                        onLocation()
                    },
                )
                if (!tab.isNewTab) {
                    ChromeMenuItemRow(
                        index = rowIndex++,
                        progressProvider = itemProgressProvider,
                        isEntering = isEntering,
                        icon = Icons.Rounded.DesktopWindows,
                        label = stringResource(R.string.browser_desktop_mode),
                        trailing = {
                            Checkbox(
                                checked = tab.isDesktopMode,
                                onCheckedChange = null,
                            )
                        },
                        onClick = {
                            onDismiss()
                            onToggleDesktopMode()
                        },
                    )
                }
                val webDarkLabel = when (webDarkMode) {
                    WebDarkMode.FollowApp -> stringResource(R.string.browser_web_dark_follow)
                    WebDarkMode.ForceDark -> stringResource(R.string.browser_web_dark_on)
                    WebDarkMode.Off -> stringResource(R.string.browser_web_dark_off)
                }
                ChromeMenuItemRow(
                    index = rowIndex++,
                    progressProvider = itemProgressProvider,
                    isEntering = isEntering,
                    icon = Icons.Rounded.DarkMode,
                    label = stringResource(R.string.browser_web_dark_short, webDarkLabel),
                    onClick = onCycleWebDarkMode,
                )

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )

                ChromeMenuItemRow(
                    index = rowIndex++,
                    progressProvider = itemProgressProvider,
                    isEntering = isEntering,
                    icon = Icons.Rounded.Settings,
                    label = stringResource(R.string.browser_settings),
                    onClick = {
                        onDismiss()
                        onSettings()
                    },
                )
                ChromeMenuItemRow(
                    index = rowIndex,
                    progressProvider = itemProgressProvider,
                    isEntering = isEntering,
                    icon = Icons.Rounded.PowerSettingsNew,
                    label = stringResource(R.string.browser_exit),
                    onClick = {
                        onDismiss()
                        onExit()
                    },
                )
            }
        }
    }
}

@Composable
private fun ChromeMenuItemRow(
    index: Int,
    progressProvider: () -> Float,
    isEntering: Boolean,
    label: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val density = LocalDensity.current
    val slidePx = with(density) { (-14.dp).toPx() }
    val start = (index * 0.042f).coerceAtMost(0.46f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clickable(onClick = onClick)
            .graphicsLayer {
                val rowProgress = if (isEntering) {
                    ((progressProvider() - start) / (1f - start)).coerceIn(0f, 1f)
                } else {
                    1f
                }
                alpha = rowProgress
                translationY = (1f - rowProgress) * slidePx
            }
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            leading != null -> leading()
            icon != null -> Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            Spacer(modifier = Modifier.width(8.dp))
            trailing()
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MenuQuickIconButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    // Chrome 145 顶部 5 图标快捷栏带柔和圆形底圈
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(
                    alpha = if (enabled) 1f else 0.55f,
                ),
                shape = CircleShape,
            )
            .combinedClickable(
                enabled = enabled,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            },
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
internal fun SslErrorPage(
    url: String,
    reason: String,
    onGoBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Warning,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(48.dp),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.browser_ssl_error_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = UrlResolver.extractHost(url),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = reason,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(24.dp))
        Button(onClick = onGoBack) {
            Text(stringResource(R.string.browser_back_to_safety))
        }
    }
}

@Composable
internal fun CrashPage(
    onReload: () -> Unit,
    onGoHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(48.dp),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.browser_crash_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onGoHome) {
                Text(stringResource(R.string.browser_new_tab))
            }
            Button(onClick = onReload) {
                Text(stringResource(R.string.browser_reload))
            }
        }
    }
}

@SuppressLint("UnusedBoxWithConstraintsScope")
@Composable
internal fun FullscreenVideoOverlay(
    customViewState: CustomViewState?,
    modifier: Modifier = Modifier,
) {
    var retainedView by remember { mutableStateOf<CustomViewState?>(null) }
    if (customViewState != null) {
        retainedView = customViewState
    }
    AnimatedVisibility(
        visible = customViewState != null,
        enter = fadeIn(tween(durationMillis = 200)),
        exit = fadeOut(tween(durationMillis = 180)),
        modifier = modifier,
    ) {
        val current = customViewState ?: retainedView
        if (current != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        FrameLayout(context).apply {
                            val view = current.view
                            (view.parent as? ViewGroup)?.removeView(view)
                            addView(
                                view,
                                FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                ),
                            )
                        }
                    },
                )
            }
        }
    }
}
