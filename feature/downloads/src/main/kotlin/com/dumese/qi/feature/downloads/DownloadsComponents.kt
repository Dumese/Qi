package com.dumese.qi.feature.downloads

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dumese.qi.core.model.DownloadStatus
import com.dumese.qi.core.model.DownloadTask
import com.dumese.qi.core.model.DownloadType
import com.dumese.qi.core.ui.component.ChromeCardPosition
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import com.dumese.qi.core.ui.component.chromeCardShape
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun ActiveDownloadCard(
    position: ChromeCardPosition,
    task: DownloadTask,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onCopyUrl: () -> Unit,
    onDelete: () -> Unit,
) {
    var showMenu by remember { mutableStateOf(false) }
    val shape = chromeCardShape(position)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(10.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = iconForDownload(task),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = task.fileName,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (task.type == DownloadType.HLS) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Text(
                                    text = "M3U8",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    if (task.status != DownloadStatus.Cancelled) {
                        Spacer(modifier = Modifier.height(6.dp))
                        if (task.totalBytes > 0L) {
                            val animatedProgress by animateFloatAsState(
                                targetValue = task.progressFraction.coerceIn(0f, 1f),
                                animationSpec = tween(durationMillis = 320),
                                label = "download_progress",
                            )
                            LinearProgressIndicator(
                                progress = { animatedProgress },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else if (task.status in setOf(
                                DownloadStatus.Queued,
                                DownloadStatus.Running,
                                DownloadStatus.Merging,
                                DownloadStatus.Paused,
                            )
                        ) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    val statusLabel = when (task.status) {
                        DownloadStatus.Queued -> stringResource(R.string.downloads_status_queued)
                        DownloadStatus.Running -> stringResource(R.string.downloads_status_running)
                        DownloadStatus.Paused -> stringResource(R.string.downloads_status_paused)
                        DownloadStatus.Merging -> stringResource(R.string.downloads_status_merging)
                        DownloadStatus.Failed -> stringResource(R.string.downloads_status_failed)
                        DownloadStatus.Cancelled -> stringResource(R.string.downloads_status_cancelled)
                        else -> task.status.name
                    }
                    val sizeLine = buildString {
                        if (task.totalBytes > 0L) {
                            val pct = (task.progressFraction * 100f).roundToInt().coerceIn(0, 100)
                            append("$pct% · ")
                        }
                        append(formatBytes(task.downloadedBytes))
                        if (task.totalBytes > 0L) {
                            append(" / ${formatBytes(task.totalBytes)}")
                        }
                    }
                    val speedEtaLine = buildString {
                        append(statusLabel)
                        if (task.speedBytesPerSec > 0L) {
                            append(" · ${formatBytes(task.speedBytesPerSec)}/s")
                        }
                        if (task.speedBytesPerSec > 0L && task.totalBytes > task.downloadedBytes) {
                            val etaSec = (task.totalBytes - task.downloadedBytes) / task.speedBytesPerSec
                            append(" · ${formatEtaLocalized(etaSec)}")
                        }
                    }
                    Text(
                        text = "$speedEtaLine\n$sizeLine",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                when (task.status) {
                    DownloadStatus.Running, DownloadStatus.Queued -> IconButton(onClick = onPause) {
                        Icon(
                            imageVector = Icons.Rounded.Pause,
                            contentDescription = stringResource(R.string.downloads_pause),
                        )
                    }
                    DownloadStatus.Paused -> IconButton(onClick = onResume) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(R.string.downloads_resume),
                        )
                    }
                    DownloadStatus.Failed, DownloadStatus.Cancelled -> IconButton(onClick = onRetry) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.downloads_retry),
                        )
                    }
                    else -> Unit
                }
                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.downloads_more_options),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    ChromePopupMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false },
                        minWidth = 180.dp,
                    ) {
                        ChromePopupMenuItem(
                            text = stringResource(R.string.downloads_copy_link),
                            leadingIcon = Icons.Rounded.ContentCopy,
                            onClick = {
                                showMenu = false
                                onCopyUrl()
                            },
                        )
                        if (task.status in setOf(
                                DownloadStatus.Queued,
                                DownloadStatus.Running,
                                DownloadStatus.Paused,
                            )
                        ) {
                            ChromePopupMenuItem(
                                text = stringResource(R.string.downloads_cancel_task),
                                leadingIcon = Icons.Rounded.Cancel,
                                tint = MaterialTheme.colorScheme.error,
                                onClick = {
                                    showMenu = false
                                    onCancel()
                                },
                            )
                        }
                        ChromePopupMenuItem(
                            text = stringResource(R.string.downloads_delete),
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
            if (!task.error.isNullOrBlank() && task.status == DownloadStatus.Failed) {
                Text(
                    text = task.error.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(start = 54.dp, end = 12.dp, top = 4.dp),
                )
            }
            if (!task.supportsRange && task.status == DownloadStatus.Running && task.type == DownloadType.HTTP) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.padding(start = 54.dp, top = 6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.downloads_non_resumable),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CompletedDownloadCard(
    position: ChromeCardPosition,
    task: DownloadTask,
    isSelected: Boolean,
    inSelectionMode: Boolean,
    onOpen: () -> Unit,
    onLongClick: () -> Unit,
    onOpenFolder: () -> Unit,
    onShare: () -> Unit,
    onCopyUrl: () -> Unit,
    onDelete: () -> Unit,
) {
    val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Locale.getDefault()) }
    var showMenu by remember { mutableStateOf(false) }
    val shape = chromeCardShape(position)
    val cardColor = if (isSelected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(shape)
            .combinedClickable(
                onClick = onOpen,
                onLongClick = onLongClick,
            ),
        shape = shape,
        color = cardColor,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            shape = RoundedCornerShape(10.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isSelected) Icons.Rounded.CheckCircle else iconForDownload(task),
                        contentDescription = null,
                        tint = if (isSelected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.fileName,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = buildString {
                        append(formatBytes(if (task.totalBytes > 0L) task.totalBytes else task.downloadedBytes))
                        task.completedAt?.let {
                            append(" · ${dateFormat.format(Date(it))}")
                        }
                    }
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!inSelectionMode) {
                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = stringResource(R.string.downloads_more_options),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        ChromePopupMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false },
                            minWidth = 196.dp,
                        ) {
                            ChromePopupMenuItem(
                                text = stringResource(R.string.downloads_open_folder),
                                leadingIcon = Icons.Rounded.FolderOpen,
                                onClick = {
                                    showMenu = false
                                    onOpenFolder()
                                },
                            )
                            ChromePopupMenuItem(
                                text = stringResource(R.string.downloads_share),
                                leadingIcon = Icons.Rounded.Share,
                                onClick = {
                                    showMenu = false
                                    onShare()
                                },
                            )
                            ChromePopupMenuItem(
                                text = stringResource(R.string.downloads_copy_link),
                                leadingIcon = Icons.Rounded.ContentCopy,
                                onClick = {
                                    showMenu = false
                                    onCopyUrl()
                                },
                            )
                            ChromePopupMenuItem(
                                text = stringResource(R.string.downloads_delete),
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
            }
            if (!task.error.isNullOrBlank()) {
                Text(
                    text = stringResource(R.string.downloads_ts_fallback_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.padding(start = 54.dp, end = 12.dp, top = 4.dp),
                )
            }
        }
    }
}

