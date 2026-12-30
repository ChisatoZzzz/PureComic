package com.purecomic.reader

import com.purecomic.reader.ui.common.AdaptiveGridCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveGridCalculatorTest {

    @Test
    fun autoCoverColumnsMatchPhoneAndTabletBreakpoints() {
        assertEquals(3, AdaptiveGridCalculator.computeCoverGridColumns(360f, 0))
        assertEquals(3, AdaptiveGridCalculator.computeCoverGridColumns(412f, 0))
        assertEquals(5, AdaptiveGridCalculator.computeCoverGridColumns(800f, 0))
        assertEquals(7, AdaptiveGridCalculator.computeCoverGridColumns(1100f, 0))
        assertEquals(8, AdaptiveGridCalculator.computeCoverGridColumns(1200f, 0))
        assertEquals(8, AdaptiveGridCalculator.computeCoverGridColumns(1600f, 0))
    }

    @Test
    fun fixedCoverColumnsRespectOverrideAndNarrowScreenGuard() {
        assertEquals(4, AdaptiveGridCalculator.computeCoverGridColumns(800f, 4))
        assertEquals(6, AdaptiveGridCalculator.computeCoverGridColumns(800f, 6))
        assertEquals(8, AdaptiveGridCalculator.computeCoverGridColumns(800f, 8))
        assertEquals(4, AdaptiveGridCalculator.computeCoverGridColumns(360f, 8))
        assertEquals(2, AdaptiveGridCalculator.computeCoverGridColumns(240f, 5))
    }

    @Test
    fun chapterGridColumnsScaleWithAvailableWidth() {
        assertEquals(3, AdaptiveGridCalculator.computeChapterGridColumns(360f))
        assertEquals(5, AdaptiveGridCalculator.computeChapterGridColumns(800f))
        assertEquals(7, AdaptiveGridCalculator.computeChapterGridColumns(1024f))
        assertEquals(8, AdaptiveGridCalculator.computeChapterGridColumns(1200f))
    }

    @Test
    fun searchGridUsesTwoColumnsAt700dpThreshold() {
        assertEquals(1, AdaptiveGridCalculator.computeSearchGridColumns(360f))
        assertEquals(1, AdaptiveGridCalculator.computeSearchGridColumns(699f))
        assertEquals(2, AdaptiveGridCalculator.computeSearchGridColumns(700f))
        assertEquals(2, AdaptiveGridCalculator.computeSearchGridColumns(1200f))
    }

    @Test
    fun orientationHelpersAndPrefetchBufferWorkCorrectly() {
        assertTrue(AdaptiveGridCalculator.isLandscapeLayout(1200f, 800f))
        assertFalse(AdaptiveGridCalculator.isLandscapeLayout(390f, 844f))
        assertEquals(4, AdaptiveGridCalculator.effectiveGridSetting(isLandscape = false, portraitSetting = 4, landscapeSetting = 7))
        assertEquals(7, AdaptiveGridCalculator.effectiveGridSetting(isLandscape = true, portraitSetting = 4, landscapeSetting = 7))
        assertEquals(6, AdaptiveGridCalculator.computeInfiniteScrollPrefetchBuffer(columns = 3, isGridMode = true))
        assertEquals(16, AdaptiveGridCalculator.computeInfiniteScrollPrefetchBuffer(columns = 8, isGridMode = true))
        assertEquals(4, AdaptiveGridCalculator.computeInfiniteScrollPrefetchBuffer(columns = 8, isGridMode = false))
    }
}
