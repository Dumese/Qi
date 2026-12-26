package com.dumese.qi.feature.tabs

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.dumese.qi.core.browser.RecentlyClosedTab
import com.dumese.qi.core.browser.TabState
import com.dumese.qi.core.common.url.UrlResolver
import com.dumese.qi.core.designsystem.component.QiLogo
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import com.dumese.qi.core.ui.component.SiteFavicon
import kotlin.math.roundToInt

@Composable
internal fun TabsTopBar(
    uiState: TabsUiState,
    pagerState: PagerState,
    showOverflowMenu: Boolean,
    onShowOverflowMenuChange: (Boolean) -> Unit,
    onPlusButtonPositioned: (Rect) -> Unit,
    onNewTabClick: (isIncognito: Boolean) -> Unit,
    onNewTabFromMenu: (isIncognito: Boolean) -> Unit,
    onSelectPage: (Int) -> Unit,
    onOpenSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onCloseSearch: () -> Unit,
    onOpenRecentlyClosed: () -> Unit,
    onRequestCloseAll: () -> Unit,
) {
    val density = LocalDensity.current
    // Classic Chrome Android tab switcher top bar: [ + | (N) Incognito pill | ⋮ ]
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(start = 12.dp, end = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Chrome 145 filled rounded-square New Tab button on top-left
                Surface(
                    onClick = { onNewTabClick(uiState.showIncognito) },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(40.dp)
                        .onGloballyPositioned { onPlusButtonPositioned(it.boundsInRoot()) },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.tabs_new_tab),
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                // Chrome-style centered tab/incognito pill switcher with sliding thumb
                val pillWidth = 56.dp
                val thumbOffsetPx = with(density) {
                    ((pagerState.currentPage + pagerState.currentPageOffsetFraction) * pillWidth.toPx())
                        .coerceIn(0f, pillWidth.toPx())
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Box(modifier = Modifier.padding(3.dp)) {
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(thumbOffsetPx.roundToInt(), 0) }
                                .width(pillWidth)
                                .height(34.dp)
                                .background(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(17.dp),
                                ),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val normalSelected = !uiState.showIncognito
                            Box(
                                modifier = Modifier
                                    .width(pillWidth)
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(17.dp))
                                    .clickable { onSelectPage(0) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .border(
                                            width = 1.8.dp,
                                            color = if (normalSelected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            shape = RoundedCornerShape(5.dp),
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = uiState.normalCount.coerceAtMost(99).toString(),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = if (normalSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                            }
                            val incogSelected = uiState.showIncognito
                            Row(
                                modifier = Modifier
                                    .width(pillWidth)
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(17.dp))
                                    .clickable { onSelectPage(1) },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VisibilityOff,
                                    contentDescription = stringResource(
                                        R.string.tabs_incognito_count,
                                        uiState.incognitoCount,
                                    ),
                                    tint = if (incogSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(18.dp),
                                )
                                if (uiState.incognitoCount > 0) {
                                    Text(
                                        text = uiState.incognitoCount.coerceAtMost(99).toString(),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = if (incogSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                Box {
                    IconButton(onClick = { onShowOverflowMenuChange(true) }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.tabs_more_options),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    ChromePopupMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { onShowOverflowMenuChange(false) },
                        minWidth = 220.dp,
                    ) {
                        ChromePopupMenuItem(
                            text = stringResource(R.string.tabs_new_tab),
                            leadingIcon = Icons.Rounded.Add,
                            onClick = {
                                onShowOverflowMenuChange(false)
                                onNewTabFromMenu(false)
                            },
                        )
                        ChromePopupMenuItem(
                            text = stringResource(R.string.tabs_incognito_new_tab),
                            leadingIcon = Icons.Rounded.VisibilityOff,
                            onClick = {
                                onShowOverflowMenuChange(false)
                                onNewTabFromMenu(true)
                            },
                        )
                        ChromePopupMenuItem(
                            text = stringResource(R.string.tabs_search),
                            leadingIcon = Icons.Rounded.Search,
                            onClick = {
                                onShowOverflowMenuChange(false)
                                onOpenSearch()
                            },
                        )
                        ChromePopupMenuItem(
                            text = if (uiState.recentlyClosedTabs.isNotEmpty()) {
                                stringResource(
                                    R.string.tabs_recently_closed_count,
                                    uiState.recentlyClosedTabs.size,
                                )
                            } else {
                                stringResource(R.string.tabs_recently_closed)
                            },
                            leadingIcon = Icons.Rounded.History,
                            enabled = uiState.recentlyClosedTabs.isNotEmpty(),
                            onClick = {
                                onShowOverflowMenuChange(false)
                                onOpenRecentlyClosed()
                            },
                        )
                        ChromePopupMenuItem(
                            text = stringResource(R.string.tabs_close_all),
                            leadingIcon = Icons.Rounded.DeleteSweep,
                            enabled = uiState.items.isNotEmpty(),
                            onClick = {
                                onShowOverflowMenuChange(false)
                                onRequestCloseAll()
                            },
                        )
                    }
                }
            }
            if (uiState.isSearchActive) {
                val focusRequester = remember { FocusRequester() }
                LaunchedEffect(Unit) {
                    runCatching { focusRequester.requestFocus() }
                }
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .height(44.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 14.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (uiState.searchQuery.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.tabs_search_hint),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = uiState.searchQuery,
                                onValueChange = onSearchQueryChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester),
                            )
                        }
                        IconButton(
                            onClick = {
                                if (uiState.searchQuery.isNotEmpty()) onSearchQueryChange("")
                                else onCloseSearch()
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.tabs_search_close),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
            if (uiState.showIncognito && uiState.incognitoIsolationLimited) {
                Text(
                    text = stringResource(R.string.tabs_incognito_limited_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
internal fun TabCard(
    tab: TabState,
    isActive: Boolean,
    thumbnail: Bitmap?,
    onClick: () -> Unit,
    onClose: () -> Unit,
) {
    val borderColor = if (isActive) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.75f)
            .clip(RoundedCornerShape(16.dp))
            .border(
                width = if (isActive) 2.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(16.dp),
            )
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 使用 tonal 容器色作为激活卡头，避免鲜艳动态配色下实色过于厚重
            val headerBg = if (isActive) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            }
            val headerContent = if (isActive) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            }
            val headerSubtle = if (isActive) {
                MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .background(headerBg)
                    .padding(start = 10.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SiteFavicon(
                    url = tab.url,
                    isIncognito = tab.isIncognito,
                    modifier = Modifier.size(16.dp),
                ) {
                    Icon(
                        imageVector = if (tab.isIncognito) {
                            Icons.Rounded.VisibilityOff
                        } else {
                            Icons.Rounded.Public
                        },
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = headerSubtle,
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                val label = when {
                    tab.title.isNotBlank() -> tab.title
                    tab.url.isNotBlank() -> UrlResolver.extractHost(tab.url)
                    tab.isIncognito -> stringResource(R.string.tabs_incognito_new_tab)
                    else -> stringResource(R.string.tabs_new_tab)
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = headerContent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.tabs_close),
                        modifier = Modifier.size(16.dp),
                        tint = headerSubtle,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface),
                contentAlignment = Alignment.Center,
            ) {
                if (thumbnail != null) {
                    Image(
                        bitmap = thumbnail.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.FillWidth,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else if (tab.isIncognito) {
                    Icon(
                        imageVector = Icons.Rounded.VisibilityOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                        modifier = Modifier.size(40.dp),
                    )
                } else {
                    QiLogo(size = 40.dp)
                }
            }
        }
    }
}

@Composable
internal fun RecentlyClosedTabsDialog(
    items: List<RecentlyClosedTab>,
    onRestore: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tabs_recently_closed)) },
        text = {
            if (items.isEmpty()) {
                Text(
                    text = stringResource(R.string.tabs_recently_closed_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                ) {
                    items(items, key = { it.id }) { tab ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onRestore(tab.id) }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SiteFavicon(
                                url = tab.url,
                                isIncognito = false,
                                modifier = Modifier.size(20.dp),
                                fallback = {
                                    Icon(
                                        imageVector = Icons.Rounded.Public,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                },
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tab.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = UrlResolver.extractHost(tab.url),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.tabs_done))
            }
        },
    )
}

@Composable
internal fun CloseAllTabsDialog(
    isIncognito: Boolean,
    count: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tabs_close_all_confirm_title)) },
        text = {
            Text(
                stringResource(
                    if (isIncognito) R.string.tabs_close_all_incognito_message
                    else R.string.tabs_close_all_normal_message,
                    count,
                ),
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.tabs_close_all),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.tabs_cancel))
            }
        },
    )
}
