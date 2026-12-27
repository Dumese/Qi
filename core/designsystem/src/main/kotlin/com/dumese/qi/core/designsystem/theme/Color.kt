package com.dumese.qi.core.designsystem.theme

import androidx.compose.ui.graphics.Color

/*
 * Qi 设计语言色板。
 *
 * 品牌回退色采用冷调中性灰阶，显式补全 M3 全部 surfaceContainer* / outline* Token，
 * 避免动态取色关闭后退回 Compose 默认的薰衣草紫灰。
 */

// region 品牌色
val QiBlue40 = Color(0xFF2B5EA7)
val QiBlue80 = Color(0xFFA9C7FF)
val QiBlue90 = Color(0xFFD6E3FF)
val QiBlue10 = Color(0xFF001B3E)
val QiBlue20 = Color(0xFF003063)
val QiBlue30 = Color(0xFF16468A)

val QiSlate40 = Color(0xFF535F70)
val QiSlate80 = Color(0xFFBBC7DB)
val QiSlate90 = Color(0xFFD7E3F7)
val QiSlate10 = Color(0xFF101C2B)
val QiSlate20 = Color(0xFF253140)
val QiSlate30 = Color(0xFF3B4858)

val QiTeal40 = Color(0xFF006A6A)
val QiTeal80 = Color(0xFF4DDADA)
val QiTeal90 = Color(0xFF9EF2F0)
val QiTeal10 = Color(0xFF002020)
val QiTeal20 = Color(0xFF003737)
val QiTeal30 = Color(0xFF004F4F)
// endregion

// region 中性色阶（浅色）
val QiLightBackground = Color(0xFFFAFBFD)
val QiLightOnBackground = Color(0xFF181C22)
val QiLightSurface = Color(0xFFFAFBFD)
val QiLightOnSurface = Color(0xFF181C22)
val QiLightSurfaceVariant = Color(0xFFE2E6ED)
val QiLightOnSurfaceVariant = Color(0xFF444B57)
val QiLightOutline = Color(0xFF747C8A)
val QiLightOutlineVariant = Color(0xFFC4CCD8)
val QiLightSurfaceContainerLowest = Color(0xFFFFFFFF)
val QiLightSurfaceContainerLow = Color(0xFFF4F6FA)
val QiLightSurfaceContainer = Color(0xFFEDF1F6)
val QiLightSurfaceContainerHigh = Color(0xFFE5EAF2)
val QiLightSurfaceContainerHighest = Color(0xFFDCE2EC)
val QiLightSurfaceBright = Color(0xFFFAFBFD)
val QiLightSurfaceDim = Color(0xFFD8DCE3)
// endregion

// region 中性色阶（深色）
val QiDarkBackground = Color(0xFF111419)
val QiDarkOnBackground = Color(0xFFE2E6EE)
val QiDarkSurface = Color(0xFF111419)
val QiDarkOnSurface = Color(0xFFE2E6EE)
val QiDarkSurfaceVariant = Color(0xFF414956)
val QiDarkOnSurfaceVariant = Color(0xFFB9C1CE)
val QiDarkOutline = Color(0xFF848D9B)
val QiDarkOutlineVariant = Color(0xFF3D4552)
val QiDarkSurfaceContainerLowest = Color(0xFF0B0E13)
val QiDarkSurfaceContainerLow = Color(0xFF181C23)
val QiDarkSurfaceContainer = Color(0xFF1E232B)
val QiDarkSurfaceContainerHigh = Color(0xFF272D37)
val QiDarkSurfaceContainerHighest = Color(0xFF313844)
val QiDarkSurfaceBright = Color(0xFF373C44)
val QiDarkSurfaceDim = Color(0xFF111419)
// endregion

