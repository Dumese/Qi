package com.dumese.qi.feature.browser

import android.Manifest
import android.graphics.Bitmap
import android.webkit.PermissionRequest
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dumese.qi.core.browser.BrowserRequest
import com.dumese.qi.core.browser.LongPressTargetType
import com.dumese.qi.core.browser.SecurityState
import com.dumese.qi.core.common.url.UrlResolver
import com.dumese.qi.core.designsystem.theme.QiStatusAmber
import com.dumese.qi.core.designsystem.theme.QiStatusGreen
import com.dumese.qi.core.download.DownloadFileNameResolver
import com.dumese.qi.core.model.PermissionPolicy
import com.dumese.qi.core.model.SiteSetting
import com.dumese.qi.core.ui.component.SiteFavicon
import kotlin.math.roundToInt

@Composable
internal fun ExternalAppDialog(
    request: BrowserRequest.ExternalApp,
    onAllow: (alwaysAllow: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var alwaysAllow by remember(request) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.browser_external_app_title)) },
        text = {
            Column {
                Text(stringResource(R.string.browser_external_app_message, request.appLabel))
                if (request.allowRemember && request.host.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 8.dp),
                    ) {
                        Checkbox(
                            checked = alwaysAllow,
                            onCheckedChange = { alwaysAllow = it },
                        )
                        Text(text = request.host)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onAllow(alwaysAllow) }) {
                Text(stringResource(R.string.browser_allow))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.browser_cancel))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LongPressSheet(
    request: BrowserRequest.LongPress,
    onLoadImagePreview: suspend (url: String, isIncognito: Boolean) -> Bitmap?,
    onOpenInNewTab: (url: String, isIncognito: Boolean) -> Unit,
    onCopyUrl: (url: String) -> Unit,
    onShareUrl: (url: String) -> Unit,
    onDownload: (url: String, isIncognito: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val targetUrl = request.url.ifBlank { request.imageUrl }
    val imageUrl = request.imageUrl.takeIf { it.isNotBlank() }
    var previewBitmap by remember(imageUrl) { mutableStateOf<Bitmap?>(null) }
    if (imageUrl != null) {
        LaunchedEffect(imageUrl, request.isIncognito) {
            previewBitmap = onLoadImagePreview(imageUrl, request.isIncognito)
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val bmp = previewBitmap
                when {
                    bmp != null && !bmp.isRecycled -> Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(10.dp)),
                    )
                    imageUrl != null -> Box(
                        modifier = Modifier
                            .size(44.dp)
                            .background(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(10.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Image,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    else -> Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(10.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        SiteFavicon(
                            url = targetUrl,
                            isIncognito = request.isIncognito,
                            modifier = Modifier.size(22.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Link,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = UrlResolver.extractHost(targetUrl).ifBlank { targetUrl },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = targetUrl,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
            when (request.type) {
                LongPressTargetType.Link -> {
                    SheetActionRow(Icons.Rounded.Add, stringResource(R.string.browser_new_tab)) {
                        onOpenInNewTab(targetUrl, request.isIncognito)
                    }
                    SheetActionRow(Icons.Rounded.VisibilityOff, stringResource(R.string.browser_new_incognito_tab)) {
                        onOpenInNewTab(targetUrl, true)
                    }
                    SheetActionRow(Icons.Rounded.ContentCopy, stringResource(R.string.browser_copy)) {
                        onCopyUrl(targetUrl)
                    }
                    SheetActionRow(Icons.Rounded.Share, stringResource(R.string.browser_share)) {
                        onShareUrl(targetUrl)
                    }
                    SheetActionRow(Icons.Rounded.Download, stringResource(R.string.browser_download_link)) {
                        onDownload(targetUrl, request.isIncognito)
                    }
                }
                LongPressTargetType.Image -> {
                    val imgUrl = request.imageUrl.ifBlank { targetUrl }
                    SheetActionRow(Icons.Rounded.Image, stringResource(R.string.browser_open_image)) {
                        onOpenInNewTab(imgUrl, request.isIncognito)
                    }
                    SheetActionRow(Icons.Rounded.Download, stringResource(R.string.browser_save_image)) {
                        onDownload(imgUrl, request.isIncognito)
                    }
                    SheetActionRow(Icons.Rounded.ContentCopy, stringResource(R.string.browser_copy_image_link)) {
                        onCopyUrl(imgUrl)
                    }
                    SheetActionRow(Icons.Rounded.Share, stringResource(R.string.browser_share)) {
                        onShareUrl(imgUrl)
                    }
                }
                LongPressTargetType.ImageLink -> {
                    val imgUrl = request.imageUrl.ifBlank { targetUrl }
                    SheetActionRow(Icons.Rounded.Add, stringResource(R.string.browser_new_tab)) {
                        onOpenInNewTab(targetUrl, request.isIncognito)
                    }
                    SheetActionRow(Icons.Rounded.VisibilityOff, stringResource(R.string.browser_new_incognito_tab)) {
                        onOpenInNewTab(targetUrl, true)
                    }
                    if (imgUrl != targetUrl) {
                        SheetActionRow(Icons.Rounded.Image, stringResource(R.string.browser_open_image)) {
                            onOpenInNewTab(imgUrl, request.isIncognito)
                        }
                    }
                    SheetActionRow(Icons.Rounded.Download, stringResource(R.string.browser_save_image)) {
                        onDownload(imgUrl, request.isIncognito)
                    }
                    SheetActionRow(Icons.Rounded.ContentCopy, stringResource(R.string.browser_copy)) {
                        onCopyUrl(targetUrl)
                    }
                    if (imgUrl != targetUrl) {
                        SheetActionRow(Icons.Rounded.Link, stringResource(R.string.browser_copy_image_link)) {
                            onCopyUrl(imgUrl)
                        }
                    }
                    SheetActionRow(Icons.Rounded.Share, stringResource(R.string.browser_share)) {
                        onShareUrl(targetUrl)
                    }
                }
            }
        }
    }
}

@Composable
internal fun WebPermissionDialog(
    permission: BrowserRequest.WebPermission,
    onAllow: (androidPermissions: List<String>, rememberChoice: Boolean) -> Unit,
    onDeny: (rememberChoice: Boolean) -> Unit,
) {
    var rememberChoice by remember(permission) { mutableStateOf(false) }
    val androidPermissions = remember(permission) {
        buildList {
            if (PermissionRequest.RESOURCE_VIDEO_CAPTURE in permission.resources) {
                add(Manifest.permission.CAMERA)
            }
            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE in permission.resources) {
                add(Manifest.permission.RECORD_AUDIO)
            }
        }.distinct()
    }
    val cameraLabel = stringResource(R.string.browser_perm_camera)
    val micLabel = stringResource(R.string.browser_perm_microphone)
    val mediaLabel = stringResource(R.string.browser_perm_protected_media)
    val label = remember(permission, cameraLabel, micLabel, mediaLabel) {
        permission.resources.joinToString(", ") { res ->
            when (res) {
                PermissionRequest.RESOURCE_VIDEO_CAPTURE -> cameraLabel
                PermissionRequest.RESOURCE_AUDIO_CAPTURE -> micLabel
                PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID -> mediaLabel
                else -> res
            }
        }
    }
    AlertDialog(
        onDismissRequest = { onDeny(false) },
        title = { Text(stringResource(R.string.browser_permission_title)) },
        text = {
            Column {
                Text(stringResource(R.string.browser_permission_message, permission.origin, label))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .clickable { rememberChoice = !rememberChoice },
                ) {
                    Checkbox(
                        checked = rememberChoice,
                        onCheckedChange = { rememberChoice = it },
                    )
                    Text(text = stringResource(R.string.browser_remember_choice))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onAllow(androidPermissions, rememberChoice) }) {
                Text(stringResource(R.string.browser_allow))
            }
        },
        dismissButton = {
            TextButton(onClick = { onDeny(rememberChoice) }) {
                Text(stringResource(R.string.browser_deny))
            }
        },
    )
}

@Composable
internal fun GeolocationDialog(
    request: BrowserRequest.Geolocation,
    onAllow: () -> Unit,
    onDeny: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDeny,
        title = { Text(stringResource(R.string.browser_permission_title)) },
        text = { Text(stringResource(R.string.browser_location_message, request.origin)) },
        confirmButton = {
            TextButton(onClick = onAllow) {
                Text(stringResource(R.string.browser_allow))
            }
        },
        dismissButton = {
            TextButton(onClick = onDeny) {
                Text(stringResource(R.string.browser_deny))
            }
        },
    )
}

@Composable
internal fun NewDownloadDialog(
    request: BrowserRequest.Download,
    defaultThreads: Int,
    onStart: (fileName: String, threads: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var fileName by remember(request) {
        mutableStateOf(
            DownloadFileNameResolver.resolve(
                contentDisposition = request.contentDisposition,
                url = request.url,
                mimeType = request.mimeType,
            ),
        )
    }
    var threadCount by remember(request) { mutableIntStateOf(defaultThreads.coerceIn(1, 16)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.browser_new_download_title)) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text(stringResource(R.string.browser_download_filename)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.browser_download_threads, threadCount),
                    modifier = Modifier.padding(top = 12.dp),
                )
                Slider(
                    value = threadCount.toFloat(),
                    onValueChange = { threadCount = it.roundToInt().coerceIn(1, 16) },
                    valueRange = 1f..16f,
                    steps = 14,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onStart(fileName, threadCount) }) {
                Text(stringResource(R.string.browser_download_start))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.browser_cancel))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SiteInfoSheet(
    url: String,
    isIncognito: Boolean,
    securityState: SecurityState,
    sslErrorMessage: String?,
    blockedCount: Int,
    isSiteAdBlockEnabled: Boolean,
    isDesktopMode: Boolean,
    siteSetting: SiteSetting?,
    onToggleSiteAdBlock: () -> Unit,
    onToggleDesktopMode: () -> Unit,
    onUpdatePermission: (resource: String, policy: PermissionPolicy) -> Unit,
    onOpenSiteSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val securityLabel = when (securityState) {
        SecurityState.Secure -> stringResource(R.string.browser_secure)
        SecurityState.Insecure -> stringResource(R.string.browser_insecure)
        SecurityState.Error -> stringResource(R.string.browser_ssl_error_title)
        SecurityState.None -> ""
    }
    val securityIcon = when (securityState) {
        SecurityState.Secure -> Icons.Rounded.Lock
        SecurityState.Insecure -> Icons.Rounded.Info
        SecurityState.Error -> Icons.Rounded.Warning
        SecurityState.None -> Icons.Rounded.Public
    }
    val securityTint = when (securityState) {
        SecurityState.Secure -> QiStatusGreen
        SecurityState.Insecure -> QiStatusAmber
        SecurityState.Error -> MaterialTheme.colorScheme.error
        SecurityState.None -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val infoSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = infoSheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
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
                    SiteFavicon(
                        url = url,
                        isIncognito = isIncognito,
                        modifier = Modifier.size(22.dp),
                    ) {
                        Icon(
                            imageVector = securityIcon,
                            contentDescription = null,
                            tint = securityTint,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = UrlResolver.extractHost(url).ifBlank { url },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (securityLabel.isNotBlank()) {
                        Text(
                            text = securityLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = securityTint,
                        )
                    }
                }
            }
            if (!sslErrorMessage.isNullOrBlank()) {
                Text(
                    text = sslErrorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(onClick = onToggleSiteAdBlock),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = if (isSiteAdBlockEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.browser_site_adblock_label),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        text = pluralStringResource(R.plurals.browser_blocked_count, blockedCount, blockedCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = isSiteAdBlockEnabled,
                    onCheckedChange = { onToggleSiteAdBlock() },
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable {
                        onToggleDesktopMode()
                        onDismiss()
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.DesktopWindows,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.browser_desktop_mode),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = isDesktopMode,
                    onCheckedChange = {
                        onToggleDesktopMode()
                        onDismiss()
                    },
                )
            }

            SitePermissionSegmentedRow(
                label = stringResource(R.string.browser_perm_camera),
                value = siteSetting?.cameraPermission ?: PermissionPolicy.Ask,
                onChange = { onUpdatePermission(PermissionRequest.RESOURCE_VIDEO_CAPTURE, it) },
            )
            SitePermissionSegmentedRow(
                label = stringResource(R.string.browser_perm_microphone),
                value = siteSetting?.microphonePermission ?: PermissionPolicy.Ask,
                onChange = { onUpdatePermission(PermissionRequest.RESOURCE_AUDIO_CAPTURE, it) },
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                        onDismiss()
                        onOpenSiteSettings()
                    }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.browser_open_site_settings),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
private fun SitePermissionSegmentedRow(
    label: String,
    value: PermissionPolicy,
    onChange: (PermissionPolicy) -> Unit,
) {
    val options = listOf(
        PermissionPolicy.Ask to stringResource(R.string.browser_perm_ask),
        PermissionPolicy.Allow to stringResource(R.string.browser_allow),
        PermissionPolicy.Deny to stringResource(R.string.browser_deny),
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { idx, (policy, text) ->
                SegmentedButton(
                    selected = value == policy,
                    onClick = { onChange(policy) },
                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = options.size),
                ) {
                    Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
