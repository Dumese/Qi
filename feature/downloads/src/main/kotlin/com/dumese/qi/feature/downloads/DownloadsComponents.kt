package com.dumese.qi.feature.downloads

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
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
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dumese.qi.core.designsystem.theme.QiMotion
import com.dumese.qi.core.designsystem.theme.QiShapes
import com.dumese.qi.core.designsystem.theme.tabularNumbers
import com.dumese.qi.core.model.DownloadStatus
import com.dumese.qi.core.model.DownloadTask
import com.dumese.qi.core.model.DownloadType
import com.dumese.qi.core.ui.component.ChromeCardPosition
import com.dumese.qi.core.ui.component.ChromePopupMenu
import com.dumese.qi.core.ui.component.ChromePopupMenuItem
import com.dumese.qi.core.ui.component.QiListItemCard
import com.dumese.qi.core.ui.component.QiSiteAvatar
import com.dumese.qi.core.ui.component.QiSiteAvatarStyle
import com.dumese.qi.core.ui.component.QiStatusBadge
import com.dumese.qi.core.ui.component.QiStatusTone
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
private fun DownloadThumb(
    task: DownloadTask,
    selected: Boolean = false,
) {
    QiSiteAvatar(
        url = "",
        style = QiSiteAvatarStyle.Media,
        isSelected = selected,
        fallbackIcon = iconForDownload(task),
    )
}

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
    QiListItemCard(
        position = position,
        leading = { DownloadThumb(task = task) },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (task.status) {
                    DownloadStatus.Running, DownloadStatus.Queued -> FilledTonalIconButton(onClick = onPause) {
                        Icon(
                            imageVector = Icons.Rounded.Pause,
                            contentDescription = stringResource(R.string.downloads_pause),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    DownloadStatus.Paused -> FilledTonalIconButton(onClick = onResume) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(R.string.downloads_resume),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    DownloadStatus.Failed, DownloadStatus.Cancelled -> FilledTonalIconButton(onClick = onRetry) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.downloads_retry),
                            modifier = Modifier.size(20.dp),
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
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = task.fileName,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (task.type == DownloadType.HLS) {
                Spacer(modifier = Modifier.width(6.dp))
                QiStatusBadge(
                    text = "M3U8",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
        if (task.status != DownloadStatus.Cancelled) {
            Spacer(modifier = Modifier.height(8.dp))
            val indicatorModifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(QiShapes.Progress)
            if (task.totalBytes > 0L) {
                val animatedProgress by animateFloatAsState(
                    targetValue = task.progressFraction.coerceIn(0f, 1f),
                    animationSpec = tween(
                        durationMillis = QiMotion.StandardDurationMillis,
                        easing = QiMotion.StandardEasing,
                    ),
                    label = "download_progress",
                )
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = indicatorModifier,
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    strokeCap = StrokeCap.Round,
                )
            } else if (task.status in setOf(
                    DownloadStatus.Queued,
                    DownloadStatus.Running,
                    DownloadStatus.Merging,
                    DownloadStatus.Paused,
                )
            ) {
                LinearProgressIndicator(
                    modifier = indicatorModifier,
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    strokeCap = StrokeCap.Round,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
        val statusLabel = when (task.status) {
            DownloadStatus.Queued -> stringResource(R.string.downloads_status_queued)
            DownloadStatus.Running -> stringResource(R.string.downloads_status_running)
            DownloadStatus.Paused -> stringResource(R.string.downloads_status_paused)
            DownloadStatus.Merging -> stringResource(R.string.downloads_status_merging)
            DownloadStatus.Failed -> stringResource(R.string.downloads_status_failed)
            DownloadStatus.Cancelled -> stringResource(R.string.downloads_status_cancelled)
            else -> task.status.name
        }
        val leftLine = buildString {
            append(statusLabel)
            if (task.speedBytesPerSec > 0L) {
                append(" · ${formatBytes(task.speedBytesPerSec)}/s")
            }
            if (task.speedBytesPerSec > 0L && task.totalBytes > task.downloadedBytes) {
                val etaSec = (task.totalBytes - task.downloadedBytes) / task.speedBytesPerSec
                append(" · ${formatEtaLocalized(etaSec)}")
            }
        }
        val rightLine = buildString {
            if (task.totalBytes > 0L) {
                val pct = (task.progressFraction * 100f).roundToInt().coerceIn(0, 100)
                append("$pct% · ")
                append(formatBytes(task.downloadedBytes))
                append(" / ${formatBytes(task.totalBytes)}")
            } else {
                append(formatBytes(task.downloadedBytes))
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = leftLine,
                style = MaterialTheme.typography.bodySmall.tabularNumbers(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = rightLine,
                style = MaterialTheme.typography.bodySmall.tabularNumbers(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        if (!task.error.isNullOrBlank() && task.status == DownloadStatus.Failed) {
            Text(
                text = task.error.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        if (!task.supportsRange && task.status == DownloadStatus.Running && task.type == DownloadType.HTTP) {
            QiStatusBadge(
                text = stringResource(R.string.downloads_non_resumable),
                tone = QiStatusTone.Neutral,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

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
    QiListItemCard(
        position = position,
        selected = isSelected,
        onClick = onOpen,
        onLongClick = onLongClick,
        leading = { DownloadThumb(task = task, selected = isSelected) },
        trailing = if (!inSelectionMode) {
            {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalIconButton(onClick = onOpen) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = stringResource(R.string.downloads_open_file),
                            modifier = Modifier.size(20.dp),
                        )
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
        } else {
            null
        },
    ) {
        Text(
            text = task.fileName,
            style = MaterialTheme.typography.bodyLarge,
            color = if (isSelected) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            },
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
            style = MaterialTheme.typography.bodyMedium.tabularNumbers(),
            color = if (isSelected) {
                MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!task.error.isNullOrBlank()) {
            Text(
                text = stringResource(R.string.downloads_ts_fallback_notice),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.padding(top = 4.dp),
            )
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
