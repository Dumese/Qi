package com.dumese.qi.core.designsystem.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

data class QiThemeConfig(
    val darkTheme: Boolean? = null,
    val dynamicColor: Boolean? = null,
)

val LocalQiThemeConfig = compositionLocalOf { QiThemeConfig() }

private val LightColorScheme = lightColorScheme(
    primary = QiBlue40,
    onPrimary = androidx.compose.ui.graphics.Color.White,
    primaryContainer = QiBlue90,
    onPrimaryContainer = QiBlue10,
    secondary = QiSlate40,
    onSecondary = androidx.compose.ui.graphics.Color.White,
    secondaryContainer = QiSlate90,
    onSecondaryContainer = QiSlate10,
    tertiary = QiTeal40,
    onTertiary = androidx.compose.ui.graphics.Color.White,
    tertiaryContainer = QiTeal90,
    onTertiaryContainer = QiTeal10,
)

private val DarkColorScheme = darkColorScheme(
    primary = QiBlue80,
    onPrimary = QiBlue20,
    primaryContainer = QiBlue30,
    onPrimaryContainer = QiBlue90,
    secondary = QiSlate80,
    onSecondary = QiSlate20,
    secondaryContainer = QiSlate30,
    onSecondaryContainer = QiSlate90,
    tertiary = QiTeal80,
    onTertiary = QiTeal20,
    tertiaryContainer = QiTeal30,
    onTertiaryContainer = QiTeal90,
)

val IncognitoColorScheme = darkColorScheme(
    primary = IncognitoPrimary,
    onPrimary = IncognitoOnPrimary,
    background = IncognitoBackground,
    onBackground = IncognitoOnSurface,
    surface = IncognitoSurface,
    onSurface = IncognitoOnSurface,
    surfaceVariant = IncognitoSurfaceVariant,
    onSurfaceVariant = IncognitoOnSurfaceVariant,
)

@Composable
fun QiTheme(
    darkTheme: Boolean = LocalQiThemeConfig.current.darkTheme ?: isSystemInDarkTheme(),
    dynamicColor: Boolean = LocalQiThemeConfig.current.dynamicColor ?: true,
    incognito: Boolean = false,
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

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !isDarkAppearance
            controller.isAppearanceLightNavigationBars = !isDarkAppearance
        }
    }

    CompositionLocalProvider(
        LocalQiThemeConfig provides QiThemeConfig(darkTheme = darkTheme, dynamicColor = dynamicColor),
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = QiTypography,
            content = content,
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
