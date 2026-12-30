package com.purecomic.reader.ui.detail

import com.purecomic.core.domain.model.Chapter
import com.purecomic.core.domain.model.ComicDetail
import com.purecomic.core.domain.model.DownloadTask
import com.purecomic.core.domain.model.ReadingProgress
import com.purecomic.reader.domain.SourceSearchEntry

data class DetailChapterItem(
    val canonicalIndex: Int,
    val chapter: Chapter,
)

data class DetailUiState(
    val workId: String? = null,
    val sourceId: String = "",
    val sourceName: String = "",
    val comicId: String = "",
    val detail: ComicDetail? = null,
    val displayedChapters: List<DetailChapterItem> = emptyList(),
    val selectedShuntIndex: Int = -1,
    val imageHeaders: Map<String, String> = emptyMap(),
    val isFavorite: Boolean = false,
    val isReverseOrder: Boolean = false,
    val isChapterGrid: Boolean = true,
    val progress: ReadingProgress? = null,
    val currentReadChapterIndex: Int? = null,
    val alignedChapterIndex: Int = 0,
    val chapterDownloads: Map<String, DownloadTask> = emptyMap(),
    val isDownloadSelectMode: Boolean = false,
    val selectedDownloadPaths: Set<String> = emptySet(),
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val isSwitchSheetVisible: Boolean = false,
    val isSearchingSwitchTargets: Boolean = false,
    val switchCandidates: List<SourceSearchEntry> = emptyList(),
)

sealed interface DetailUiIntent {
    data object Retry : DetailUiIntent
    data object ToggleFavorite : DetailUiIntent
    data object ToggleChapterOrder : DetailUiIntent
    data object ToggleChapterLayout : DetailUiIntent
    data object ToggleDownloadSelectMode : DetailUiIntent
    data class ToggleSelectDownloadChapter(val chapterPath: String) : DetailUiIntent
    data object SelectAllDownloadChapters : DetailUiIntent
    data object StartBatchDownload : DetailUiIntent
    data class DownloadSingleChapter(val chapter: Chapter) : DetailUiIntent
    data class SelectShunt(val index: Int) : DetailUiIntent
    data object OpenSwitchSource : DetailUiIntent
    data object DismissSwitchSource : DetailUiIntent
    data class SwitchToSource(val entry: SourceSearchEntry) : DetailUiIntent
    data class RecordChapterOpen(val chapter: Chapter, val preferredWorkId: String? = null) : DetailUiIntent
}

sealed interface DetailUiEffect {
    data class ShowMessage(val text: String) : DetailUiEffect
}
