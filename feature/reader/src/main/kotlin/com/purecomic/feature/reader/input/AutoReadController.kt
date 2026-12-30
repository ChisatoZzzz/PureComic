package com.purecomic.feature.reader.input

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import com.purecomic.core.domain.model.ReaderMode
import kotlinx.coroutines.delay

/**
 * Drives automatic reading:
 * - Webtoon mode: smooth frame-paced vertical scrolling; switches to next chapter after sitting at bottom briefly.
 * - Paged modes (LTR/RTL): fixed-interval automatic page turning.
 */
@Composable
fun AutoReadController(
    isAutoReading: Boolean,
    isMenuVisible: Boolean,
    isZoomed: Boolean,
    readerMode: ReaderMode,
    speed: Int,
    continueChapter: Boolean,
    webtoonListState: LazyListState,
    hasNextChapter: Boolean,
    onAutoNextPage: () -> Unit,
    onAutoNextChapter: () -> Unit,
    onPauseAutoRead: () -> Unit,
) {
    val active = isAutoReading && !isMenuVisible && !isZoomed
    val clampedSpeed = speed.coerceIn(1, 10)

    LaunchedEffect(active, readerMode, clampedSpeed, continueChapter, hasNextChapter) {
        if (!active) return@LaunchedEffect
        if (readerMode == ReaderMode.WEBTOON) {
            val pxPerSecond = 80f + clampedSpeed * 55f
            var lastFrameNanos = 0L
            var stuckAtBottomMs = 0L
            while (true) {
                val frameNanos = withFrameNanos { it }
                if (lastFrameNanos == 0L) {
                    lastFrameNanos = frameNanos
                    continue
                }
                val dtSeconds = ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastFrameNanos = frameNanos
                val delta = pxPerSecond * dtSeconds
                val consumed = webtoonListState.scrollBy(delta)
                if (consumed < 0.5f) {
                    stuckAtBottomMs += (dtSeconds * 1000f).toLong()
                    if (stuckAtBottomMs >= 800L) {
                        if (continueChapter && hasNextChapter) {
                            onAutoNextChapter()
                            stuckAtBottomMs = 0L
                            delay(350L)
                        } else {
                            onPauseAutoRead()
                            break
                        }
                    }
                } else {
                    stuckAtBottomMs = 0L
                }
            }
        } else {
            val intervalMs = ((11 - clampedSpeed).coerceIn(1, 10)) * 1_000L
            while (true) {
                delay(intervalMs)
                onAutoNextPage()
            }
        }
    }
}
