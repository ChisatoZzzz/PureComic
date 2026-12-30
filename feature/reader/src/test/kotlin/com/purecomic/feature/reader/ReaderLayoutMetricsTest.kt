package com.purecomic.feature.reader

import com.purecomic.feature.reader.renderer.ReaderLayoutMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderLayoutMetricsTest {

    @Test
    fun landscapeSmartAutoAppliesRatioCapAndNarrowFloor() {
        assertTrue(ReaderLayoutMetrics.isLandscape(1000f, 640f))
        assertEquals(580f, ReaderLayoutMetrics.computeWebtoonContentWidthDp(1000f, 640f, 0, 100), 0.01f)
        assertEquals(680f, ReaderLayoutMetrics.computeWebtoonContentWidthDp(1280f, 800f, 0, 100), 0.01f)
        assertEquals(460f, ReaderLayoutMetrics.computeWebtoonContentWidthDp(580f, 360f, 0, 100), 0.01f)
        assertEquals(400f, ReaderLayoutMetrics.computeWebtoonContentWidthDp(400f, 300f, 0, 100), 0.01f)
    }

    @Test
    fun portraitDefaultsToFullWidth() {
        assertFalse(ReaderLayoutMetrics.isLandscape(360f, 800f))
        assertEquals(360f, ReaderLayoutMetrics.computeWebtoonContentWidthDp(360f, 800f, 0, 100), 0.01f)
        assertEquals(800f, ReaderLayoutMetrics.computeWebtoonContentWidthDp(800f, 1280f, 55, 100), 0.01f)
    }

    @Test
    fun manualPercentagesAndBoundsClampingWork() {
        assertEquals(450f, ReaderLayoutMetrics.computeWebtoonContentWidthDp(1000f, 640f, 45, 100), 0.01f)
        assertEquals(750f, ReaderLayoutMetrics.computeWebtoonContentWidthDp(1000f, 640f, 75, 100), 0.01f)
        assertEquals(1000f, ReaderLayoutMetrics.computeWebtoonContentWidthDp(1000f, 640f, 100, 100), 0.01f)
        assertEquals(400f, ReaderLayoutMetrics.computeWebtoonContentWidthDp(1000f, 640f, 15, 100), 0.01f)
        assertEquals(1000f, ReaderLayoutMetrics.computeWebtoonContentWidthDp(1000f, 640f, 130, 100), 0.01f)

        assertEquals(560f, ReaderLayoutMetrics.computeWebtoonContentWidthDp(800f, 1280f, 0, 70), 0.01f)
        assertEquals(400f, ReaderLayoutMetrics.computeWebtoonContentWidthDp(800f, 1280f, 0, 20), 0.01f)
        assertEquals(800f, ReaderLayoutMetrics.computeWebtoonContentWidthDp(800f, 1280f, 0, 150), 0.01f)
    }

    @Test
    fun decodeTargetWidthIncludesZoomHeadroomAndBounds() {
        assertEquals(2040, ReaderLayoutMetrics.computeWebtoonDecodeTargetWidthPx(680f, 2f))
        assertEquals(720, ReaderLayoutMetrics.computeWebtoonDecodeTargetWidthPx(200f, 1f))
        assertEquals(2048, ReaderLayoutMetrics.computeWebtoonDecodeTargetWidthPx(1200f, 2f))
    }
}
