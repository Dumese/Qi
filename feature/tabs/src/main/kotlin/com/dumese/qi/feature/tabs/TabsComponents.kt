package com.dumese.qi.feature.tabs

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.dumese.qi.core.browser.RecentlyClosedTab
import com.dumese.qi.core.browser.TabState
import com.dumese.qi.core.common.url.UrlResolver
import com.dumese.qi.core.designsystem.component.QiLogo
import com.dumese.qi.core.designsystem.theme.QiGroupPaletteDark
import com.dumese.qi.core.designsystem.theme.QiGroupPaletteLight
import com.dumese.qi.core.designsystem.theme.QiShapes
import com.dumese.qi.core.designsystem.theme.isQiDarkAppearance
import com.dumese.qi.core.model.TabGroupColor
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import com.dumese.qi.core.ui.component.QiAlertDialog
import com.dumese.qi.core.ui.component.QiSearchTopBar
import com.dumese.qi.core.ui.component.QiSiteAvatar
import com.dumese.qi.core.ui.component.SiteFavicon
import com.dumese.qi.core.ui.motion.QiTabCardDefaults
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
    isBottomBar: Boolean = false,
) {
    val searchSlot: @Composable () -> Unit = {
        if (uiState.isSearchActive) {
            val focusRequester = remember { FocusRequester() }
            LaunchedEffect(Unit) {
                runCatching { focusRequester.requestFocus() }
            }
            QiSearchTopBar(
                value = uiState.searchQuery,
                onValueChange = onSearchQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                placeholder = stringResource(R.string.tabs_search_hint),
                clearContentDescription = stringResource(R.string.tabs_search_close),
                onClose = onCloseSearch,
                focusRequester = focusRequester,
            )
        }
    }
    val actionBarRow: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(start = 12.dp, end = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Chrome 145 filled rounded-square New Tab button
            Surface(
                onClick = { onNewTabClick(uiState.showIncognito) },
                shape = QiShapes.TabSwitcherPlus,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier
                    .size(40.dp)
                    .onGloballyPositioned { onPlusButtonPositioned(it.boundsInRoot()) },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.tabs_new_tab),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            // Chrome-style centered tab/incognito pill switcher with layout-phase sliding thumb
            val pillWidth = 56.dp
            Surface(
                shape = QiShapes.GroupOuter,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Box(modifier = Modifier.padding(3.dp)) {
                    Box(
                        modifier = Modifier
                            .offset {
                                val widthPx = pillWidth.toPx()
                                val offsetPx = ((pagerState.currentPage + pagerState.currentPageOffsetFraction) * widthPx)
                                    .coerceIn(0f, widthPx)
                                IntOffset(offsetPx.roundToInt(), 0)
                            }
                            .width(pillWidth)
                            .height(34.dp)
                            .background(
                                color = MaterialTheme.colorScheme.surface,
                                shape = CircleShape,
                            ),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val normalSelected = !uiState.showIncognito
                        Box(
                            modifier = Modifier
                                .width(pillWidth)
                                .height(34.dp)
                                .clip(CircleShape)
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
                                        shape = QiShapes.Favicon,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = uiState.normalCount.coerceAtMost(99).toString(),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum",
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
                                .clip(CircleShape)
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
                                        fontFeatureSettings = "tnum",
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
                        text = stringResource(
                            if (uiState.showIncognito) R.string.tabs_close_all_incognito
                            else R.string.tabs_close_all,
                        ),
                        leadingIcon = Icons.Rounded.DeleteSweep,
                        tint = if (uiState.showIncognito) MaterialTheme.colorScheme.error else Color.Unspecified,
                        enabled = uiState.items.isNotEmpty(),
                        onClick = {
                            onShowOverflowMenuChange(false)
                            onRequestCloseAll()
                        },
                    )
                }
            }
        }
    }

    Surface(
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isBottomBar) {
                    Modifier.imePadding().navigationBarsPadding()
                } else {
                    Modifier.statusBarsPadding()
                },
            ),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (isBottomBar) {
                searchSlot()
                actionBarRow()
            } else {
                actionBarRow()
                searchSlot()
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TabCard(
    tab: TabState,
    isActive: Boolean,
    thumbnail: Bitmap?,
    onClick: () -> Unit,
    onClose: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    groupColor: Color? = null,
) {
    val borderColor = if (isActive) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
    }
    // 使用 tonal 容器色作为激活卡框，内嵌 12dp 圆角缩略图形成 Chrome 145 相框感
    val headerBg = if (isActive) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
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
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.78f)
            .clip(QiTabCardDefaults.Shape)
            .border(
                width = if (isActive) {
                    QiTabCardDefaults.ActiveBorderWidth
                } else {
                    QiTabCardDefaults.InactiveBorderWidth
                },
                color = borderColor,
                shape = QiTabCardDefaults.Shape,
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        shape = QiTabCardDefaults.Shape,
        color = headerBg,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(QiTabCardDefaults.HeaderHeight)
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
                    modifier = Modifier.size(36.dp),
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
                    .padding(
                        start = QiTabCardDefaults.ThumbnailInset,
                        end = QiTabCardDefaults.ThumbnailInset,
                        bottom = QiTabCardDefaults.ThumbnailInset,
                    )
                    .clip(QiTabCardDefaults.ThumbnailShape)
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
                val groupLabel = tab.groupId?.takeIf { it.isNotBlank() }
                if (groupLabel != null && !tab.isIncognito) {
                    val badgeColor = groupColor ?: MaterialTheme.colorScheme.secondaryContainer
                    Surface(
                        shape = QiShapes.Pill,
                        color = badgeColor.copy(alpha = 0.22f),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .background(
                                        color = groupColor ?: MaterialTheme.colorScheme.onSecondaryContainer,
                                        shape = CircleShape,
                                    ),
                            )
                            Text(
                                text = groupLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TabGroupDialog(
    currentGroup: String?,
    existingGroups: List<String>,
    existingGroupColors: Map<String, TabGroupColor> = emptyMap(),
    currentColor: TabGroupColor,
    onSave: (name: String?, color: TabGroupColor) -> Unit,
    onDismiss: () -> Unit,
) {
    var groupName by remember(currentGroup) { mutableStateOf(currentGroup.orEmpty()) }
    var selectedColor by remember(currentGroup) { mutableStateOf(currentColor) }
    val darkAppearance = isQiDarkAppearance()
    QiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tabs_group_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (existingGroups.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(existingGroups) { existing ->
                            FilterChip(
                                selected = groupName.trim() == existing,
                                onClick = {
                                    groupName = existing
                                    existingGroupColors[existing]?.let { selectedColor = it }
                                },
                                label = {
                                    Text(
                                        text = existing,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = groupName,
                    onValueChange = { groupName = it },
                    label = { Text(stringResource(R.string.tabs_group_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.tabs_group_color_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TabGroupColor.entries.forEach { color ->
                        val isSelected = color == selectedColor
                        val resolved = color.resolveColor(darkAppearance)
                        val colorLabel = color.label()
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(resolved, CircleShape)
                                .border(
                                    width = if (isSelected) 2.dp else 0.dp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    shape = CircleShape,
                                )
                                .semantics { contentDescription = colorLabel }
                                .selectable(
                                    selected = isSelected,
                                    role = Role.RadioButton,
                                    onClick = { selectedColor = color },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            FilledTonalButton(
                enabled = groupName.trim().isNotEmpty(),
                onClick = { onSave(groupName.trim(), selectedColor) },
            ) {
                Text(stringResource(R.string.tabs_group_save))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!currentGroup.isNullOrBlank()) {
                    TextButton(onClick = { onSave(null, selectedColor) }) {
                        Text(
                            text = stringResource(R.string.tabs_group_remove),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.tabs_cancel))
                }
            }
        },
    )
}

@Composable
private fun TabGroupColor.label(): String = stringResource(
    when (this) {
        TabGroupColor.Blue -> R.string.tabs_group_color_blue
        TabGroupColor.Teal -> R.string.tabs_group_color_teal
        TabGroupColor.Green -> R.string.tabs_group_color_green
        TabGroupColor.Orange -> R.string.tabs_group_color_orange
        TabGroupColor.Purple -> R.string.tabs_group_color_purple
        TabGroupColor.Pink -> R.string.tabs_group_color_pink
    },
)

/** 按当前明暗外观解析分组色标（固定品牌调色板，不随动态取色漂移）。 */
internal fun TabGroupColor.resolveColor(darkAppearance: Boolean): Color {
    val palette = if (darkAppearance) QiGroupPaletteDark else QiGroupPaletteLight
    return palette.getOrElse(ordinal) { palette.first() }
}

@Composable
internal fun RecentlyClosedTabsDialog(
    items: List<RecentlyClosedTab>,
    onRestore: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    QiAlertDialog(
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
                                .animateItem()
                                .clip(QiShapes.Tile)
                                .clickable { onRestore(tab.id) }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            QiSiteAvatar(
                                url = tab.url,
                                fallbackIcon = Icons.Rounded.Public,
                            )
                            Spacer(modifier = Modifier.width(14.dp))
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
    QiAlertDialog(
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
