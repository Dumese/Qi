package com.dumese.qi.feature.bookmarks

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dumese.qi.core.common.url.UrlResolver
import com.dumese.qi.core.model.Bookmark
import com.dumese.qi.core.ui.component.ChromeCardPosition
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import com.dumese.qi.core.ui.component.SiteFavicon
import com.dumese.qi.core.ui.component.chromeCardShape
import kotlin.math.abs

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
    onEdit: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showMenu by remember { mutableStateOf(false) }
    val shape = chromeCardShape(position)
    val cardColor = if (isSelected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(shape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        shape = shape,
        color = cardColor,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BookmarkLeadingIcon(item = item, isSelected = isSelected)
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitleText = when {
                    !item.isFolder && parentName != null -> "$parentName · ${item.url}"
                    !item.isFolder -> item.url
                    parentName != null -> parentName
                    else -> null
                }
                if (!subtitleText.isNullOrBlank()) {
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!inSelectionMode) {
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
                        minWidth = 176.dp,
                    ) {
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
                            onClick = {
                                showMenu = false
                                onDelete()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BookmarkLeadingIcon(
    item: Bookmark,
    isSelected: Boolean,
) {
    val bgColor = when {
        isSelected -> MaterialTheme.colorScheme.primary
        item.isFolder -> MaterialTheme.colorScheme.primaryContainer
        else -> monogramBgColor(item.url)
    }
    Box(
        modifier = Modifier
            .size(40.dp)
            .background(color = bgColor, shape = RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center,
    ) {
        when {
            isSelected -> Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(20.dp),
            )
            item.isFolder -> Icon(
                imageVector = Icons.Rounded.Folder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(20.dp),
            )
            else -> {
                SiteFavicon(
                    url = item.url,
                    modifier = Modifier.size(22.dp),
                ) {
                    val host = UrlResolver.extractHost(item.url)
                    val initial = host.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "Q"
                    Text(
                        text = initial,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

private val MonogramPalette = listOf(
    Color(0xFFD6E3FF),
    Color(0xFFD0F0E0),
    Color(0xFFFFE4C4),
    Color(0xFFF3DCF5),
    Color(0xFFFFDFDF),
    Color(0xFFD4EEF7),
)

@Composable
private fun monogramBgColor(url: String): Color {
    val host = UrlResolver.extractHost(url)
    val isDark = MaterialTheme.colorScheme.surface.let { (it.red + it.green + it.blue) / 3f < 0.5f }
    return if (isDark) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MonogramPalette[abs(host.hashCode()) % MonogramPalette.size]
    }
}
