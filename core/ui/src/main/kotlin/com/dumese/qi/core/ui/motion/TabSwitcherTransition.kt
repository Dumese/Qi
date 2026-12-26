package com.dumese.qi.core.ui.motion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect as AndroidRect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.Window
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

/**
 * Coordinates Chrome-style shared-element shrink/expand transitions between
 * the browser viewport and the corresponding tab card in the 2-column grid.
 */
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

@Stable
class TabSwitcherTransitionController {
    var activeTransition by mutableStateOf<TabTransitionSpec?>(null)
        private set

    val cardRects = mutableStateMapOf<String, Rect>()

    // In-memory viewport snapshots keyed by tabId so NTP cards render real content during
    // shrink/expand and inside the grid (never written to disk).
    val previewSnapshots = mutableStateMapOf<String, Bitmap>()

    private val isTabsMounted = MutableStateFlow(false)

    fun markTabsEntered() {
        isTabsMounted.value = true
    }

    fun markTabsExited() {
        isTabsMounted.value = false
    }

    suspend fun awaitTabsExited() {
        isTabsMounted.first { !it }
    }

    fun registerCardRect(tabId: String, rect: Rect) {
        if (rect.width > 0f && rect.height > 0f) {
            cardRects[tabId] = rect
        }
    }

    fun savePreviewSnapshot(tabId: String, bitmap: Bitmap?) {
        if (bitmap != null) {
            previewSnapshots[tabId] = bitmap
        }
    }

    /**
     * 在 PixelCopy 异步回调完成后原地刷新当前过渡帧的位图，不重置动画 token。
     */
    fun updateSnapshot(tabId: String, bitmap: Bitmap?) {
        if (bitmap == null) return
        previewSnapshots[tabId] = bitmap
        val current = activeTransition
        if (current != null && current.tabId == tabId) {
            activeTransition = current.copy(bitmap = bitmap)
        }
    }

    fun clearPreviewSnapshot(tabId: String) {
        previewSnapshots.remove(tabId)
    }

    fun startShrink(spec: TabTransitionSpec) {
        activeTransition = spec
    }

    fun startExpand(spec: TabTransitionSpec) {
        activeTransition = spec
    }

    fun finish() {
        activeTransition = null
    }
}

data class TabTransitionSpec(
    val tabId: String,
    val isShrinking: Boolean,
    val isIncognito: Boolean,
    val isNewTab: Boolean,
    val title: String,
    val url: String = "",
    val bitmap: Bitmap?,
    val fullRect: Rect,
    val cardRect: Rect,
    val isNewFromPlus: Boolean = false,
    val displayedTabCount: Int = 1,
    val onMidTransition: (() -> Unit)? = null,
    val token: Long = System.nanoTime(),
)

val LocalTabSwitcherTransition = compositionLocalOf<TabSwitcherTransitionController?> { null }

/**
 * Computes the exact fallback grid card rect matching TabsNavigation's LazyVerticalGrid geometry
 * so the very first shrink animation lands pixel-accurately before the grid has ever been laid out.
 */
fun estimateTabCardRect(
    indexInSection: Int,
    screenWidthPx: Float,
    statusBarHeightPx: Float,
    density: Density,
): Rect = with(density) {
    val outerPad = 12.dp.toPx()
    val gap = 12.dp.toPx()
    val minCardWidth = 160.dp.toPx()
    val topBarHeight = 56.dp.toPx()
    val topGridPad = 8.dp.toPx()
    val availableWidth = (screenWidthPx - outerPad * 2f).coerceAtLeast(1f)
    val columnCount = ((availableWidth + gap) / (minCardWidth + gap)).toInt().coerceAtLeast(1)
    val cardWidth = ((availableWidth - gap * (columnCount - 1)) / columnCount).coerceAtLeast(1f)
    val cardHeight = cardWidth / 0.75f
    val safeIndex = indexInSection.coerceAtLeast(0)
    val col = safeIndex % columnCount
    val row = safeIndex / columnCount
    val left = outerPad + col * (cardWidth + gap)
    val top = statusBarHeightPx + topBarHeight + topGridPad + row * (cardHeight + gap)
    Rect(left = left, top = top, right = left + cardWidth, bottom = top + cardHeight)
}

/**
 * 优先使用 PixelCopy 异步从硬件窗口 Surface 抓取 [topCropPx] 以下的视口缩略图，
 * 避免主线程同步执行软件绘制造成第 1 帧卡顿；仅保存在内存中，绝不落盘。
 * 若 [window] 为空或 PixelCopy 失败，则回退到 [captureViewportSnapshot]。
 */
fun captureViewportSnapshotAsync(
    window: Window?,
    rootView: View,
    topCropPx: Int,
    maxWidthPx: Int = 360,
    onCaptured: (Bitmap?) -> Unit,
) {
    val srcW = rootView.width
    val srcH = (rootView.height - topCropPx).coerceAtLeast(1)
    if (window == null || srcW <= 0 || srcH <= 0 || rootView.height <= 0) {
        onCaptured(captureViewportSnapshot(rootView, topCropPx, maxWidthPx))
        return
    }
    val location = IntArray(2)
    rootView.getLocationInWindow(location)
    val srcRect = AndroidRect(
        location[0],
        location[1] + topCropPx,
        location[0] + srcW,
        location[1] + rootView.height,
    )
    if (srcRect.width() <= 0 || srcRect.height() <= 0) {
        onCaptured(captureViewportSnapshot(rootView, topCropPx, maxWidthPx))
        return
    }
    val scale = (maxWidthPx.toFloat() / srcW.toFloat()).coerceAtMost(1f)
    val dstW = (srcW * scale).toInt().coerceAtLeast(1)
    val dstH = (srcH * scale).toInt().coerceAtLeast(1)
    val bitmap = try {
        Bitmap.createBitmap(dstW, dstH, Bitmap.Config.RGB_565)
    } catch (_: Throwable) {
        onCaptured(null)
        return
    }
    try {
        PixelCopy.request(
            window,
            srcRect,
            bitmap,
            { copyResult ->
                if (copyResult == PixelCopy.SUCCESS) {
                    onCaptured(bitmap)
                } else {
                    bitmap.recycle()
                    onCaptured(captureViewportSnapshot(rootView, topCropPx, maxWidthPx))
                }
            },
            Handler(Looper.getMainLooper()),
        )
    } catch (_: Throwable) {
        bitmap.recycle()
        onCaptured(captureViewportSnapshot(rootView, topCropPx, maxWidthPx))
    }
}

/**
 * Captures the software bitmap of the active viewport below [topCropPx] for the shrink transition.
 * Kept strictly in memory (never written to disk) so incognito tabs never leak to storage.
 */
fun captureViewportSnapshot(rootView: View, topCropPx: Int, maxWidthPx: Int = 360): Bitmap? {
    val srcW = rootView.width
    val srcH = (rootView.height - topCropPx).coerceAtLeast(1)
    if (srcW <= 0 || srcH <= 0) return null
    return try {
        val scale = (maxWidthPx.toFloat() / srcW.toFloat()).coerceAtMost(1f)
        val dstW = (srcW * scale).toInt().coerceAtLeast(1)
        val dstH = (srcH * scale).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.RGB_565)
        val canvas = Canvas(bitmap)
        canvas.scale(scale, scale)
        canvas.translate(0f, -topCropPx.toFloat())
        rootView.draw(canvas)
        bitmap
    } catch (_: Throwable) {
        null
    }
}
