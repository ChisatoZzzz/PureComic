package com.purecomic.feature.reader.engine

import com.purecomic.core.domain.model.ReaderMode
import com.purecomic.core.domain.model.TapZoneAction
import com.purecomic.core.domain.model.UserPreferences
import com.purecomic.core.domain.repository.PreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal fun ReaderMode.displayLabel(): String = when (this) {
    ReaderMode.WEBTOON -> "卷纸条漫"
    ReaderMode.LTR -> "普通翻页"
    ReaderMode.RTL -> "日漫翻页"
}

internal fun ReaderMode.nextMode(): ReaderMode = when (this) {
    ReaderMode.WEBTOON -> ReaderMode.LTR
    ReaderMode.LTR -> ReaderMode.RTL
    ReaderMode.RTL -> ReaderMode.WEBTOON
}

internal fun isWorkChapterOrderReversed(
    prefs: UserPreferences,
    workId: String,
    sourceId: String,
    comicId: String,
): Boolean = workId in prefs.reversedChapterWorkIds || "$sourceId:$comicId" in prefs.reversedChapterWorkIds

internal fun persistWorkReversedOrder(
    scope: CoroutineScope,
    preferencesRepository: PreferencesRepository,
    workId: String,
    sourceId: String,
    comicId: String,
    reversed: Boolean,
) {
    val fallbackKey = "$sourceId:$comicId"
    scope.launch {
        preferencesRepository.update { p ->
            val nextSet = p.reversedChapterWorkIds.toMutableSet().apply {
                if (reversed) {
                    add(workId)
                } else {
                    remove(workId)
                    remove(fallbackKey)
                }
            }
            p.copy(reversedChapterWorkIds = nextSet)
        }
    }
}

internal fun sanitizeTapActionForMode(
    mode: ReaderMode,
    action: TapZoneAction,
    fromHardwareKey: Boolean,
): TapZoneAction {
    if (mode == ReaderMode.WEBTOON && !fromHardwareKey) {
        return when (action) {
            TapZoneAction.PREV_PAGE,
            TapZoneAction.NEXT_PAGE,
            TapZoneAction.PREV_CHAPTER,
            TapZoneAction.NEXT_CHAPTER,
            -> TapZoneAction.TOGGLE_MENU
            else -> action
        }
    }
    return action
}

internal fun buildSavePageEffect(state: ReaderUiState): ReaderUiEffect? {
    val page = state.currentPage ?: return null
    val url = page.resolvedUrl
    if (url.isNullOrBlank()) return ReaderUiEffect.ShowToast("当前页尚未加载完成")
    val safeTitle = state.comicTitle.ifBlank { "comic" }.replace(Regex("[\\\\/:*?\"<>|]"), "_")
    val name = "${safeTitle}_c${state.currentChapterIndex + 1}_p${page.index + 1}.jpg"
    return ReaderUiEffect.SaveImageToGallery(url, page.headers, name)
}

internal fun updateTapZonePreference(
    scope: CoroutineScope,
    preferencesRepository: PreferencesRepository,
    isLongPress: Boolean,
    cellIndex: Int,
    action: TapZoneAction,
) {
    if (cellIndex !in 0..8) return
    scope.launch {
        preferencesRepository.update { p ->
            if (isLongPress) {
                p.copy(tapZoneLongActions = p.tapZoneLongActions.toMutableList().apply { this[cellIndex] = action })
            } else {
                p.copy(tapZoneSingleActions = p.tapZoneSingleActions.toMutableList().apply { this[cellIndex] = action })
            }
        }
    }
}
