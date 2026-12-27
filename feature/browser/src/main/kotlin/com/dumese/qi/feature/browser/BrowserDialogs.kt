package com.dumese.qi.feature.browser

import android.Manifest
import android.graphics.Bitmap
import android.webkit.PermissionRequest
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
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
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dumese.qi.core.browser.BlockedRequestInfo
import com.dumese.qi.core.browser.BrowserRequest
import com.dumese.qi.core.browser.LongPressTargetType
import com.dumese.qi.core.browser.SecurityState
import com.dumese.qi.core.common.url.UrlResolver
import com.dumese.qi.core.designsystem.theme.qiStatusColors
import com.dumese.qi.core.designsystem.theme.tabularNumbers
import com.dumese.qi.core.download.DownloadFileNameResolver
import com.dumese.qi.core.model.PermissionPolicy
import com.dumese.qi.core.model.ProxyDomainPolicy
import com.dumese.qi.core.model.SiteSetting
import com.dumese.qi.core.designsystem.theme.QiShapes
import com.dumese.qi.core.designsystem.theme.qiPillContainer
import com.dumese.qi.core.ui.component.QiAlertDialog
import com.dumese.qi.core.ui.component.QiModalBottomSheet
import com.dumese.qi.core.ui.component.QiSegmentedButtonRow
import com.dumese.qi.core.ui.component.QiSiteAvatar
import com.dumese.qi.core.ui.component.QiSiteAvatarStyle
import com.dumese.qi.core.ui.component.SiteFavicon
import kotlin.math.roundToInt