// region 无痕固定炭灰色板
val IncognitoPrimary = Color(0xFFCFD4DE)
val IncognitoOnPrimary = Color(0xFF1F232A)
val IncognitoPrimaryContainer = Color(0xFF363B47)
val IncognitoOnPrimaryContainer = Color(0xFFE6EAF2)
val IncognitoSecondary = Color(0xFFB4BAC5)
val IncognitoOnSecondary = Color(0xFF25292F)
val IncognitoSecondaryContainer = Color(0xFF323640)
val IncognitoOnSecondaryContainer = Color(0xFFE0E4EC)
val IncognitoTertiary = Color(0xFFA7C8CC)
val IncognitoOnTertiary = Color(0xFF0F2C2E)
val IncognitoTertiaryContainer = Color(0xFF2C4044)
val IncognitoOnTertiaryContainer = Color(0xFFC6E8EA)
val IncognitoError = Color(0xFFF2B8B5)
val IncognitoOnError = Color(0xFF4A0000)
val IncognitoErrorContainer = Color(0xFF8C1D18)
val IncognitoOnErrorContainer = Color(0xFFF9DEDC)
val IncognitoBackground = Color(0xFF141518)
val IncognitoOnBackground = Color(0xFFE6E8EC)
val IncognitoSurface = Color(0xFF141518)
val IncognitoOnSurface = Color(0xFFE6E8EC)
val IncognitoSurfaceVariant = Color(0xFF3A3F47)
val IncognitoOnSurfaceVariant = Color(0xFFA8AEB8)
val IncognitoOutline = Color(0xFF7A808B)
val IncognitoOutlineVariant = Color(0xFF383C44)
val IncognitoSurfaceContainerLowest = Color(0xFF0E0F12)
val IncognitoSurfaceContainerLow = Color(0xFF1D1E22)
val IncognitoSurfaceContainer = Color(0xFF24262B)
val IncognitoSurfaceContainerHigh = Color(0xFF2D3036)
val IncognitoSurfaceContainerHighest = Color(0xFF373B42)
val IncognitoSurfaceBright = Color(0xFF383B42)
val IncognitoSurfaceDim = Color(0xFF141518)
// endregion

// region 语义状态色（Light / Dark & Incognito）
data class QiStatusColors(
    val success: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val danger: Color,
    val dangerContainer: Color,
    val onDangerContainer: Color,
    val neutral: Color,
    val neutralContainer: Color,
    val onNeutralContainer: Color,
)

val QiStatusColorsLight = QiStatusColors(
    success = Color(0xFF1E7E34),
    successContainer = Color(0xFFDFF5E4),
    onSuccessContainer = Color(0xFF0C4B1D),
    warning = Color(0xFFC66900),
    warningContainer = Color(0xFFFFF0D9),
    onWarningContainer = Color(0xFF5A2E00),
    danger = Color(0xFFBA1A1A),
    dangerContainer = Color(0xFFFFDAD6),
    onDangerContainer = Color(0xFF410002),
    neutral = Color(0xFF444B57),
    neutralContainer = Color(0xFFE5EAF2),
    onNeutralContainer = Color(0xFF444B57),
)

val QiStatusColorsDark = QiStatusColors(
    success = Color(0xFF7BD88F),
    successContainer = Color(0xFF163820),
    onSuccessContainer = Color(0xFFC6F6D0),
    warning = Color(0xFFFFB95E),
    warningContainer = Color(0xFF3D280C),
    onWarningContainer = Color(0xFFFFE0B5),
    danger = Color(0xFFFFB4AB),
    dangerContainer = Color(0xFF93000A),
    onDangerContainer = Color(0xFFFFDAD6),
    neutral = Color(0xFFB9C1CE),
    neutralContainer = Color(0xFF272D37),
    onNeutralContainer = Color(0xFFB9C1CE),
)
// endregion

// region 固定品牌与浏览器辅助色
// Logo 品牌色锁定，不受系统动态取色影响
val QiLogoRingLight = QiBlue40
val QiLogoDotLight = Color(0xFF00A6A6)
val QiLogoRingDark = QiBlue80
val QiLogoDotDark = QiTeal80

// 站点首字母低饱和双套色调
val QiAvatarPaletteLight = listOf(
    Color(0xFFD6E3FF),
    Color(0xFFD0F0E4),
    Color(0xFFFFE6C7),
    Color(0xFFF1DCF3),
    Color(0xFFFFE0DE),
    Color(0xFFD4EEF7),
)

val QiAvatarPaletteDark = listOf(
    Color(0xFF2A3B57),
    Color(0xFF1F4239),
    Color(0xFF4A3A22),
    Color(0xFF45304A),
    Color(0xFF4A2A2A),
    Color(0xFF22414D),
)
// endregion
