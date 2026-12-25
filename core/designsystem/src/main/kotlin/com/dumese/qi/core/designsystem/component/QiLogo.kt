package com.dumese.qi.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dumese.qi.core.designsystem.theme.QiLogoDotDark
import com.dumese.qi.core.designsystem.theme.QiLogoDotLight
import com.dumese.qi.core.designsystem.theme.QiLogoRingDark
import com.dumese.qi.core.designsystem.theme.QiLogoRingLight

/**
 * Qi 品牌 Logo：开口圆环 + 圆点组成 “Q”，圆点同时是 i 的点。
 *
 * 图形与启动器图标（`ic_launcher_foreground.xml`）一致，用 Canvas 直接绘制，任意尺寸都清晰。
 * 默认使用固定品牌色，并根据当前主题的 surface 亮度自动切换浅色 / 深色版本，不受动态取色影响。
 *
 * @param size Logo 外接正方形的边长。
 * @param ringColor 圆环颜色，默认按主题取品牌蓝。
 * @param dotColor 圆点颜色，默认按主题取品牌青。
 * @param contentDescription 无障碍描述；为 null 时视为装饰性图形。
 */
@Composable
fun QiLogo(
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    ringColor: Color = QiLogoDefaults.ringColor(),
    dotColor: Color = QiLogoDefaults.dotColor(),
    contentDescription: String? = null,
) {
    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }
    Canvas(modifier = modifier.size(size).then(semanticsModifier)) {
        // 设计稿坐标系：图形外接框边长 52.5 个单位（见 docs/logo/qi-icon.svg）
        val unit = this.size.minDimension / LOGO_BOX
        val ringCenter = Offset(RING_CENTER * unit, RING_CENTER * unit)
        val ringRadius = RING_RADIUS * unit
        drawArc(
            color = ringColor,
            startAngle = GAP_END_ANGLE,
            sweepAngle = RING_SWEEP,
            useCenter = false,
            topLeft = Offset(ringCenter.x - ringRadius, ringCenter.y - ringRadius),
            size = Size(ringRadius * 2, ringRadius * 2),
            style = Stroke(width = RING_STROKE * unit, cap = StrokeCap.Round),
        )
        drawCircle(
            color = dotColor,
            radius = DOT_RADIUS * unit,
            center = Offset(DOT_CENTER * unit, DOT_CENTER * unit),
        )
    }
}

/** QiLogo 的默认配色。 */
object QiLogoDefaults {
    @Composable
    fun ringColor(): Color = if (isDarkSurface()) QiLogoRingDark else QiLogoRingLight

    @Composable
    fun dotColor(): Color = if (isDarkSurface()) QiLogoDotDark else QiLogoDotLight

    // 以实际 surface 亮度判断，兼容应用内强制深浅色与无痕配色
    @Composable
    private fun isDarkSurface(): Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f
}

// 以下常量由 100 单位设计稿平移（-22.5）得到：圆环外缘左上角对齐原点，圆点外缘贴右下角
private const val LOGO_BOX = 52.5f
private const val RING_CENTER = 24.5f
private const val RING_RADIUS = 20f
private const val RING_STROKE = 9f
private const val DOT_CENTER = 46f
private const val DOT_RADIUS = 6.5f

// 缺口居中于右下 45°，两侧各留 22°；圆环从 67° 顺时针画到 23°（+360°）
private const val GAP_END_ANGLE = 67f
private const val RING_SWEEP = 316f
