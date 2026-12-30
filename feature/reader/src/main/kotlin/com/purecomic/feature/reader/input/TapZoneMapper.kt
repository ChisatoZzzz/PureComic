package com.purecomic.feature.reader.input

import com.purecomic.core.domain.model.ReaderMode
import com.purecomic.core.domain.model.TapZoneAction
import com.purecomic.core.domain.model.TapZonePreset
import com.purecomic.core.domain.model.defaultTapZoneSingleActions

object TapZoneMapper {
    const val GRID_SIZE = 3
    const val CELL_COUNT = 9

    /**
     * Maps normalized `[0f, 1f]` screen coordinates into row-major cell index `0..8`.
     */
    fun mapToCellIndex(normX: Float, normY: Float): Int {
        val col = (normX.coerceIn(0f, 0.9999f) * GRID_SIZE).toInt().coerceIn(0, GRID_SIZE - 1)
        val row = (normY.coerceIn(0f, 0.9999f) * GRID_SIZE).toInt().coerceIn(0, GRID_SIZE - 1)
        return row * GRID_SIZE + col
    }

    fun resolveAction(normX: Float, normY: Float, actions: List<TapZoneAction>): TapZoneAction {
        val idx = mapToCellIndex(normX, normY)
        return actions.getOrElse(idx) { TapZoneAction.TOGGLE_MENU }
    }

    /**
     * Resolves a single-tap action according to the active [ReaderMode]:
     * - Webtoon mode disables all screen-tap paging/chapter switching to avoid accidental jumps.
     * - Paged modes (LTR / RTL) use the full 3x3 custom tap-zone grid.
     */
    fun resolveTapActionForMode(
        mode: ReaderMode,
        normX: Float,
        normY: Float,
        actions: List<TapZoneAction>,
    ): TapZoneAction = when (mode) {
        ReaderMode.WEBTOON -> TapZoneAction.TOGGLE_MENU
        ReaderMode.LTR, ReaderMode.RTL -> resolveAction(normX, normY, actions)
    }

    fun presetActions(preset: TapZonePreset): List<TapZoneAction> = defaultTapZoneSingleActions(preset)

    fun presetLabel(preset: TapZonePreset): String = when (preset) {
        TapZonePreset.LEFT_CENTER_RIGHT -> "左中右"
        TapZonePreset.TOP_CENTER_BOTTOM -> "上中下"
        TapZonePreset.MANGA_RTL -> "日漫反向"
    }

    fun actionLabel(action: TapZoneAction): String = when (action) {
        TapZoneAction.PREV_PAGE -> "上一页"
        TapZoneAction.NEXT_PAGE -> "下一页"
        TapZoneAction.TOGGLE_MENU -> "呼出菜单"
        TapZoneAction.PREV_CHAPTER -> "上一章"
        TapZoneAction.NEXT_CHAPTER -> "下一章"
        TapZoneAction.TOGGLE_AUTO_READ -> "自动阅读"
        TapZoneAction.TOGGLE_DIRECTION -> "切换方向"
        TapZoneAction.NONE -> "无动作"
    }
}
