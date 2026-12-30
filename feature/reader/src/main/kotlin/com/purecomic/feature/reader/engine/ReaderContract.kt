package com.purecomic.feature.reader.engine

import com.purecomic.core.domain.error.CloudflareChallengeException
import com.purecomic.core.domain.model.Chapter
import com.purecomic.core.domain.model.ReaderMode
import com.purecomic.core.domain.model.TapZoneAction
import com.purecomic.core.domain.model.TapZonePreset
import com.purecomic.core.domain.model.UserPreferences

data class ReaderPageItem(
    val index: Int,
    val rawUrl: String,
    val resolvedUrl: String?,
    val isLazy: Boolean,
    val headers: Map<String, String>,
    val isResolving: Boolean = false,
    val errorMessage: String? = null,
)

data class ReaderUiState(
    val workId: String = "",
    val sourceId: String = "",
    val comicId: String = "",
    val comicTitle: String = "",
    val chapters: List<Chapter> = emptyList(),
    val currentChapterIndex: Int = -1,
    val currentChapterPath: String = "",
    val currentChapterTitle: String = "",
    val highestReadChapterIndex: Int = -1,
    val pages: List<ReaderPageItem> = emptyList(),
    val webtoonItems: List<WebtoonStreamItem> = emptyList(),
    val webtoonWindowStartChapter: Int = -1,
    val webtoonWindowEndChapter: Int = -1,
    val webtoonScrollCompensation: WebtoonScrollCompensation? = null,
    val isLoadingPrevChapter: Boolean = false,
    val isLoadingNextChapter: Boolean = false,
    val currentPageIndex: Int = 0,
    val pageJumpTarget: Int? = null,
    val chapterJumpNonce: Int = 0,
    val isLoadingChapter: Boolean = true,
    val isAutoTransitioning: Boolean = false,
    val errorMessage: String? = null,
    val isMenuVisible: Boolean = false,
    val isTocVisible: Boolean = false,
    val isSettingsVisible: Boolean = false,
    val isTapZoneDialogVisible: Boolean = false,
    val isZoomed: Boolean = false,
    val isAutoReading: Boolean = false,
    val rememberModeForWork: Boolean = false,
    val isChapterOrderReversed: Boolean = false,
    val activeReaderMode: ReaderMode = ReaderMode.WEBTOON,
    val preferences: UserPreferences = UserPreferences(),
) {
    val stepDirection: Int get() = if (isChapterOrderReversed) -1 else 1
    val hasPrevChapter: Boolean
        get() = currentChapterIndex in chapters.indices && (currentChapterIndex - stepDirection) in chapters.indices
    val hasNextChapter: Boolean
        get() = currentChapterIndex in chapters.indices && (currentChapterIndex + stepDirection) in chapters.indices
    val hasMoreWebtoonPrev: Boolean
        get() = webtoonWindowStartChapter in chapters.indices && (webtoonWindowStartChapter - stepDirection) in chapters.indices
    val hasMoreWebtoonNext: Boolean
        get() = webtoonWindowEndChapter in chapters.indices && (webtoonWindowEndChapter + stepDirection) in chapters.indices
    val currentPage: ReaderPageItem? get() = pages.getOrNull(currentPageIndex)
}

sealed interface ReaderUiIntent {
    data object RetryChapter : ReaderUiIntent
    data class RetryPage(val pageIndex: Int) : ReaderUiIntent
    data class RetryWebtoonPage(val chapterPath: String, val pageIndex: Int) : ReaderUiIntent
    data class OnPageChanged(val pageIndex: Int) : ReaderUiIntent
    data class OnWebtoonPositionChanged(val flatIndex: Int, val userScrolled: Boolean) : ReaderUiIntent
    data class UpdateWebtoonDecodeWidth(val targetWidthPx: Int) : ReaderUiIntent
    data object ClearWebtoonCompensation : ReaderUiIntent
    data class JumpToPage(val pageIndex: Int) : ReaderUiIntent
    data class StepPage(val delta: Int, val fromAutoRead: Boolean = false) : ReaderUiIntent
    data class SwitchChapter(val chapterIndex: Int, val startAtEnd: Boolean = false, val notifyUser: Boolean = true) : ReaderUiIntent
    data class AutoBoundaryTransition(val direction: BoundaryDirection, val userInitiated: Boolean) : ReaderUiIntent
    data object NextChapter : ReaderUiIntent
    data object PrevChapter : ReaderUiIntent
    data object ToggleChapterOrder : ReaderUiIntent
    data object ToggleMenu : ReaderUiIntent
    data object DismissMenu : ReaderUiIntent
    data class SetTocVisible(val visible: Boolean) : ReaderUiIntent
    data class SetSettingsVisible(val visible: Boolean) : ReaderUiIntent
    data class SetTapZoneDialogVisible(val visible: Boolean) : ReaderUiIntent
    data class SetZoomed(val zoomed: Boolean) : ReaderUiIntent
    data object ToggleAutoRead : ReaderUiIntent
    data object PauseAutoRead : ReaderUiIntent
    data class ExecuteTapAction(val action: TapZoneAction, val fromHardwareKey: Boolean = false) : ReaderUiIntent
    data class SetReaderMode(val mode: ReaderMode) : ReaderUiIntent
    data class SetRememberModeForWork(val remember: Boolean) : ReaderUiIntent
    data object CycleReaderMode : ReaderUiIntent
    data class UpdatePreferences(val transform: (UserPreferences) -> UserPreferences) : ReaderUiIntent
    data class ApplyTapZonePreset(val preset: TapZonePreset) : ReaderUiIntent
    data class UpdateTapZoneAction(val isLongPress: Boolean, val cellIndex: Int, val action: TapZoneAction) : ReaderUiIntent
    data object OnLifecycleResume : ReaderUiIntent
    data object OnLifecyclePause : ReaderUiIntent
    data object FlushAndExit : ReaderUiIntent
    data object ClearPageJump : ReaderUiIntent
    data object RequestSaveCurrentPage : ReaderUiIntent
}

sealed interface ReaderUiEffect {
    data class ShowToast(val message: String) : ReaderUiEffect
    data class RequestCfVerify(val challenge: CloudflareChallengeException) : ReaderUiEffect
    data class SaveImageToGallery(val url: String, val headers: Map<String, String>, val suggestedName: String) : ReaderUiEffect
}
