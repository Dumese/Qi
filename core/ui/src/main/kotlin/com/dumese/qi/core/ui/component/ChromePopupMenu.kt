package com.dumese.qi.core.ui.component

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.dumese.qi.core.designsystem.theme.isQiDarkAppearance
import com.dumese.qi.core.designsystem.theme.QiShapes
import com.dumese.qi.core.designsystem.theme.qiElevatedOverlay


private val ChromePopupExitEasing = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)

/**
 * Chrome 145 / M3E 风格弹出菜单：入场接入 [MaterialTheme.motionScheme] 弹性动效，
 * 退场保持干脆收起，并统一浅/深色细描边以确保白色网页上的轮廓清晰度。
 */
@Composable
fun ChromePopupMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    minWidth: Dp = 188.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val visibleState = remember { MutableTransitionState(false) }
    visibleState.targetState = expanded
    if (!visibleState.currentState && !visibleState.targetState) return

    val transition = rememberTransition(visibleState, label = "chrome_popup_menu")
    val isEntering = visibleState.targetState
    val motionScheme = MaterialTheme.motionScheme

    val alpha by transition.animateFloat(
        transitionSpec = {
            if (targetState) motionScheme.fastEffectsSpec()
            else tween(durationMillis = 110, delayMillis = 15, easing = LinearEasing)
        },
        label = "popup_alpha",
    ) { if (it) 1f else 0f }

    val scaleX by transition.animateFloat(
        transitionSpec = {
            if (targetState) motionScheme.fastSpatialSpec()
            else tween(durationMillis = 150, easing = ChromePopupExitEasing)
        },
        label = "popup_scale_x",
    ) { if (it) 1f else if (isEntering) 0.72f else 0.78f }

    val scaleY by transition.animateFloat(
        transitionSpec = {
            if (targetState) motionScheme.fastSpatialSpec()
            else tween(durationMillis = 150, easing = ChromePopupExitEasing)
        },
        label = "popup_scale_y",
    ) { if (it) 1f else if (isEntering) 0.62f else 0.72f }

    val density = LocalDensity.current
    val slideOffsetPx = with(density) { (if (isEntering) -8.dp else -10.dp).toPx() }
    val offsetY by transition.animateFloat(
        transitionSpec = {
            if (targetState) motionScheme.fastSpatialSpec()
            else tween(durationMillis = 150, easing = ChromePopupExitEasing)
        },
        label = "popup_offset_y",
    ) { if (it) 0f else slideOffsetPx }

    var originX = remember { 0.92f }
    val darkAppearance = isQiDarkAppearance()
    val positionProvider = remember(density) {
        val marginPx = with(density) { 8.dp.roundToPx() }
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val alignRightX = anchorBounds.right - popupContentSize.width
                val x = if (alignRightX >= marginPx) {
                    originX = 0.92f
                    alignRightX.coerceAtMost(windowSize.width - popupContentSize.width - marginPx)
                } else {
                    originX = 0.08f
                    anchorBounds.left.coerceIn(marginPx, (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx))
                }
                val belowY = anchorBounds.bottom
                val y = if (belowY + popupContentSize.height + marginPx <= windowSize.height) {
                    belowY
                } else {
                    (anchorBounds.top - popupContentSize.height).coerceAtLeast(marginPx)
                }
                return IntOffset(x, y)
            }
        }
    }

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true),
    ) {
        Surface(
            modifier = modifier
                .graphicsLayer {
                    transformOrigin = TransformOrigin(originX, 0.05f)
                    this.alpha = alpha
                    this.scaleX = scaleX
                    this.scaleY = scaleY
                    translationY = offsetY
                },
            shape = QiShapes.Card,
            color = MaterialTheme.qiElevatedOverlay,
            shadowElevation = 8.dp,
            tonalElevation = 0.dp,
            border = BorderStroke(
                0.5.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(
                    alpha = if (darkAppearance) 0.6f else 0.4f,
                ),
            ),
        ) {
            Column(
                modifier = Modifier
                    .width(minWidth)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 6.dp),
                content = content,
            )
        }
    }
}

/**
 * 与 [ChromePopupMenu] 配套的菜单项。
 */
@Composable
fun ChromePopupMenuItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurface,
) {
    val defaultTint = MaterialTheme.colorScheme.onSurface
    val effectiveColor = if (enabled) tint else tint.copy(alpha = 0.38f)
    val iconTint = if (tint == defaultTint) MaterialTheme.colorScheme.onSurfaceVariant else tint
    val effectiveIconColor = if (enabled) iconTint else iconTint.copy(alpha = 0.38f)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = effectiveIconColor,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = effectiveColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
