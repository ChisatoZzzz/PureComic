package com.purecomic.feature.reader.input

import android.app.Activity
import android.os.SystemClock
import android.view.KeyEvent
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import com.purecomic.core.domain.model.ReaderMode
import com.purecomic.core.domain.model.TapZoneAction

fun mapHardwareKeyEvent(
    keyCode: Int,
    volumeKeyPagingEnabled: Boolean,
    readerMode: ReaderMode,
): TapZoneAction? {
    val isRtl = readerMode == ReaderMode.RTL
    return when (keyCode) {
        KeyEvent.KEYCODE_VOLUME_UP -> if (volumeKeyPagingEnabled) TapZoneAction.PREV_PAGE else null
        KeyEvent.KEYCODE_VOLUME_DOWN -> if (volumeKeyPagingEnabled) TapZoneAction.NEXT_PAGE else null
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_PAGE_UP -> TapZoneAction.PREV_PAGE
        KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_SPACE -> TapZoneAction.NEXT_PAGE
        KeyEvent.KEYCODE_DPAD_LEFT -> if (isRtl) TapZoneAction.NEXT_PAGE else TapZoneAction.PREV_PAGE
        KeyEvent.KEYCODE_DPAD_RIGHT -> if (isRtl) TapZoneAction.PREV_PAGE else TapZoneAction.NEXT_PAGE
        KeyEvent.KEYCODE_BUTTON_L1 -> TapZoneAction.PREV_CHAPTER
        KeyEvent.KEYCODE_BUTTON_R1 -> TapZoneAction.NEXT_CHAPTER
        KeyEvent.KEYCODE_BUTTON_A -> TapZoneAction.NEXT_PAGE
        KeyEvent.KEYCODE_BUTTON_B -> TapZoneAction.TOGGLE_MENU
        else -> null
    }
}

/**
 * Wraps the host Activity's [Window.Callback] so mapped hardware keys (including Volume Up/Down)
 * are intercepted before Android adjusts system volume.
 */
@Composable
fun WindowKeyEventInterceptor(
    activity: Activity?,
    volumeKeyPagingEnabled: Boolean,
    readerMode: ReaderMode,
    onAction: (TapZoneAction) -> Unit,
) {
    val latestVolume by rememberUpdatedState(volumeKeyPagingEnabled)
    val latestMode by rememberUpdatedState(readerMode)
    val latestOnAction by rememberUpdatedState(onAction)

    DisposableEffect(activity) {
        val window = activity?.window ?: return@DisposableEffect onDispose {}
        val originalCallback = window.callback ?: return@DisposableEffect onDispose {}
        var lastDispatchMs = 0L
        val wrapper = object : Window.Callback by originalCallback {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                val mapped = mapHardwareKeyEvent(event.keyCode, latestVolume, latestMode)
                if (mapped != null) {
                    if (event.action == KeyEvent.ACTION_DOWN) {
                        val now = SystemClock.uptimeMillis()
                        if (now - lastDispatchMs >= MIN_KEY_INTERVAL_MS) {
                            lastDispatchMs = now
                            latestOnAction(mapped)
                        }
                    }
                    return true
                }
                return originalCallback.dispatchKeyEvent(event)
            }
        }
        window.callback = wrapper
        onDispose {
            if (window.callback === wrapper) {
                window.callback = originalCallback
            }
        }
    }
}

private const val MIN_KEY_INTERVAL_MS = 80L
