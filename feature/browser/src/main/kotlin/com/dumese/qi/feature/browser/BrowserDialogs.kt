package com.dumese.qi.feature.browser

import android.Manifest
import android.webkit.PermissionRequest
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dumese.qi.core.browser.BrowserRequest
import com.dumese.qi.core.browser.LongPressTargetType
import com.dumese.qi.core.browser.SecurityState
import com.dumese.qi.core.common.url.UrlResolver
import com.dumese.qi.core.download.DownloadFileNameResolver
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
    onOpenInNewTab: (url: String, isIncognito: Boolean) -> Unit,
    onCopyUrl: (url: String) -> Unit,
    onShareUrl: (url: String) -> Unit,
    onDownload: (url: String, isIncognito: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val targetUrl = request.url.ifBlank { request.imageUrl }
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
            Text(
                text = targetUrl,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
            when (request.type) {
                LongPressTargetType.Link -> {
                    SheetActionRow(stringResource(R.string.browser_new_tab)) {
                        onOpenInNewTab(targetUrl, request.isIncognito)
                    }
                    SheetActionRow(stringResource(R.string.browser_new_incognito_tab)) {
                        onOpenInNewTab(targetUrl, true)
                    }
                    SheetActionRow(stringResource(R.string.browser_copy)) {
                        onCopyUrl(targetUrl)
                    }
                    SheetActionRow(stringResource(R.string.browser_share)) {
                        onShareUrl(targetUrl)
                    }
                    SheetActionRow(stringResource(R.string.browser_download_link)) {
                        onDownload(targetUrl, request.isIncognito)
                    }
                }
                LongPressTargetType.Image -> {
                    val imgUrl = request.imageUrl.ifBlank { targetUrl }
                    SheetActionRow(stringResource(R.string.browser_open_image)) {
                        onOpenInNewTab(imgUrl, request.isIncognito)
                    }
                    SheetActionRow(stringResource(R.string.browser_save_image)) {
                        onDownload(imgUrl, request.isIncognito)
                    }
                    SheetActionRow(stringResource(R.string.browser_copy_image_link)) {
                        onCopyUrl(imgUrl)
                    }
                    SheetActionRow(stringResource(R.string.browser_share)) {
                        onShareUrl(imgUrl)
                    }
                }
                LongPressTargetType.ImageLink -> {
                    val imgUrl = request.imageUrl.ifBlank { targetUrl }
                    SheetActionRow(stringResource(R.string.browser_new_tab)) {
                        onOpenInNewTab(targetUrl, request.isIncognito)
                    }
                    SheetActionRow(stringResource(R.string.browser_new_incognito_tab)) {
                        onOpenInNewTab(targetUrl, true)
                    }
                    if (imgUrl != targetUrl) {
                        SheetActionRow(stringResource(R.string.browser_open_image)) {
                            onOpenInNewTab(imgUrl, request.isIncognito)
                        }
                    }
                    SheetActionRow(stringResource(R.string.browser_save_image)) {
                        onDownload(imgUrl, request.isIncognito)
                    }
                    SheetActionRow(stringResource(R.string.browser_copy)) {
                        onCopyUrl(targetUrl)
                    }
                    if (imgUrl != targetUrl) {
                        SheetActionRow(stringResource(R.string.browser_copy_image_link)) {
                            onCopyUrl(imgUrl)
                        }
                    }
                    SheetActionRow(stringResource(R.string.browser_share)) {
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
    securityState: SecurityState,
    blockedCount: Int,
    onDismiss: () -> Unit,
) {
    val securityLabel = when (securityState) {
        SecurityState.Secure -> stringResource(R.string.browser_secure)
        SecurityState.Insecure -> stringResource(R.string.browser_insecure)
        SecurityState.Error -> stringResource(R.string.browser_ssl_error_title)
        SecurityState.None -> ""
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
                .padding(horizontal = 24.dp, vertical = 12.dp),
        ) {
            Text(
                text = UrlResolver.extractHost(url).ifBlank { url },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(12.dp))
            if (securityLabel.isNotBlank()) {
                Text(
                    text = securityLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(6.dp))
            }
            Text(
                text = pluralStringResource(R.plurals.browser_blocked_count, blockedCount, blockedCount),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SheetActionRow(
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
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
