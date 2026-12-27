package com.dumese.qi.feature.browser

import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest

/**
 * 在无痕模式下为子树内所有输入框附加 [EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING]，
 * 阻止系统/第三方输入法学习无痕搜索词与页内查找关键词。
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun IncognitoImeScope(
    isIncognito: Boolean,
    content: @Composable () -> Unit,
) {
    if (!isIncognito) {
        content()
        return
    }
    InterceptPlatformTextInput(
        interceptor = PlatformTextInputInterceptor { request, nextHandler ->
            val wrapped = PlatformTextInputMethodRequest { outAttributes ->
                val connection = request.createInputConnection(outAttributes)
                outAttributes.imeOptions =
                    outAttributes.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                connection
            }
            nextHandler.startInputMethod(wrapped)
        },
        content = content,
    )
}
