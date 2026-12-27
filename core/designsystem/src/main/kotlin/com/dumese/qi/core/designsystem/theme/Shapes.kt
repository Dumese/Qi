package com.dumese.qi.core.designsystem.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/**
 * Qi 全局圆角体系。全局只允许以下档位，禁止页面自行混用 12/16/20dp 卡片。
 */
object QiShapes {
    /** 分组列表卡片之间的相邻内角（配合 2dp 间距）。 */
    val SegmentInner = RoundedCornerShape(4.dp)

    /** 紧凑徽章、延迟胶囊。 */
    val Compact = RoundedCornerShape(8.dp)

    /** Favicon 与标签计数方框。 */
    val Favicon = RoundedCornerShape(6.dp)

    /** 40dp 列表前导图标底框。 */
    val Tile = RoundedCornerShape(12.dp)

    /** 标签切换器 + 按钮。 */
    val TabSwitcherPlus = RoundedCornerShape(14.dp)

    /** 标签缩略图卡片、弹出菜单、地图搜索结果浮卡。 */
    val Card = RoundedCornerShape(16.dp)

    /** Chrome 145 分组列表卡片外角、独立状态总览卡片。 */
    val GroupOuter = RoundedCornerShape(20.dp)

    /** ModalBottomSheet 顶部圆角、AlertDialog 容器、地图悬浮搜索条。 */
    val Sheet = RoundedCornerShape(28.dp)

    /** 地址胶囊、搜索框、快捷圆按钮。 */
    val Pill = CircleShape

    /** 下载进度条圆角。 */
    val Progress = RoundedCornerShape(3.dp)
}
