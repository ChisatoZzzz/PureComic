package com.purecomic.reader.ui.bookshelf

import com.purecomic.core.domain.model.ReadingProgress
import com.purecomic.core.domain.model.Work

data class BookshelfItem(
    val work: Work,
    val activeSourceId: String,
    val activeComicId: String,
    val lastChapterTitle: String,
    val progress: ReadingProgress? = null,
    val headers: Map<String, String> = emptyMap(),
)

data class BookshelfUiState(
    val selectedTab: Int = 0,
    val isGridMode: Boolean = true,
    val isIncognito: Boolean = false,
    val gridColumnsPortrait: Int = 0,
    val gridColumnsLandscape: Int = 0,
    val favorites: List<BookshelfItem> = emptyList(),
    val history: List<BookshelfItem> = emptyList(),
)

sealed interface BookshelfUiIntent {
    data class SelectTab(val tab: Int) : BookshelfUiIntent
    data object ToggleLayout : BookshelfUiIntent
    data class TogglePin(val workId: String, val isPinned: Boolean) : BookshelfUiIntent
    data class RemoveFavorite(val workId: String) : BookshelfUiIntent
    data class SetGridColumns(val isLandscape: Boolean, val columns: Int) : BookshelfUiIntent
    data class SaveScrollPosition(val tab: Int, val index: Int, val offset: Int) : BookshelfUiIntent
}

sealed interface BookshelfUiEffect {
    data class ShowMessage(val text: String) : BookshelfUiEffect
}
