package com.purecomic.reader.security

import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

@Composable
fun AppLockOverlay(
    activity: FragmentActivity,
    onUnlocked: () -> Unit,
) {
    var errorHint by remember { mutableStateOf<String?>(null) }

    val triggerPrompt = remember(activity) {
        {
            errorHint = null
            val executor = ContextCompat.getMainExecutor(activity)
            val prompt = BiometricPrompt(
                activity,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        onUnlocked()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        errorHint = errString.toString()
                    }

                    override fun onAuthenticationFailed() {
                        errorHint = "验证失败，请重试"
                    }
                },
            )
            // Never call setNegativeButtonText when DEVICE_CREDENTIAL is included.
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle("解锁 PureComic")
                .setSubtitle("验证指纹、面容或设备锁屏凭据以继续阅读")
                .setAllowedAuthenticators(AppLockManager.ALLOWED_AUTHENTICATORS)
                .build()
            prompt.authenticate(info)
        }
    }

    LaunchedEffect(Unit) {
        triggerPrompt()
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                Icons.Outlined.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(56.dp),
            )
            Text("PureComic 已锁定", style = MaterialTheme.typography.headlineSmall)
            errorHint?.let { hint ->
                Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
            Button(onClick = triggerPrompt) {
                Text("立即验证解锁")
            }
        }
    }
}
