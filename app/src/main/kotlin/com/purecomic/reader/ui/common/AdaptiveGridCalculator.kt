package com.purecomic.reader.ui.common

object AdaptiveGridCalculator {
    const val COVER_HORIZONTAL_PADDING_DP = 32f
    const val COVER_SPACING_DP = 10f
    const val COVER_TARGET_WIDTH_DP = 136f
    const val COVER_MIN_FIXED_CARD_WIDTH_DP = 68f

    const val CHAPTER_HORIZONTAL_PADDING_DP = 32f
    const val CHAPTER_SPACING_DP = 8f
    const val CHAPTER_TARGET_WIDTH_DP = 128f

    const val SEARCH_TWO_COLUMN_THRESHOLD_DP = 700f
    const val NAV_RAIL_THRESHOLD_DP = 840f

    val PORTRAIT_COLUMN_OPTIONS = listOf(0, 3, 4, 5, 6)
    val LANDSCAPE_COLUMN_OPTIONS = listOf(0, 3, 4, 5, 6, 7, 8)

    fun isLandscapeLayout(widthDp: Float, heightDp: Float): Boolean = widthDp > heightDp

    fun effectiveGridSetting(
        isLandscape: Boolean,
        portraitSetting: Int,
        landscapeSetting: Int,
    ): Int = if (isLandscape) landscapeSetting else portraitSetting

    fun computeCoverGridColumns(
        availableWidthDp: Float,
        columnSetting: Int = 0,
    ): Int {
        val usable = (availableWidthDp - COVER_HORIZONTAL_PADDING_DP).coerceAtLeast(0f)
        if (columnSetting <= 0) {
            return ((usable + COVER_SPACING_DP) / (COVER_TARGET_WIDTH_DP + COVER_SPACING_DP))
                .toInt()
                .coerceIn(3, 8)
        }
        val requested = columnSetting.coerceIn(2, 8)
        val maxReadable = ((usable + COVER_SPACING_DP) / (COVER_MIN_FIXED_CARD_WIDTH_DP + COVER_SPACING_DP))
            .toInt()
            .coerceIn(2, 8)
        return requested.coerceAtMost(maxReadable)
    }

    fun computeChapterGridColumns(availableWidthDp: Float): Int {
        val usable = (availableWidthDp - CHAPTER_HORIZONTAL_PADDING_DP).coerceAtLeast(0f)
        return ((usable + CHAPTER_SPACING_DP) / (CHAPTER_TARGET_WIDTH_DP + CHAPTER_SPACING_DP))
            .toInt()
            .coerceIn(3, 8)
    }

    fun computeSearchGridColumns(availableWidthDp: Float): Int =
        if (availableWidthDp >= SEARCH_TWO_COLUMN_THRESHOLD_DP) 2 else 1

    fun computeInfiniteScrollPrefetchBuffer(columns: Int, isGridMode: Boolean): Int =
        if (isGridMode) (columns.coerceAtLeast(1) * 2).coerceIn(4, 16) else 4

    fun columnSettingLabel(setting: Int, autoResolvedColumns: Int? = null): String =
        if (setting <= 0) {
            if (autoResolvedColumns != null) "自动（当前 $autoResolvedColumns 列）" else "自动"
        } else {
            "$setting 列"
        }
}