@Composable
internal fun ExternalAppDialog(
    request: BrowserRequest.ExternalApp,
    onAllow: (alwaysAllow: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var alwaysAllow by remember(request) { mutableStateOf(false) }
    QiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.browser_external_app_title)) },
        text = {
            Column {
                Text(stringResource(R.string.browser_external_app_message, request.appLabel))
                if (request.allowRemember && !request.isIncognito && request.host.isNotBlank()) {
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
            FilledTonalButton(onClick = { onAllow(alwaysAllow) }) {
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
    onOpenInNewTab: (url: String, isIncognito: Boolean, select: Boolean) -> Unit,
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

    QiModalBottomSheet(onDismissRequest = onDismiss) {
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
                if (imageUrl != null && bmp != null && !bmp.isRecycled) {
                    QiSiteAvatar(
                        url = "",
                        style = QiSiteAvatarStyle.Media,
                        thumbnail = bmp,
                        fallbackIcon = Icons.Rounded.Image,
                    )
                } else {
                    QiSiteAvatar(
                        url = targetUrl,
                        isIncognito = request.isIncognito,
                        fallbackIcon = if (imageUrl != null) Icons.Rounded.Image else Icons.Rounded.Link,
                    )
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
                    if (request.isIncognito) {
                        SheetActionRow(Icons.Rounded.VisibilityOff, stringResource(R.string.browser_open_in_incognito_bg_tab)) {
                            onOpenInNewTab(targetUrl, true, false)
                        }
                        SheetActionRow(Icons.Rounded.Add, stringResource(R.string.browser_open_in_normal_tab)) {
                            onOpenInNewTab(targetUrl, false, true)
                        }
                    } else {
                        SheetActionRow(Icons.Rounded.Add, stringResource(R.string.browser_open_in_background_tab)) {
                            onOpenInNewTab(targetUrl, false, false)
                        }
                        SheetActionRow(Icons.Rounded.VisibilityOff, stringResource(R.string.browser_new_incognito_tab)) {
                            onOpenInNewTab(targetUrl, true, true)
                        }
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
                        onOpenInNewTab(imgUrl, request.isIncognito, true)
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
                    if (request.isIncognito) {
                        SheetActionRow(Icons.Rounded.VisibilityOff, stringResource(R.string.browser_open_in_incognito_bg_tab)) {
                            onOpenInNewTab(targetUrl, true, false)
                        }
                        SheetActionRow(Icons.Rounded.Add, stringResource(R.string.browser_open_in_normal_tab)) {
                            onOpenInNewTab(targetUrl, false, true)
                        }
                    } else {
                        SheetActionRow(Icons.Rounded.Add, stringResource(R.string.browser_open_in_background_tab)) {
                            onOpenInNewTab(targetUrl, false, false)
                        }
                        SheetActionRow(Icons.Rounded.VisibilityOff, stringResource(R.string.browser_new_incognito_tab)) {
                            onOpenInNewTab(targetUrl, true, true)
                        }
                    }
                    if (imgUrl != targetUrl) {
                        SheetActionRow(Icons.Rounded.Image, stringResource(R.string.browser_open_image)) {
                            onOpenInNewTab(imgUrl, request.isIncognito, true)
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
    QiAlertDialog(
        onDismissRequest = { onDeny(false) },
        title = { Text(stringResource(R.string.browser_permission_title)) },
        text = {
            Column {
                Text(stringResource(R.string.browser_permission_message, permission.origin, label))
                if (!permission.isIncognito) {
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
            }
        },
        confirmButton = {
            FilledTonalButton(onClick = { onAllow(androidPermissions, rememberChoice) }) {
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
    QiAlertDialog(
        onDismissRequest = onDeny,
        title = { Text(stringResource(R.string.browser_permission_title)) },
        text = { Text(stringResource(R.string.browser_location_message, request.origin)) },
        confirmButton = {
            FilledTonalButton(onClick = onAllow) {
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

@OptIn(ExperimentalMaterial3Api::class)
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
    val threadSliderState = remember(request, defaultThreads) {
        SliderState(
            value = defaultThreads.coerceIn(1, 16).toFloat(),
            steps = 14,
            trackRange = 1f..16f,
        )
    }
    val threadCount = threadSliderState.value.roundToInt().coerceIn(1, 16)
    QiModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.browser_new_download_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            OutlinedTextField(
                value = fileName,
                onValueChange = { fileName = it },
                label = { Text(stringResource(R.string.browser_download_filename)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            )
            Text(
                text = stringResource(R.string.browser_download_threads, threadCount),
                style = MaterialTheme.typography.bodyMedium.tabularNumbers(),
                modifier = Modifier.padding(top = 12.dp),
            )
            Slider(
                state = threadSliderState,
                onValueChange = { threadSliderState.value = it },
            )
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
                    Text(stringResource(R.string.browser_cancel))
                }
                Button(
                    enabled = fileName.isNotBlank(),
                    onClick = { onStart(fileName, threadCount) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.browser_download_start))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SiteInfoSheet(
    url: String,
    isIncognito: Boolean,
    securityState: SecurityState,
    sslErrorMessage: String?,
    blockedCount: Int,
    blockedRequests: List<BlockedRequestInfo> = emptyList(),
    isSiteAdBlockEnabled: Boolean,
    isDesktopMode: Boolean,
    siteSetting: SiteSetting?,
    currentProxyPolicy: ProxyDomainPolicy? = null,
    showProxyRouting: Boolean = false,
    onToggleSiteAdBlock: () -> Unit,
    onAllowBlockedHost: (String) -> Unit = {},
    onToggleDesktopMode: () -> Unit,
    onUpdateProxyPolicy: (ProxyDomainPolicy?) -> Unit = {},
    onUpdatePermission: (resource: String, policy: PermissionPolicy) -> Unit,
    onOpenSiteSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    var showBlockedDetails by remember(url) { mutableStateOf(false) }
    val distinctBlockedHosts = remember(blockedRequests) {
        blockedRequests.map { it.host }.distinct().take(12)
    }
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
        SecurityState.Secure -> MaterialTheme.qiStatusColors.success
        SecurityState.Insecure -> MaterialTheme.qiStatusColors.warning
        SecurityState.Error -> MaterialTheme.colorScheme.error
        SecurityState.None -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    QiModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(
                            color = MaterialTheme.qiPillContainer,
                            shape = QiShapes.Tile,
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
                        text = if (isIncognito) {
                            "${pluralStringResource(R.plurals.browser_blocked_count, blockedCount, blockedCount)} · ${stringResource(R.string.browser_site_adblock_incognito_note)}"
                        } else {
                            pluralStringResource(R.plurals.browser_blocked_count, blockedCount, blockedCount)
                        },
                        style = MaterialTheme.typography.bodySmall.tabularNumbers(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = isSiteAdBlockEnabled,
                    onCheckedChange = { onToggleSiteAdBlock() },
                )
            }

            if (distinctBlockedHosts.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 40.dp)
                        .clip(QiShapes.Tile)
                        .clickable { showBlockedDetails = !showBlockedDetails }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            R.string.browser_site_blocked_requests,
                            blockedCount.coerceAtLeast(distinctBlockedHosts.size),
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = if (showBlockedDetails) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                if (showBlockedDetails) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        distinctBlockedHosts.forEach { blockedHost ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 38.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = blockedHost,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = {
                                        onAllowBlockedHost(blockedHost)
                                        onDismiss()
                                    },
                                ) {
                                    Text(stringResource(R.string.browser_site_allow_host))
                                }
                            }
                        }
                    }
                }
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

            if (!isIncognito && showProxyRouting) {
                SiteProxyRoutingRow(
                    value = currentProxyPolicy,
                    onChange = onUpdateProxyPolicy,
                )
            }

            if (!isIncognito) {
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
                        .clip(QiShapes.Tile)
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
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
private fun SiteProxyRoutingRow(
    value: ProxyDomainPolicy?,
    onChange: (ProxyDomainPolicy?) -> Unit,
) {
    val options = listOf(null, ProxyDomainPolicy.Proxy, ProxyDomainPolicy.Direct)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.browser_site_proxy_rule),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        QiSegmentedButtonRow(
            options = options,
            selectedOption = value,
            onSelect = onChange,
            label = { policy ->
                when (policy) {
                    null -> stringResource(R.string.browser_site_proxy_follow)
                    ProxyDomainPolicy.Proxy -> stringResource(R.string.browser_site_proxy_force)
                    ProxyDomainPolicy.Direct -> stringResource(R.string.browser_site_proxy_direct)
                }
            },
        )
    }
}

@Composable
private fun SitePermissionSegmentedRow(
    label: String,
    value: PermissionPolicy,
    onChange: (PermissionPolicy) -> Unit,
) {
    val options = listOf(
        PermissionPolicy.Ask,
        PermissionPolicy.Allow,
        PermissionPolicy.Deny,
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        QiSegmentedButtonRow(
            options = options,
            selectedOption = value,
            onSelect = onChange,
            label = { policy ->
                when (policy) {
                    PermissionPolicy.Ask -> stringResource(R.string.browser_perm_ask)
                    PermissionPolicy.Allow -> stringResource(R.string.browser_allow)
                    PermissionPolicy.Deny -> stringResource(R.string.browser_deny)
                }
            },
        )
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
