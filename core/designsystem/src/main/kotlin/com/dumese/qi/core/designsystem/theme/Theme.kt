package com.dumese.qi.core.designsystem.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

/**
 * 主题配置。业务模块统一通过 [isQiDarkAppearance] 判断暗色状态，
 * 禁止自行计算 RGB 均值。
 */
data class QiThemeConfig(
    val darkTheme: Boolean? = null,
    val dynamicColor: Boolean? = null,
    val isDarkAppearance: Boolean = false,
    val incognito: Boolean = false,
)

val LocalQiThemeConfig = compositionLocalOf { QiThemeConfig() }

/** 语义表面角色，彻底消除深色模式下卡片比背景更暗的凹陷感。 */
@Immutable
data class QiSurfaceColors(
    val listBackdrop: Color,
    val cardContainer: Color,
    val cardSelected: Color,
    val elevatedOverlay: Color,
    val pillContainer: Color,
    val browserBarDefault: Color,
)

val LocalQiSurfaceColors = compositionLocalOf {
    QiSurfaceColors(
        listBackdrop = QiLightSurfaceContainer,
        cardContainer = QiLightSurfaceContainerLowest,
        cardSelected = QiSlate90,
        elevatedOverlay = QiLightSurfaceContainerLow,
        pillContainer = QiLightSurfaceContainerHigh,
        browserBarDefault = QiLightSurface,
    )
}

/** 语义状态色，收口 Success / Warning / Danger / Neutral。 */
@Immutable
data class QiExtendedColors(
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
) {
    companion object {
        fun from(status: QiStatusColors): QiExtendedColors = QiExtendedColors(
            success = status.success,
            successContainer = status.successContainer,
            onSuccessContainer = status.onSuccessContainer,
            warning = status.warning,
            warningContainer = status.warningContainer,
            onWarningContainer = status.onWarningContainer,
            danger = status.danger,
            dangerContainer = status.dangerContainer,
            onDangerContainer = status.onDangerContainer,
            neutral = status.neutral,
            neutralContainer = status.neutralContainer,
            onNeutralContainer = status.onNeutralContainer,
        )
    }
}

val LocalQiExtendedColors = compositionLocalOf {
    QiExtendedColors.from(QiStatusColorsLight)
}

val MaterialTheme.qiListBackdrop: Color
    @Composable get() = LocalQiSurfaceColors.current.listBackdrop

val MaterialTheme.qiCardContainer: Color
    @Composable get() = LocalQiSurfaceColors.current.cardContainer

val MaterialTheme.qiCardSelected: Color
    @Composable get() = LocalQiSurfaceColors.current.cardSelected

val MaterialTheme.qiElevatedOverlay: Color
    @Composable get() = LocalQiSurfaceColors.current.elevatedOverlay

val MaterialTheme.qiPillContainer: Color
    @Composable get() = LocalQiSurfaceColors.current.pillContainer

val MaterialTheme.qiBrowserBarDefault: Color
    @Composable get() = LocalQiSurfaceColors.current.browserBarDefault

val MaterialTheme.qiStatusColors: QiExtendedColors
    @Composable get() = LocalQiExtendedColors.current

/** 全项目唯一的暗色判断入口。 */
@Composable
fun isQiDarkAppearance(): Boolean {
    val config = LocalQiThemeConfig.current
    return if (config.isDarkAppearance) {
        true
    } else {
        MaterialTheme.colorScheme.surface.luminance() < 0.5f
    }
}

private val LightColorScheme = lightColorScheme(
    primary = QiBlue40,
    onPrimary = Color.White,
    primaryContainer = QiBlue90,
    onPrimaryContainer = QiBlue10,
    inversePrimary = QiBlue80,
    secondary = QiSlate40,
    onSecondary = Color.White,
    secondaryContainer = QiSlate90,
    onSecondaryContainer = QiSlate10,
    tertiary = QiTeal40,
    onTertiary = Color.White,
    tertiaryContainer = QiTeal90,
    onTertiaryContainer = QiTeal10,
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = QiLightBackground,
    onBackground = QiLightOnBackground,
    surface = QiLightSurface,
    onSurface = QiLightOnSurface,
    surfaceVariant = QiLightSurfaceVariant,
    onSurfaceVariant = QiLightOnSurfaceVariant,
    surfaceTint = QiBlue40,
    inverseSurface = Color(0xFF2E3138),
    inverseOnSurface = Color(0xFFF0F1F5),
    outline = QiLightOutline,
    outlineVariant = QiLightOutlineVariant,
    scrim = Color.Black,
    surfaceBright = QiLightSurfaceBright,
    surfaceContainer = QiLightSurfaceContainer,
    surfaceContainerHigh = QiLightSurfaceContainerHigh,
    surfaceContainerHighest = QiLightSurfaceContainerHighest,
    surfaceContainerLow = QiLightSurfaceContainerLow,
    surfaceContainerLowest = QiLightSurfaceContainerLowest,
    surfaceDim = QiLightSurfaceDim,
)

