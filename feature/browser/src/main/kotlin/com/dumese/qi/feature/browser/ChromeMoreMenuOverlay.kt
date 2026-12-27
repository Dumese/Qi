package com.dumese.qi.feature.browser

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.automirrored.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FindInPage
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dumese.qi.core.browser.TabState
import com.dumese.qi.core.common.url.UrlResolver
import com.dumese.qi.core.designsystem.theme.QiShapes
import com.dumese.qi.core.model.ProxyMode
import com.dumese.qi.core.model.ProxyRuntimeState
import com.dumese.qi.core.model.WebDarkMode
import com.dumese.qi.core.proxy.ProxyStatus
import com.dumese.qi.core.designsystem.theme.isQiDarkAppearance
import com.dumese.qi.core.designsystem.theme.qiElevatedOverlay
import com.dumese.qi.core.designsystem.theme.qiPillContainer
import com.dumese.qi.core.designsystem.theme.qiStatusColors
import com.dumese.qi.core.designsystem.theme.tabularNumbers
import com.dumese.qi.core.ui.component.QiStatusBadge
import androidx.compose.foundation.BorderStroke

private val ChromeMenuExitEasing = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ChromeMoreMenuOverlay(
    expanded: Boolean,
    bottomToolbar: Boolean,
    tab: TabState,
    incognitoTabCount: Int = 0,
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
    onCloseAllIncognito: () -> Unit = {},
    onHistory: () -> Unit,
    onBookmarks: () -> Unit,
    onFindInPage: () -> Unit,
    onAddToHomeScreen: () -> Unit,
    onPrintPage: () -> Unit,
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
    val motionScheme = MaterialTheme.motionScheme

    val containerAlphaState = transition.animateFloat(
        transitionSpec = {
            if (targetState) motionScheme.fastEffectsSpec()
            else tween(durationMillis = 110, delayMillis = 35, easing = LinearEasing)
        },
        label = "menu_alpha",
    ) { if (it) 1f else 0f }

    val scaleXState = transition.animateFloat(
        transitionSpec = {
            if (targetState) motionScheme.defaultSpatialSpec()
            else tween(durationMillis = 150, easing = ChromeMenuExitEasing)
        },
        label = "menu_scale_x",
    ) { if (it) 1f else if (isEntering) 0.72f else 0.78f }

    val scaleYState = transition.animateFloat(
        transitionSpec = {
            if (targetState) motionScheme.defaultSpatialSpec()
            else tween(durationMillis = 150, easing = ChromeMenuExitEasing)
        },
        label = "menu_scale_y",
    ) { if (it) 1f else if (isEntering) 0.56f else 0.68f }

    val density = LocalDensity.current
    val slideSign = if (bottomToolbar) 1f else -1f
    val slideOffsetPx = with(density) { (if (isEntering) 8.dp else 12.dp).toPx() } * slideSign
    val containerOffsetYState = transition.animateFloat(
        transitionSpec = {
            if (targetState) motionScheme.defaultSpatialSpec()
            else tween(durationMillis = 150, easing = ChromeMenuExitEasing)
        },
        label = "menu_offset_y",
    ) { if (it) 0f else slideOffsetPx }

    val itemProgressState = transition.animateFloat(
        transitionSpec = {
            if (targetState) motionScheme.defaultEffectsSpec()
            else tween(durationMillis = 100, easing = LinearEasing)
        },
        label = "menu_items_progress",
    ) { if (it) 1f else 0f }
    val itemProgressProvider = remember(itemProgressState) { { itemProgressState.value } }
    val darkAppearance = isQiDarkAppearance()
    val scrimMaxAlpha = if (darkAppearance) 0.24f else 0.08f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = scrimMaxAlpha * containerAlphaState.value.coerceIn(0f, 1f)))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
    ) {
        val anchorModifier = if (bottomToolbar) {
            Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(bottom = 8.dp, end = 8.dp)
        } else {
            Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 8.dp, end = 8.dp)
        }
        Surface(
            modifier = anchorModifier
                .width(292.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0.95f, if (bottomToolbar) 0.96f else 0.04f)
                    alpha = containerAlphaState.value.coerceIn(0f, 1f)
                    scaleX = scaleXState.value
                    scaleY = scaleYState.value
                    translationY = containerOffsetYState.value
                },
            shape = QiShapes.GroupOuter,
            color = MaterialTheme.qiElevatedOverlay,
            shadowElevation = 8.dp,
            tonalElevation = 0.dp,
            border = BorderStroke(
                0.5.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(
                    alpha = if (darkAppearance) 0.6f else 0.45f,
                ),
            ),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 6.dp),
            ) {
                var rowIndex = 0

                // 顶部 5 图标快捷栏已包含「下载」，下方列表不再重复渲染「下载」项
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
                        selected = isBookmarked,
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

                Spacer(modifier = Modifier.height(8.dp))

                // 核心特色状态卡：代理 + 本站广告拦截，统一使用紧凑 Switch
                val isProxyRunning = proxyStatus.runtimeState == ProxyRuntimeState.Running
                val isProxyStarting = proxyStatus.runtimeState == ProxyRuntimeState.Starting
                val dotColor = when (proxyStatus.runtimeState) {
                    ProxyRuntimeState.Running -> MaterialTheme.qiStatusColors.success
                    ProxyRuntimeState.Starting -> MaterialTheme.qiStatusColors.warning
                    ProxyRuntimeState.Error -> MaterialTheme.colorScheme.error
                    ProxyRuntimeState.Stopped -> MaterialTheme.colorScheme.outline
                }
                val proxyModeLabel = when (proxyStatus.mode) {
                    ProxyMode.Rule -> stringResource(R.string.browser_proxy_mode_rule)
                    ProxyMode.Global -> stringResource(R.string.browser_proxy_mode_global)
                    ProxyMode.Direct -> stringResource(R.string.browser_proxy_mode_direct)
                }
                val proxySubtitle = when (proxyStatus.runtimeState) {
                    ProxyRuntimeState.Running -> proxyStatus.selectedNodeName ?: proxyModeLabel
                    ProxyRuntimeState.Starting -> stringResource(R.string.browser_proxy_starting)
                    ProxyRuntimeState.Error -> stringResource(R.string.browser_proxy_error)
                    ProxyRuntimeState.Stopped -> stringResource(R.string.browser_proxy_stopped, proxyModeLabel)
                }
                // 内嵌状态卡圆角与外框 20dp 保持同心关系（20dp - 8dp ≈ 12dp）
                Surface(
                    shape = QiShapes.Tile,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clickable {
                                    onDismiss()
                                    onProxy()
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(modifier = Modifier.size(20.dp)) {
                                Icon(
                                    imageVector = Icons.Rounded.VpnKey,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .size(8.dp)
                                        .background(dotColor, CircleShape),
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.browser_proxy),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = proxySubtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Switch(
                                checked = isProxyRunning || isProxyStarting,
                                enabled = !isProxyStarting,
                                onCheckedChange = { onToggleProxy() },
                            )
                        }
                        if (!tab.isNewTab) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                modifier = Modifier.padding(horizontal = 12.dp),
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable { onToggleSiteAdBlock() }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = null,
                                    tint = if (isSiteAdBlockEnabled) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = pluralStringResource(
                                        R.plurals.browser_blocked_count_short,
                                        tab.blockedCount,
                                        tab.blockedCount,
                                    ),
                                    style = MaterialTheme.typography.bodyMedium.tabularNumbers(),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                Switch(
                                    checked = isSiteAdBlockEnabled,
                                    onCheckedChange = { onToggleSiteAdBlock() },
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                ChromeMenuItemRow(
                    index = rowIndex++,
                    progressProvider = itemProgressProvider,
                    isEntering = isEntering,
                    slideSign = slideSign,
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
                    slideSign = slideSign,
                    icon = Icons.Rounded.VisibilityOff,
                    label = stringResource(R.string.browser_new_incognito_tab),
                    onClick = {
                        onDismiss()
                        onNewIncognitoTab()
                    },
                )
                if (tab.isIncognito && incognitoTabCount > 0) {
                    ChromeMenuItemRow(
                        index = rowIndex++,
                        progressProvider = itemProgressProvider,
                        isEntering = isEntering,
                        slideSign = slideSign,
                        icon = Icons.Rounded.Close,
                        iconTint = MaterialTheme.colorScheme.error,
                        label = stringResource(R.string.browser_close_all_incognito),
                        onClick = {
                            onDismiss()
                            onCloseAllIncognito()
                        },
                    )
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )

                ChromeMenuItemRow(
                    index = rowIndex++,
                    progressProvider = itemProgressProvider,
                    isEntering = isEntering,
                    slideSign = slideSign,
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
                    slideSign = slideSign,
                    icon = Icons.Rounded.Bookmark,
                    label = stringResource(R.string.browser_bookmarks),
                    onClick = {
                        onDismiss()
                        onBookmarks()
                    },
                )
                if (!tab.isNewTab && !tab.isCrashed) {
                    ChromeMenuItemRow(
                        index = rowIndex++,
                        progressProvider = itemProgressProvider,
                        isEntering = isEntering,
                        slideSign = slideSign,
                        icon = Icons.Rounded.FindInPage,
                        label = stringResource(R.string.browser_find_in_page),
                        onClick = {
                            onDismiss()
                            onFindInPage()
                        },
                    )
                }
                if (!tab.isNewTab) {
                    ChromeMenuItemRow(
                        index = rowIndex++,
                        progressProvider = itemProgressProvider,
                        isEntering = isEntering,
                        slideSign = slideSign,
                        icon = Icons.Rounded.Share,
                        label = stringResource(R.string.browser_share),
                        onClick = {
                            onDismiss()
                            onShare()
                        },
                    )
                }
                if (!tab.isNewTab && !tab.isCrashed && UrlResolver.isHttpOrHttpsUrl(tab.url)) {
                    // 无痕模式不提供“添加到主屏幕”，避免把隐私网址以普通快捷方式落盘至桌面
                    if (!tab.isIncognito) {
                        ChromeMenuItemRow(
                            index = rowIndex++,
                            progressProvider = itemProgressProvider,
                            isEntering = isEntering,
                            slideSign = slideSign,
                            icon = Icons.AutoMirrored.Rounded.AddToHomeScreen,
                            label = stringResource(R.string.browser_add_to_home),
                            onClick = {
                                onDismiss()
                                onAddToHomeScreen()
                            },
                        )
                    }
                    ChromeMenuItemRow(
                        index = rowIndex++,
                        progressProvider = itemProgressProvider,
                        isEntering = isEntering,
                        slideSign = slideSign,
                        icon = Icons.Rounded.Print,
                        label = stringResource(R.string.browser_print_pdf),
                        onClick = {
                            onDismiss()
                            onPrintPage()
                        },
                    )
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )

                ChromeMenuItemRow(
                    index = rowIndex++,
                    progressProvider = itemProgressProvider,
                    isEntering = isEntering,
                    slideSign = slideSign,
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
                        slideSign = slideSign,
                        icon = Icons.Rounded.DesktopWindows,
                        label = stringResource(R.string.browser_desktop_mode),
                        trailing = {
                            QiStatusBadge(
                                text = stringResource(
                                    if (tab.isDesktopMode) {
                                        R.string.browser_web_dark_on
                                    } else {
                                        R.string.browser_web_dark_off
                                    },
                                ),
                                containerColor = if (tab.isDesktopMode) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    Color.Unspecified
                                },
                                contentColor = if (tab.isDesktopMode) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    Color.Unspecified
                                },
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
                    slideSign = slideSign,
                    icon = Icons.Rounded.DarkMode,
                    label = stringResource(R.string.browser_web_dark_mode),
                    trailing = {
                        val isForceDark = webDarkMode == WebDarkMode.ForceDark
                        QiStatusBadge(
                            text = webDarkLabel,
                            containerColor = if (isForceDark) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                Color.Unspecified
                            },
                            contentColor = if (isForceDark) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                Color.Unspecified
                            },
                        )
                    },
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
                    slideSign = slideSign,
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
                    slideSign = slideSign,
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
    slideSign: Float,
    label: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val density = LocalDensity.current
    val slidePx = with(density) { 14.dp.toPx() } * slideSign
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
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            leading != null -> leading()
            icon != null -> Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp),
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
    selected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(
                color = when {
                    selected -> MaterialTheme.colorScheme.primaryContainer
                    enabled -> MaterialTheme.qiPillContainer
                    else -> Color.Transparent
                },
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
            tint = if (selected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            },
            modifier = Modifier.size(20.dp),
        )
    }
}
