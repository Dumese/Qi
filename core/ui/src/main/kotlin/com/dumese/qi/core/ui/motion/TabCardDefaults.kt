package com.dumese.qi.core.ui.motion

import androidx.compose.ui.unit.dp
import com.dumese.qi.core.designsystem.theme.QiShapes

/** 标签卡片与转场浮层共享的几何常量，确保激活卡头与内嵌缩略图画框严格一致。 */
object QiTabCardDefaults {
    val CornerRadius = 16.dp
    val Shape = QiShapes.Card
    val HeaderHeight = 36.dp
    val ThumbnailInset = 4.dp
    val ThumbnailCornerRadius = 12.dp
    val ThumbnailShape = QiShapes.Tile
    val ActiveBorderWidth = 2.dp
    val InactiveBorderWidth = 1.dp
    val NewTabFromPlusCornerRadius = 12.dp
}
