package com.dumese.qi.core.ui.component

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp

/** 按站点 URL 读取本地缓存的 Favicon（由宿主在根部提供）。 */
fun interface FaviconProvider {
    fun get(url: String, isIncognito: Boolean): Bitmap?
}

val LocalFaviconProvider = compositionLocalOf<FaviconProvider?> { null }
val LocalFaviconVersion = compositionLocalOf { 0 }

/**
 * 渲染站点 Favicon；若缓存未命中则调用 [fallback]。
 */
@Composable
fun SiteFavicon(
    url: String,
    modifier: Modifier = Modifier,
    isIncognito: Boolean = false,
    shape: Shape = RoundedCornerShape(6.dp),
    fallback: @Composable () -> Unit,
) {
    val provider = LocalFaviconProvider.current
    val version = LocalFaviconVersion.current
    val bitmap = remember(provider, url, isIncognito, version) {
        if (url.isBlank()) null else provider?.get(url, isIncognito)
    }
    if (bitmap != null && !bitmap.isRecycled) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(shape),
        )
    } else {
        fallback()
    }
}
