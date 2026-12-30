package com.purecomic.feature.reader

import com.purecomic.core.domain.model.TapZoneAction
import com.purecomic.core.domain.model.TapZonePreset
import com.purecomic.feature.reader.input.TapZoneMapper
import org.junit.Assert.assertEquals
import org.junit.Test

class TapZoneMapperTest {

    @Test
    fun mapsNormalizedCoordinatesToRowMajor3x3Grid() {
        assertEquals(0, TapZoneMapper.mapToCellIndex(0.0f, 0.0f))
        assertEquals(1, TapZoneMapper.mapToCellIndex(0.5f, 0.1f))
        assertEquals(2, TapZoneMapper.mapToCellIndex(0.99f, 0.1f))
        assertEquals(4, TapZoneMapper.mapToCellIndex(0.5f, 0.5f))
        assertEquals(6, TapZoneMapper.mapToCellIndex(0.1f, 0.9f))
        assertEquals(8, TapZoneMapper.mapToCellIndex(1.0f, 1.0f))
    }

    @Test
    fun resolvesPresetsAndCustomActions() {
        val lcr = TapZoneMapper.presetActions(TapZonePreset.LEFT_CENTER_RIGHT)
        assertEquals(TapZoneAction.PREV_PAGE, TapZoneMapper.resolveAction(0.1f, 0.5f, lcr))
        assertEquals(TapZoneAction.TOGGLE_MENU, TapZoneMapper.resolveAction(0.5f, 0.5f, lcr))
        assertEquals(TapZoneAction.NEXT_PAGE, TapZoneMapper.resolveAction(0.9f, 0.5f, lcr))

        val tcb = TapZoneMapper.presetActions(TapZonePreset.TOP_CENTER_BOTTOM)
        assertEquals(TapZoneAction.PREV_PAGE, TapZoneMapper.resolveAction(0.5f, 0.1f, tcb))
        assertEquals(TapZoneAction.TOGGLE_MENU, TapZoneMapper.resolveAction(0.5f, 0.5f, tcb))
        assertEquals(TapZoneAction.NEXT_PAGE, TapZoneMapper.resolveAction(0.5f, 0.9f, tcb))

        val rtl = TapZoneMapper.presetActions(TapZonePreset.MANGA_RTL)
        assertEquals(TapZoneAction.NEXT_PAGE, TapZoneMapper.resolveAction(0.1f, 0.5f, rtl))
        assertEquals(TapZoneAction.PREV_PAGE, TapZoneMapper.resolveAction(0.9f, 0.5f, rtl))
    }
}
