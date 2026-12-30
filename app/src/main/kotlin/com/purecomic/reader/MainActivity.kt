package com.purecomic.reader

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.purecomic.core.domain.model.UserPreferences
import com.purecomic.core.domain.repository.PreferencesRepository
import com.purecomic.reader.security.AppLockManager
import com.purecomic.reader.security.AppLockOverlay
import com.purecomic.reader.ui.navigation.PureComicNavHost
import com.purecomic.reader.ui.theme.PureComicTheme
import org.koin.android.ext.android.inject

class MainActivity : FragmentActivity() {
    private val preferencesRepository: PreferencesRepository by inject()
    private val appLockManager: AppLockManager by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val prefs by preferencesRepository.preferences.collectAsStateWithLifecycle(
                initialValue = UserPreferences(),
            )
            val isLocked by appLockManager.isLocked.collectAsStateWithLifecycle()

            LaunchedEffect(prefs.privacyScreenEnabled) {
                if (prefs.privacyScreenEnabled) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            PureComicTheme(themeMode = prefs.themeMode) {
                Box(modifier = Modifier.fillMaxSize()) {
                    PureComicNavHost()
                    if (isLocked) {
                        AppLockOverlay(
                            activity = this@MainActivity,
                            onUnlocked = { appLockManager.unlock() },
                        )
                    }
                }
            }
        }
    }
}
