package com.purecomic.reader.ui.search

import com.purecomic.core.domain.error.CloudflareChallengeException
import com.purecomic.reader.domain.AggregatedComic
import com.purecomic.reader.domain.SearchFilterOptions
import com.purecomic.reader.domain.SourceSearchProgress

data class SearchSourceOption(
    val id: String,
    val name: String,
)

enum class SearchViewMode {
    AGGREGATED,
    BY_SOURCE,
}

data class SearchUiState(
    val query: String = "",
    val activeQuery: String = "",
    val history: List<String> = emptyList(),
    val availableSources: List<SearchSourceOption> = emptyList(),
    val selectedSourceIds: Set<String> = emptySet(),
    val filters: SearchFilterOptions = SearchFilterOptions(),
    val viewMode: SearchViewMode = SearchViewMode.AGGREGATED,
    val concurrency: Int = 4,
    val isSearching: Boolean = false,
    val progressBySource: Map<String, SourceSearchProgress> = emptyMap(),
    val results: List<AggregatedComic> = emptyList(),
    val hiddenBroadCount: Int = 0,
    val showAllExactOverride: Boolean = false,
    val sourceHeaders: Map<String, Map<String, String>> = emptyMap(),
    val chooserComic: AggregatedComic? = null,
    val scrollResetNonce: Long = 0L,
    val lastHandledResetNonce: Long = 0L,
)

sealed interface SearchUiIntent {
    data class UpdateQuery(val query: String) : SearchUiIntent
    data object ExecuteSearch : SearchUiIntent
    data class SearchFromHistory(val query: String) : SearchUiIntent
    data object ClearHistory : SearchUiIntent
    data object CancelSearch : SearchUiIntent
    data object ToggleExactMatch : SearchUiIntent
    data object ToggleAuthorOnly : SearchUiIntent
    data object ExpandHiddenBroadResults : SearchUiIntent
    data object ToggleViewMode : SearchUiIntent
    data class ToggleSourceFilter(val sourceId: String) : SearchUiIntent
    data object SelectAllSources : SearchUiIntent
    data object ClearSelectedSources : SearchUiIntent
    data class RetrySingleSource(val sourceId: String) : SearchUiIntent
    data object RetryAllFailed : SearchUiIntent
    data class VerifySourceCfAndRetry(val sourceId: String, val challenge: CloudflareChallengeException) : SearchUiIntent
    data class OpenSourceChooser(val comic: AggregatedComic) : SearchUiIntent
    data object DismissSourceChooser : SearchUiIntent
    data class SaveScrollPosition(val index: Int, val offset: Int) : SearchUiIntent
    data class MarkScrollResetHandled(val nonce: Long) : SearchUiIntent
}

sealed interface SearchUiEffect {
    data class ShowMessage(val text: String) : SearchUiEffect
}
