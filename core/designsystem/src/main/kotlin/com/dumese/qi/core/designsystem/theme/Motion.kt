package com.dumese.qi.core.designsystem.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing

/** Material 3 Emphasized Motion 档位：起手利落、落点顺滑。 */
object QiMotion {
    const val MicroDurationMillis = 110
    const val StandardDurationMillis = 190
    const val EmphasizedEnterDurationMillis = 230
    const val EmphasizedExitDurationMillis = 160
    const val ColorTransitionDurationMillis = 220

    val MicroEasing = LinearEasing
    val StandardEasing = FastOutSlowInEasing
    val EmphasizedEnterEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
    val EmphasizedExitEasing = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)
}
