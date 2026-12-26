package com.dumese.qi.core.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val DefaultTypography = Typography()

// 沿用系统默认字体，仅微调浏览器界面的字重与字距层级
val QiTypography = DefaultTypography.copy(
    titleSmall = DefaultTypography.titleSmall.copy(
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.1.sp,
    ),
    bodyLarge = DefaultTypography.bodyLarge.copy(
        lineHeight = 22.sp,
    ),
    bodyMedium = DefaultTypography.bodyMedium.copy(
        lineHeight = 19.sp,
    ),
    labelMedium = DefaultTypography.labelMedium.copy(
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.2.sp,
    ),
    labelSmall = DefaultTypography.labelSmall.copy(
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.2.sp,
    ),
)
