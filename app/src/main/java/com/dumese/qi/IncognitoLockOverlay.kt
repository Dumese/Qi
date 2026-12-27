package com.dumese.qi

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.dumese.qi.core.designsystem.theme.QiTheme

private const val INCOGNITO_AUTHENTICATORS =
    BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL

internal fun canAuthenticateIncognitoLock(context: Context): Boolean {
    val manager = context.getSystemService(BiometricManager::class.java) ?: return false
    return manager.canAuthenticate(INCOGNITO_AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS
}

internal fun promptIncognitoUnlock(
    context: Context,
    title: String,
    subtitle: String,
    onUnlocked: () -> Unit,
) {
    if (!canAuthenticateIncognitoLock(context)) {
        onUnlocked()
        return
    }
    val cancellation = CancellationSignal()
    val prompt = BiometricPrompt.Builder(context)
        .setTitle(title)
        .setSubtitle(subtitle)
        .setAllowedAuthenticators(INCOGNITO_AUTHENTICATORS)
        .build()
    prompt.authenticate(
        cancellation,
        context.mainExecutor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                onUnlocked()
            }
        },
    )
}

/**
 * 离开应用后自动覆盖无痕页面的锁屏验证遮罩，支持生物识别/锁屏密码解锁或直接切回普通标签。
 */
@Composable
internal fun IncognitoLockOverlay(
    onUnlocked: () -> Unit,
    onSwitchToNormal: () -> Unit,
) {
    val context = LocalContext.current
    val promptTitle = stringResource(R.string.incognito_lock_prompt_title)
    val promptSubtitle = stringResource(R.string.incognito_lock_prompt_subtitle)
    BackHandler {}

    LaunchedEffect(Unit) {
        promptIncognitoUnlock(
            context = context,
            title = promptTitle,
            subtitle = promptSubtitle,
            onUnlocked = onUnlocked,
        )
    }

    QiTheme(incognito = true, syncSystemBars = true) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .statusBarsPadding()
                .navigationBarsPadding()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 360.dp)
                    .padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .background(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(32.dp),
                    )
                }
                Spacer(modifier = Modifier.height(20.dp))
                Text(
                    text = stringResource(R.string.incognito_lock_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.incognito_lock_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(28.dp))
                Button(
                    onClick = {
                        promptIncognitoUnlock(
                            context = context,
                            title = promptTitle,
                            subtitle = promptSubtitle,
                            onUnlocked = onUnlocked,
                        )
                    },
                ) {
                    Text(stringResource(R.string.incognito_lock_unlock))
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(onClick = onSwitchToNormal) {
                    Text(stringResource(R.string.incognito_lock_switch_normal))
                }
            }
        }
    }
}
