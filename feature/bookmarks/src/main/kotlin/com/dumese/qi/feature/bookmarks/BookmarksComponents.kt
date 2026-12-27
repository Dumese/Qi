package com.dumese.qi.feature.bookmarks

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dumese.qi.core.common.url.UrlResolver
import com.dumese.qi.core.model.Bookmark
import com.dumese.qi.core.ui.component.ChromeCardPosition
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import com.dumese.qi.core.ui.component.QiListItemCard
import com.dumese.qi.core.ui.component.QiSiteAvatar

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BookmarkItemCard(
    item: Bookmark,
    position: ChromeCardPosition,
    isSelected: Boolean,
    inSelectionMode: Boolean,
    parentName: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onOpenInIncognito: () -> Unit = {},
    onEdit: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showMenu by remember { mutableStateOf(false) }
    val contentColor = if (isSelected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    QiListItemCard(
        position = position,
        modifier = modifier,
        selected = isSelected,
        onClick = onClick,
        onLongClick = onLongClick,
        leading = {
            QiSiteAvatar(
                url = item.url,
                isFolder = item.isFolder,
                isSelected = isSelected,
            )
        },
        trailing = if (!inSelectionMode) {
            {
                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.bookmarks_more_options),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    ChromePopupMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false },
                        minWidth = 196.dp,
                    ) {
                        if (!item.isFolder && item.url.isNotBlank()) {
                            ChromePopupMenuItem(
                                text = stringResource(R.string.bookmarks_open_incognito),
                                leadingIcon = Icons.Rounded.VisibilityOff,
                                onClick = {
                                    showMenu = false
                                    onOpenInIncognito()
                                },
                            )
                        }
                        ChromePopupMenuItem(
                            text = stringResource(R.string.bookmarks_edit),
                            leadingIcon = Icons.Rounded.Edit,
                            onClick = {
                                showMenu = false
                                onEdit()
                            },
                        )
                        ChromePopupMenuItem(
                            text = stringResource(R.string.bookmarks_move),
                            leadingIcon = Icons.AutoMirrored.Rounded.DriveFileMove,
                            onClick = {
                                showMenu = false
                                onMove()
                            },
                        )
                        ChromePopupMenuItem(
                            text = stringResource(R.string.bookmarks_delete),
                            leadingIcon = Icons.Rounded.Delete,
                            tint = MaterialTheme.colorScheme.error,
                            onClick = {
                                showMenu = false
                                onDelete()
                            },
                        )
                    }
                }
            }
        } else {
            null
        },
    ) {
        Text(
            text = item.title,
            style = MaterialTheme.typography.bodyLarge,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val subtitleText = when {
            !item.isFolder && parentName != null -> "$parentName · ${UrlResolver.displayUrl(item.url)}"
            !item.isFolder -> UrlResolver.displayUrl(item.url)
            parentName != null -> parentName
            else -> null
        }
        if (!subtitleText.isNullOrBlank()) {
            Text(
                text = subtitleText,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isSelected) {
                    contentColor.copy(alpha = 0.8f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