private val DarkColorScheme = darkColorScheme(
    primary = QiBlue80,
    onPrimary = QiBlue20,
    primaryContainer = QiBlue30,
    onPrimaryContainer = QiBlue90,
    inversePrimary = QiBlue40,
    secondary = QiSlate80,
    onSecondary = QiSlate20,
    secondaryContainer = QiSlate30,
    onSecondaryContainer = QiSlate90,
    tertiary = QiTeal80,
    onTertiary = QiTeal20,
    tertiaryContainer = QiTeal30,
    onTertiaryContainer = QiTeal90,
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = QiDarkBackground,
    onBackground = QiDarkOnBackground,
    surface = QiDarkSurface,
    onSurface = QiDarkOnSurface,
    surfaceVariant = QiDarkSurfaceVariant,
    onSurfaceVariant = QiDarkOnSurfaceVariant,
    surfaceTint = QiBlue80,
    inverseSurface = Color(0xFFE2E6EE),
    inverseOnSurface = Color(0xFF2E3138),
    outline = QiDarkOutline,
    outlineVariant = QiDarkOutlineVariant,
    scrim = Color.Black,
    surfaceBright = QiDarkSurfaceBright,
    surfaceContainer = QiDarkSurfaceContainer,
    surfaceContainerHigh = QiDarkSurfaceContainerHigh,
    surfaceContainerHighest = QiDarkSurfaceContainerHighest,
    surfaceContainerLow = QiDarkSurfaceContainerLow,
    surfaceContainerLowest = QiDarkSurfaceContainerLowest,
    surfaceDim = QiDarkSurfaceDim,
)

val IncognitoColorScheme = darkColorScheme(
    primary = IncognitoPrimary,
    onPrimary = IncognitoOnPrimary,
    primaryContainer = IncognitoPrimaryContainer,
    onPrimaryContainer = IncognitoOnPrimaryContainer,
    inversePrimary = IncognitoPrimary,
    secondary = IncognitoSecondary,
    onSecondary = IncognitoOnSecondary,
    secondaryContainer = IncognitoSecondaryContainer,
    onSecondaryContainer = IncognitoOnSecondaryContainer,
    tertiary = IncognitoTertiary,
    onTertiary = IncognitoOnTertiary,
    tertiaryContainer = IncognitoTertiaryContainer,
    onTertiaryContainer = IncognitoOnTertiaryContainer,
    error = IncognitoError,
    onError = IncognitoOnError,
    errorContainer = IncognitoErrorContainer,
    onErrorContainer = IncognitoOnErrorContainer,
    background = IncognitoBackground,
    onBackground = IncognitoOnBackground,
    surface = IncognitoSurface,
    onSurface = IncognitoOnSurface,
    surfaceVariant = IncognitoSurfaceVariant,
    onSurfaceVariant = IncognitoOnSurfaceVariant,
    surfaceTint = IncognitoPrimary,
    inverseSurface = IncognitoOnBackground,
    inverseOnSurface = IncognitoBackground,
    outline = IncognitoOutline,
    outlineVariant = IncognitoOutlineVariant,
    scrim = Color.Black,
    surfaceBright = IncognitoSurfaceBright,
    surfaceContainer = IncognitoSurfaceContainer,
    surfaceContainerHigh = IncognitoSurfaceContainerHigh,
    surfaceContainerHighest = IncognitoSurfaceContainerHighest,
    surfaceContainerLow = IncognitoSurfaceContainerLow,
    surfaceContainerLowest = IncognitoSurfaceContainerLowest,
    surfaceDim = IncognitoSurfaceDim,
)

/** 全局唯一允许的 6 档圆角 + M3E 形状映射。 */
val QiMaterialShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun QiTheme(
    darkTheme: Boolean = LocalQiThemeConfig.current.darkTheme ?: isSystemInDarkTheme(),
    dynamicColor: Boolean = LocalQiThemeConfig.current.dynamicColor ?: true,
    incognito: Boolean = false,
    syncSystemBars: Boolean = true,
    content: @Composable () -> Unit,
) {
    val isDarkAppearance = darkTheme || incognito
    val colorScheme = when {
        incognito -> IncognitoColorScheme
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    val surfaceColors = if (isDarkAppearance) {
        QiSurfaceColors(
            listBackdrop = colorScheme.surface,
            cardContainer = colorScheme.surfaceContainerLow,
            cardSelected = colorScheme.secondaryContainer,
            elevatedOverlay = colorScheme.surfaceContainer,
            pillContainer = colorScheme.surfaceContainerHigh,
            browserBarDefault = colorScheme.surface,
        )
    } else {
        QiSurfaceColors(
            listBackdrop = colorScheme.surfaceContainer,
            cardContainer = colorScheme.surfaceContainerLowest,
            cardSelected = colorScheme.secondaryContainer,
            elevatedOverlay = colorScheme.surfaceContainerLow,
            pillContainer = colorScheme.surfaceContainerHigh,
            browserBarDefault = colorScheme.surface,
        )
    }
    val statusBase = if (isDarkAppearance) QiStatusColorsDark else QiStatusColorsLight
    val extendedColors = QiExtendedColors.from(
        statusBase.copy(
            danger = colorScheme.error,
            dangerContainer = colorScheme.errorContainer,
            onDangerContainer = colorScheme.onErrorContainer,
            neutral = colorScheme.onSurfaceVariant,
            neutralContainer = colorScheme.surfaceContainerHigh,
            onNeutralContainer = colorScheme.onSurfaceVariant,
        ),
    )

    val view = LocalView.current
    if (!view.isInEditMode && syncSystemBars) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !isDarkAppearance
            controller.isAppearanceLightNavigationBars = !isDarkAppearance
        }
    }

    CompositionLocalProvider(
        LocalQiThemeConfig provides QiThemeConfig(
            darkTheme = darkTheme,
            dynamicColor = dynamicColor,
            isDarkAppearance = isDarkAppearance,
            incognito = incognito,
        ),
        LocalQiSurfaceColors provides surfaceColors,
        LocalQiExtendedColors provides extendedColors,
    ) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            typography = QiTypography,
            shapes = QiMaterialShapes,
            content = content,
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
