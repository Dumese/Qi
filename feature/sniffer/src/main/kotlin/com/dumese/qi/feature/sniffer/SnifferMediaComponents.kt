package com.dumese.qi.feature.sniffer

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.dumese.qi.core.model.HlsVariant
import com.dumese.qi.core.model.ResourceType
import com.dumese.qi.core.model.SniffedResource
import com.dumese.qi.core.sniffer.ResourceClassifier
import com.dumese.qi.core.designsystem.theme.tabularNumbers
import com.dumese.qi.core.ui.component.QiModalBottomSheet
import com.dumese.qi.core.ui.component.QiSiteAvatar
import com.dumese.qi.core.ui.component.QiSiteAvatarStyle
import kotlin.math.roundToInt

internal object SnifferThumbCache {
    private val cache = LruCache<String, Bitmap>(32)

    fun get(url: String): Bitmap? = cache.get(url)
    fun put(url: String, bitmap: Bitmap) {
        cache.put(url, bitmap)
    }
}

@Composable
internal fun SnifferLeadingMedia(
    resource: SniffedResource,
    loadThumbnail: suspend () -> Bitmap?,
) {
    val thumb by produceState<Bitmap?>(initialValue = SnifferThumbCache.get(resource.url), resource.url) {
        if (resource.type == ResourceType.Image && value == null) {
            value = loadThumbnail()
        }
    }
    val fallbackIcon = when (resource.type) {
        ResourceType.M3U8 -> Icons.Rounded.LiveTv
        ResourceType.Video -> Icons.Rounded.Videocam
        ResourceType.Audio -> Icons.Rounded.Audiotrack
        ResourceType.Image -> Icons.Rounded.Image
    }
    QiSiteAvatar(
        url = "",
        style = QiSiteAvatarStyle.Media,
        thumbnail = thumb,
        fallbackIcon = fallbackIcon,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SnifferDownloadDialog(
    resource: SniffedResource,
    defaultThreads: Int,
    isProxyActive: Boolean,
    onConfirm: (fileName: String, threads: Int, selectedVariant: HlsVariant?) -> Unit,
    onDismiss: () -> Unit,
) {
    var fileName by remember(resource) { mutableStateOf(ResourceClassifier.extractDisplayName(resource.url)) }
    val threadSliderState = remember(resource, defaultThreads) {
        SliderState(
            value = defaultThreads.coerceIn(1, 16).toFloat(),
            steps = 14,
            trackRange = 1f..16f,
        )
    }
    val threadCount = threadSliderState.value.roundToInt().coerceIn(1, 16)
    var selectedVariant by remember(resource) { mutableStateOf(resource.variants.firstOrNull()) }
    val streamFallbackLabel = stringResource(R.string.sniffer_stream_default)

    QiModalBottomSheet(
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.sniffer_download),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            val summary = buildString {
                append(localizedResourceType(resource.type))
                if (resource.size > 0L) append(" · ${formatResourceSize(resource.size)}")
            }
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall.tabularNumbers(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = fileName,
                onValueChange = { fileName = it },
                label = { Text(stringResource(R.string.sniffer_filename_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (resource.variants.isNotEmpty()) {
                resource.variants.forEach { variant ->
                    val label = buildString {
                        append(variant.resolution.ifBlank { streamFallbackLabel })
                        if (variant.bandwidth > 0L) append(" (${variant.bandwidth / 1000} kbps)")
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(
                                selected = selectedVariant?.url == variant.url,
                                onClick = { selectedVariant = variant },
                                role = Role.RadioButton,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selectedVariant?.url == variant.url,
                            onClick = null,
                        )
                        Text(label, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
            Text(
                text = stringResource(R.string.sniffer_download_threads, threadCount),
                style = MaterialTheme.typography.bodyMedium.tabularNumbers(),
            )
            Slider(
                state = threadSliderState,
                onValueChange = { threadSliderState.value = it },
            )
            if (isProxyActive) {
                Text(
                    text = stringResource(R.string.sniffer_via_proxy),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.sniffer_cancel))
                }
                Button(
                    enabled = fileName.isNotBlank(),
                    onClick = { onConfirm(fileName, threadCount, selectedVariant) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.sniffer_download))
                }
            }
        }
    }
}

@Composable
internal fun ImagePreviewDialog(
    resource: SniffedResource,
    loadFullImage: suspend () -> Bitmap?,
    onDownload: () -> Unit,
    onCopy: () -> Unit,
    onDismiss: () -> Unit,
) {
    val bitmap by produceState<Bitmap?>(initialValue = SnifferThumbCache.get(resource.url), resource.url) {
        value = loadFullImage()
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            val bmp = bitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (scale > 1.2f) {
                                        scale = 1f
                                        offsetX = 0f
                                        offsetY = 0f
                                    } else {
                                        scale = 2.5f
                                    }
                                },
                            )
                        }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (scale * zoom).coerceIn(1f, 5f)
                                scale = nextScale
                                if (nextScale > 1f) {
                                    offsetX += pan.x
                                    offsetY += pan.y
                                } else {
                                    offsetX = 0f
                                    offsetY = 0f
                                }
                            }
                        }
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offsetX
                            translationY = offsetY
                        },
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Image,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.5f),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(48.dp),
                )
            }
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.sniffer_back),
                        tint = Color.White,
                    )
                }
                Text(
                    text = ResourceClassifier.extractDisplayName(resource.url),
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onCopy) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(R.string.sniffer_copy),
                        tint = Color.White,
                    )
                }
                IconButton(onClick = onDownload) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = stringResource(R.string.sniffer_download),
                        tint = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
internal fun localizedResourceType(type: ResourceType): String = when (type) {
    ResourceType.M3U8 -> "M3U8"
    ResourceType.Video -> stringResource(R.string.sniffer_type_video)
    ResourceType.Audio -> stringResource(R.string.sniffer_type_audio)
    ResourceType.Image -> stringResource(R.string.sniffer_type_image)
}

internal fun formatResourceSize(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> "%.2f GB".format(bytes / (1024f * 1024f * 1024f))
    bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / (1024f * 1024f))
    bytes >= 1024L -> "%.0f KB".format(bytes / 1024f)
    else -> "$bytes B"
}
