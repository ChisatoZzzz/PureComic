package com.purecomic.feature.reader.renderer

object ReaderLayoutMetrics {
    const val LANDSCAPE_AUTO_WIDE_THRESHOLD_DP = 600f
    const val LANDSCAPE_AUTO_RATIO = 0.58f
    const val LANDSCAPE_AUTO_MAX_WIDTH_DP = 680f
    const val LANDSCAPE_AUTO_NARROW_MIN_WIDTH_DP = 460f

    const val MIN_LANDSCAPE_PERCENT = 40
    const val MIN_PORTRAIT_PERCENT = 50
    const val MAX_WIDTH_PERCENT = 100

    const val DECODE_ZOOM_HEADROOM = 1.5f
    const val MIN_DECODE_WIDTH_PX = 720
    const val MAX_DECODE_WIDTH_PX = 2048

    fun isLandscape(screenWidthDp: Float, screenHeightDp: Float): Boolean =
        screenWidthDp > screenHeightDp

    fun computeWebtoonContentWidthDp(
        screenWidthDp: Float,
        screenHeightDp: Float,
        landscapeWidthPercent: Int,
        portraitWidthPercent: Int,
    ): Float {
        if (screenWidthDp <= 0f) return 0f
        return if (isLandscape(screenWidthDp, screenHeightDp)) {
            if (landscapeWidthPercent <= 0) {
                if (screenWidthDp >= LANDSCAPE_AUTO_WIDE_THRESHOLD_DP) {
                    (screenWidthDp * LANDSCAPE_AUTO_RATIO)
                        .coerceAtMost(LANDSCAPE_AUTO_MAX_WIDTH_DP)
                        .coerceAtMost(screenWidthDp)
                } else {
                    (screenWidthDp * LANDSCAPE_AUTO_RATIO)
                        .coerceAtLeast(minOf(screenWidthDp, LANDSCAPE_AUTO_NARROW_MIN_WIDTH_DP))
                        .coerceAtMost(screenWidthDp)
                }
            } else {
                val pct = landscapeWidthPercent.coerceIn(MIN_LANDSCAPE_PERCENT, MAX_WIDTH_PERCENT)
                screenWidthDp * (pct / 100f)
            }
        } else {
            val pct = portraitWidthPercent.coerceIn(MIN_PORTRAIT_PERCENT, MAX_WIDTH_PERCENT)
            screenWidthDp * (pct / 100f)
        }
    }

    fun computeWebtoonDecodeTargetWidthPx(
        contentWidthDp: Float,
        density: Float,
    ): Int {
        if (contentWidthDp <= 0f) return MIN_DECODE_WIDTH_PX
        return (contentWidthDp * density.coerceAtLeast(1f) * DECODE_ZOOM_HEADROOM)
            .toInt()
            .coerceIn(MIN_DECODE_WIDTH_PX, MAX_DECODE_WIDTH_PX)
    }
}
