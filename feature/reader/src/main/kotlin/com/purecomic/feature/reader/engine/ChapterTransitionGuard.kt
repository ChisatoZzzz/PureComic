package com.purecomic.feature.reader.engine

enum class BoundaryDirection {
    PREVIOUS,
    NEXT,
}

sealed interface BoundaryTransitionDecision {
    data class Switch(val targetChapterIndex: Int, val startAtEnd: Boolean) : BoundaryTransitionDecision
    data class BoundaryToast(val message: String) : BoundaryTransitionDecision
    data object Ignored : BoundaryTransitionDecision
}

/**
 * Prevents accidental auto-switches on initial layout open and multi-chapter bounce/skipping
 * via user-intent gating, in-flight mutex check, and configurable cooldown window.
 */
class ChapterTransitionGuard(
    private val cooldownMs: Long = DEFAULT_COOLDOWN_MS,
    private val clockMillis: () -> Long = System::currentTimeMillis,
) {
    private var lastTransitionMs: Long = Long.MIN_VALUE / 2
    private var lastBoundaryToastMs: Long = Long.MIN_VALUE / 2

    fun evaluate(
        direction: BoundaryDirection,
        userInitiated: Boolean,
        isSwitchingChapter: Boolean,
        currentChapterIndex: Int,
        chapterCount: Int,
        isReversed: Boolean = false,
    ): BoundaryTransitionDecision {
        if (isSwitchingChapter || currentChapterIndex !in 0 until chapterCount) {
            return BoundaryTransitionDecision.Ignored
        }
        if (direction == BoundaryDirection.PREVIOUS && !userInitiated) {
            return BoundaryTransitionDecision.Ignored
        }
        val now = clockMillis()
        if (now - lastTransitionMs < cooldownMs) {
            return BoundaryTransitionDecision.Ignored
        }
        val step = if (isReversed) -1 else 1
        return when (direction) {
            BoundaryDirection.NEXT -> {
                val target = currentChapterIndex + step
                if (target in 0 until chapterCount) {
                    lastTransitionMs = now
                    BoundaryTransitionDecision.Switch(target, startAtEnd = false)
                } else if (now - lastBoundaryToastMs >= cooldownMs) {
                    lastBoundaryToastMs = now
                    BoundaryTransitionDecision.BoundaryToast("已是最后一话")
                } else {
                    BoundaryTransitionDecision.Ignored
                }
            }
            BoundaryDirection.PREVIOUS -> {
                val target = currentChapterIndex - step
                if (target in 0 until chapterCount) {
                    lastTransitionMs = now
                    BoundaryTransitionDecision.Switch(target, startAtEnd = true)
                } else if (now - lastBoundaryToastMs >= cooldownMs) {
                    lastBoundaryToastMs = now
                    BoundaryTransitionDecision.BoundaryToast("已是第一话")
                } else {
                    BoundaryTransitionDecision.Ignored
                }
            }
        }
    }

    fun markManualSwitch() {
        lastTransitionMs = clockMillis()
    }

    companion object {
        const val DEFAULT_COOLDOWN_MS = 700L
    }
}
