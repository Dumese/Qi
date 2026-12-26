package com.dumese.qi.feature.browser

import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.dumese.qi.core.browser.BackHistoryItem
import com.dumese.qi.core.browser.SecurityState
import com.dumese.qi.core.browser.TabState
import com.dumese.qi.core.common.url.UrlResolver
import com.dumese.qi.core.designsystem.component.QiLogo
import com.dumese.qi.core.model.ProxyRuntimeState
import com.dumese.qi.core.model.WebDarkMode
import com.dumese.qi.core.proxy.ProxyStatus
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem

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
                            contentDescription = stringResource(R.string.browser_sniffer),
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
