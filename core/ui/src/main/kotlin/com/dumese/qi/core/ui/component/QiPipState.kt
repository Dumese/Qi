package com.dumese.qi.core.ui.component

import androidx.compose.runtime.compositionLocalOf

/** 当前 Activity 是否处于系统画中画（PiP）模式。 */
val LocalInPictureInPictureMode = compositionLocalOf { false }
