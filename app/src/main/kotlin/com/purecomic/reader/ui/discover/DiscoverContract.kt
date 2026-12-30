package com.purecomic.reader.ui.discover

import com.purecomic.core.domain.model.CategoryTab
import com.purecomic.core.domain.model.ComicSummary
import com.purecomic.core.domain.model.DiscoverPaginationMode

data class DiscoverSourceOption(
    val id: String,
    val name: String,
    val latencyMs: Long? = null,
)

data class DiscoverUiState(
    val sources: List<DiscoverSourceOption> = emptyList(),
    val selectedSourceId: String? = null,
    val categories: List<CategoryTab> = emptyList(),
    val selectedCategoryIndex: Int = 0,
    val items: List<ComicSummary> = emptyList(),
    val imageHeaders: Map<String, String> = emptyMap(),
    val page: Int = 1,
    val hasNextPage: Boolean = false,
    val paginationMode: DiscoverPaginationMode = DiscoverPaginationMode.INFINITE_SCROLL,
    val gridColumnsPortrait: Int = 0,
    val gridColumnsLandscape: Int = 0,
    val isGridMode: Boolean = true,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val scrollResetNonce: Long = 0L,
    val lastHandledResetNonce: Long = 0L,
    val errorMessage: String? = null,
)

sealed interface DiscoverUiIntent {
    data object RefreshSources : DiscoverUiIntent
    data class SelectSource(val sourceId: String) : DiscoverUiIntent
    data class SelectCategory(val index: Int) : DiscoverUiIntent
    data object LoadNextPage : DiscoverUiIntent
    data object LoadPreviousPage : DiscoverUiIntent
    data object Retry : DiscoverUiIntent
    data object ToggleLayout : DiscoverUiIntent
    data object TogglePaginationMode : DiscoverUiIntent
    data class SetGridColumns(val isLandscape: Boolean, val columns: Int) : DiscoverUiIntent
    data class SaveScrollPosition(val index: Int, val offset: Int) : DiscoverUiIntent
    data class MarkScrollResetHandled(val nonce: Long) : DiscoverUiIntent
}

sealed interface DiscoverUiEffect {
    data class ShowMessage(val text: String) : DiscoverUiEffect
}