private fun iconForDownload(task: DownloadTask): ImageVector {
    val mime = task.mime.lowercase()
    val ext = task.fileName.substringAfterLast('.', "").lowercase()
    return when {
        task.type == DownloadType.HLS || mime.startsWith("video/") || ext in setOf("mp4", "mkv", "webm", "mov", "ts") ->
            Icons.Rounded.Videocam
        mime.startsWith("audio/") || ext in setOf("mp3", "m4a", "aac", "ogg", "flac", "wav") ->
            Icons.Rounded.Audiotrack
        mime.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "webp", "gif", "avif") ->
            Icons.Rounded.Image
        ext == "apk" || mime == "application/vnd.android.package-archive" ->
            Icons.Rounded.Android
        ext in setOf("zip", "rar", "7z", "tar", "gz") ->
            Icons.Rounded.FolderZip
        else -> Icons.Rounded.Description
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> "%.2f GB".format(bytes / (1024f * 1024f * 1024f))
    bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / (1024f * 1024f))
    bytes >= 1024L -> "%.0f KB".format(bytes / 1024f)
    else -> "$bytes B"
}

@Composable
private fun formatEtaLocalized(seconds: Long): String = when {
    seconds >= 3600L -> stringResource(R.string.downloads_eta_hm, seconds / 3600L, (seconds % 3600L) / 60L)
    seconds >= 60L -> stringResource(R.string.downloads_eta_ms, seconds / 60L, seconds % 60L)
    else -> stringResource(R.string.downloads_eta_s, seconds)
}
