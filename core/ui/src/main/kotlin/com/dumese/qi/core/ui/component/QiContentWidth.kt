package com.dumese.qi.core.ui.component

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 将单列内容限制在 [maxWidth] 内并水平居中，用于大屏与横屏适配。
 */
fun Modifier.qiMaxContentWidth(maxWidth: Dp = 640.dp): Modifier = layout { measurable, constraints ->
    if (constraints.maxWidth == Constraints.Infinity) {
        val placeable = measurable.measure(constraints)
        return@layout layout(placeable.width, placeable.height) {
            placeable.placeRelative(0, 0)
        }
    }
    val width = minOf(constraints.maxWidth, maxWidth.roundToPx())
    val placeable = measurable.measure(
        constraints.copy(
            minWidth = width,
            maxWidth = width,
        ),
    )
    val x = ((constraints.maxWidth - width) / 2).coerceAtLeast(0)
    layout(constraints.maxWidth, placeable.height) {
        placeable.placeRelative(x, 0)
    }
}
