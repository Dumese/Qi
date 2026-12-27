package com.dumese.qi.core.ui.component

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dumese.qi.core.designsystem.theme.QiShapes
import com.dumese.qi.core.designsystem.theme.QiAvatarPaletteDark
import com.dumese.qi.core.designsystem.theme.QiAvatarPaletteLight
import com.dumese.qi.core.designsystem.theme.isQiDarkAppearance
import com.dumese.qi.core.designsystem.theme.qiCardContainer
import com.dumese.qi.core.designsystem.theme.qiPillContainer

enum class QiSiteAvatarStyle {
    List,
    TopSite,
    Media,
}

/**
 * 统一站点头像，合并书签、历史、站点设置、新标签页与媒体嗅探的各套实现。
 *
 * - List: 40dp、12dp 圆角；文件夹 primaryContainer，多选选中 primary。
 * - TopSite: 48dp 圆形；浅色 qiCardContainer + 0.5dp outlineVariant，深色 qiPillContainer。
 * - Media: 40dp、12dp 圆角；有缩略图时全铺裁切。
 */
@Composable
fun QiSiteAvatar(
    url: String,
    modifier: Modifier = Modifier,
    style: QiSiteAvatarStyle = QiSiteAvatarStyle.List,
    isIncognito: Boolean = false,
    isFolder: Boolean = false,
    isSelected: Boolean = false,
    fallbackIcon: ImageVector? = null,
    thumbnail: Bitmap? = null,
    contentDescription: String? = null,
) {
    val darkAppearance = isQiDarkAppearance()
    val containerShape = when (style) {
        QiSiteAvatarStyle.List, QiSiteAvatarStyle.Media -> QiShapes.Tile
        QiSiteAvatarStyle.TopSite -> CircleShape
    }
    val containerSize = when (style) {
        QiSiteAvatarStyle.TopSite -> 48.dp
        else -> 40.dp
    }
    val faviconProvider = LocalFaviconProvider.current
    val faviconVersion = LocalFaviconVersion.current
    val cachedFavicon = remember(faviconProvider, url, isIncognito, faviconVersion) {
        if (url.isBlank()) null else faviconProvider?.get(url, isIncognito)?.takeIf { !it.isRecycled }
    }
    val showsLetter = thumbnail == null && fallbackIcon == null && cachedFavicon == null
    val letterPalette = if (darkAppearance) QiAvatarPaletteDark else QiAvatarPaletteLight
    val containerColor = when {
        isSelected -> MaterialTheme.colorScheme.primary
        isFolder -> MaterialTheme.colorScheme.primaryContainer
        style == QiSiteAvatarStyle.TopSite && !darkAppearance -> MaterialTheme.qiCardContainer
        style == QiSiteAvatarStyle.List && showsLetter ->
            letterPalette[(hostOf(url).hashCode() and 0x7fffffff) % letterPalette.size]
        else -> MaterialTheme.qiPillContainer
    }
    val borderColor = when {
        style == QiSiteAvatarStyle.TopSite && !darkAppearance ->
            MaterialTheme.colorScheme.outlineVariant
        else -> null
    }

    Box(
        modifier = modifier
            .size(containerSize)
            .clip(containerShape)
            .background(containerColor, containerShape)
            .then(
                if (borderColor != null) {
                    Modifier.border(0.5.dp, borderColor, containerShape)
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        val bitmap = thumbnail
        when {
            isSelected -> Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(22.dp),
            )
            isFolder -> Icon(
                imageVector = Icons.Rounded.Folder,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(20.dp),
            )
            bitmap != null -> Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            else -> SiteFavicon(
                url = url,
                isIncognito = isIncognito,
                modifier = Modifier.size(if (style == QiSiteAvatarStyle.TopSite) 26.dp else 22.dp),
                shape = if (style == QiSiteAvatarStyle.TopSite) CircleShape else QiShapes.Favicon,
            ) {
                if (fallbackIcon != null) {
                    Icon(
                        imageVector = fallbackIcon,
                        contentDescription = contentDescription,
                        tint = if (style == QiSiteAvatarStyle.Media) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(20.dp),
                    )
                } else {
                    val initial = hostOf(url).firstOrNull { it.isLetterOrDigit() }
                        ?.uppercaseChar()?.toString() ?: "?"
                    Text(
                        text = initial,
                        style = if (style == QiSiteAvatarStyle.TopSite) {
                            MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        } else {
                            MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        },
                    )
                }
            }
        }
    }
}

private fun hostOf(url: String): String {
    val trimmed = url.trim()
    if (trimmed.isEmpty()) return ""
    val withoutScheme = trimmed.substringAfter("://", trimmed)
    val host = withoutScheme.substringBefore('/').substringBefore('?').substringBefore(':')
    return host.ifBlank { trimmed }
}
