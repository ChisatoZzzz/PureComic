package com.purecomic.reader.security

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.purecomic.core.domain.repository.PreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Tracks foreground/background transitions via ProcessLifecycleOwner to enforce biometric / credential app lock.
 */
class AppLockManager(
    private val context: Context,
    private val preferencesRepository: PreferencesRepository,
) : DefaultLifecycleObserver {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _isLocked = MutableStateFlow(false)
    val isLocked: StateFlow<Boolean> = _isLocked.asStateFlow()

    @Volatile
    private var wentToBackground = true

    override fun onStop(owner: LifecycleOwner) {
        wentToBackground = true
    }

    override fun onStart(owner: LifecycleOwner) {
        scope.launch {
            val enabled = runCatching { preferencesRepository.preferences.first().appLockEnabled }.getOrDefault(false)
            if (!enabled) {
                _isLocked.value = false
                return@launch
            }
            if (!canAuthenticate(context)) {
                // Gracefully avoid trapping the user if OS screen lock was disabled later.
                _isLocked.value = false
                return@launch
            }
            if (wentToBackground) {
                _isLocked.value = true
                wentToBackground = false
            }
        }
    }

    fun unlock() {
        _isLocked.value = false
        wentToBackground = false
    }

    fun markUnlockedWithoutPrompt() {
        _isLocked.value = false
        wentToBackground = false
    }

    companion object {
        const val ALLOWED_AUTHENTICATORS = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

        fun canAuthenticate(context: Context): Boolean =
            BiometricManager.from(context).canAuthenticate(ALLOWED_AUTHENTICATORS) ==
                BiometricManager.BIOMETRIC_SUCCESS
    }
}
