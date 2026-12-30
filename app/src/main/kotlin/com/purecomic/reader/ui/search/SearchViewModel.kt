package com.purecomic.reader.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.purecomic.core.domain.error.CloudflareChallengeException
import com.purecomic.core.domain.repository.PreferencesRepository
import com.purecomic.reader.data.SourceRuntimeManager
import com.purecomic.reader.domain.AggregateSearchUseCase
import com.purecomic.reader.domain.AggregatedComic
import com.purecomic.reader.domain.SearchFilterOptions
import com.purecomic.reader.domain.SearchRelevanceScorer
import com.purecomic.reader.domain.SourceSearchProgress
import com.purecomic.reader.domain.SourceSearchStatus
import com.purecomic.reader.ui.cf.CloudflareChallengeCoordinator
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SearchViewModel(
    private val runtimeManager: SourceRuntimeManager,
    private val preferencesRepository: PreferencesRepository,
    private val searchUseCase: AggregateSearchUseCase,
    private val cfCoordinator: CloudflareChallengeCoordinator,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private val _effects = Channel<SearchUiEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    private var searchJob: Job? = null
    private var rerankJob: Job? = null
    private var rawAggregatedResults: List<AggregatedComic> = emptyList()

    var savedScrollIndex: Int = 0
        private set
    var savedScrollOffset: Int = 0
        private set

    init {
        viewModelScope.launch {
            runtimeManager.syncFromDatabase()
            val sources = runtimeManager.getEnabledSources()
            val headers = sources.associate { src ->
                src.id to runCatching { src.getImageHeaders("") }.getOrDefault(emptyMap())
            }
            _uiState.update {
                it.copy(
                    availableSources = sources.map { s -> SearchSourceOption(s.id, s.name) },
                    selectedSourceIds = sources.map { s -> s.id }.toSet(),
                    sourceHeaders = headers,
                )
            }
        }
        viewModelScope.launch {
            preferencesRepository.preferences.collect { prefs ->
                _uiState.update {
                    it.copy(history = prefs.searchHistory, concurrency = prefs.searchConcurrency)
                }
            }
        }
    }

    fun onIntent(intent: SearchUiIntent) {
        when (intent) {
            is SearchUiIntent.UpdateQuery -> _uiState.update { it.copy(query = intent.query) }
            SearchUiIntent.ExecuteSearch -> startSearch(_uiState.value.query)
            is SearchUiIntent.SearchFromHistory -> {
                _uiState.update { it.copy(query = intent.query) }
                startSearch(intent.query)
            }
            SearchUiIntent.ClearHistory -> viewModelScope.launch {
                preferencesRepository.update { it.copy(searchHistory = emptyList()) }
            }
            SearchUiIntent.CancelSearch -> {
                searchJob?.cancel()
                _uiState.update { it.copy(isSearching = false) }
            }
            SearchUiIntent.ToggleExactMatch -> {
                savedScrollIndex = 0
                savedScrollOffset = 0
                _uiState.update {
                    it.copy(
                        filters = it.filters.copy(exactTitleMatch = !it.filters.exactTitleMatch),
                        showAllExactOverride = false,
                        scrollResetNonce = it.scrollResetNonce + 1L,
                    )
                }
                applyRankingNow()
            }
            SearchUiIntent.ToggleAuthorOnly -> {
                savedScrollIndex = 0
                savedScrollOffset = 0
                _uiState.update {
                    it.copy(
                        filters = it.filters.copy(authorOnly = !it.filters.authorOnly),
                        showAllExactOverride = false,
                        scrollResetNonce = it.scrollResetNonce + 1L,
                    )
                }
                applyRankingNow()
            }
            SearchUiIntent.ExpandHiddenBroadResults -> {
                _uiState.update { it.copy(showAllExactOverride = true) }
                applyRankingNow()
            }
            SearchUiIntent.ToggleViewMode -> {
                savedScrollIndex = 0
                savedScrollOffset = 0
                _uiState.update {
                    it.copy(
                        viewMode = if (it.viewMode == SearchViewMode.AGGREGATED) {
                            SearchViewMode.BY_SOURCE
                        } else {
                            SearchViewMode.AGGREGATED
                        },
                        scrollResetNonce = it.scrollResetNonce + 1L,
                    )
                }
            }
            is SearchUiIntent.ToggleSourceFilter -> _uiState.update { state ->
                val updated = state.selectedSourceIds.toMutableSet().apply {
                    if (contains(intent.sourceId)) remove(intent.sourceId) else add(intent.sourceId)
                }
                state.copy(selectedSourceIds = updated)
            }
            SearchUiIntent.SelectAllSources -> _uiState.update { state ->
                state.copy(selectedSourceIds = state.availableSources.map { it.id }.toSet())
            }
            SearchUiIntent.ClearSelectedSources -> _uiState.update { it.copy(selectedSourceIds = emptySet()) }
            is SearchUiIntent.RetrySingleSource -> retrySingleSource(intent.sourceId)
            SearchUiIntent.RetryAllFailed -> _uiState.value.progressBySource.values
                .filter { it.status == SourceSearchStatus.FAILED }
                .forEach { retrySingleSource(it.sourceId) }
            is SearchUiIntent.VerifySourceCfAndRetry -> verifyAndRetrySource(intent.sourceId, intent.challenge)
            is SearchUiIntent.OpenSourceChooser -> _uiState.update { it.copy(chooserComic = intent.comic) }
            SearchUiIntent.DismissSourceChooser -> _uiState.update { it.copy(chooserComic = null) }
            is SearchUiIntent.SaveScrollPosition -> {
                savedScrollIndex = intent.index.coerceAtLeast(0)
                savedScrollOffset = intent.offset.coerceAtLeast(0)
            }
            is SearchUiIntent.MarkScrollResetHandled -> _uiState.update { s ->
                if (intent.nonce > s.lastHandledResetNonce) s.copy(lastHandledResetNonce = intent.nonce) else s
            }
        }
    }

    private fun startSearch(rawQuery: String) {
        val clean = rawQuery.trim()
        if (clean.isEmpty()) return
        val state = _uiState.value
        val targets = runtimeManager.getEnabledSources().filter { it.id in state.selectedSourceIds }
        if (targets.isEmpty()) {
            _effects.trySend(SearchUiEffect.ShowMessage("请先启用并勾选至少一个图源"))
            return
        }

        searchJob?.cancel()
        rerankJob?.cancel()
        rawAggregatedResults = emptyList()
        savedScrollIndex = 0
        savedScrollOffset = 0
        searchJob = viewModelScope.launch {
            preferencesRepository.update { prefs ->
                val merged = (listOf(clean) + prefs.searchHistory.filterNot { it == clean }).take(20)
                prefs.copy(searchHistory = merged)
            }
            _uiState.update {
                it.copy(
                    activeQuery = clean,
                    isSearching = true,
                    results = emptyList(),
                    hiddenBroadCount = 0,
                    showAllExactOverride = false,
                    progressBySource = emptyMap(),
                    scrollResetNonce = it.scrollResetNonce + 1L,
                )
            }
            try {
                val finalResults = searchUseCase.searchAll(
                    query = clean,
                    sources = targets,
                    concurrency = state.concurrency,
                    filters = SearchFilterOptions(),
                    onProgress = { progress ->
                        _uiState.update {
                            it.copy(progressBySource = it.progressBySource + (progress.sourceId to progress))
                        }
                    },
                    onPartialResults = { partial ->
                        rawAggregatedResults = partial
                        scheduleDebouncedRanking()
                    },
                )
                rerankJob?.cancel()
                rawAggregatedResults = finalResults
                applyRankingNow(isSearchingOverride = false)
            } finally {
                _uiState.update { it.copy(isSearching = false) }
            }
        }
    }

    private fun scheduleDebouncedRanking() {
        rerankJob?.cancel()
        rerankJob = viewModelScope.launch {
            delay(RERANK_DEBOUNCE_MS)
            applyRankingNow()
        }
    }

    private fun applyRankingNow(isSearchingOverride: Boolean? = null) {
        _uiState.update { current ->
            val ranked = SearchRelevanceScorer.filterAndRank(
                groups = rawAggregatedResults,
                query = current.activeQuery.ifBlank { current.query },
                filters = current.filters,
                showAllOverride = current.showAllExactOverride,
            )
            current.copy(
                results = ranked.visibleGroups,
                hiddenBroadCount = ranked.hiddenBroadCount,
                isSearching = isSearchingOverride ?: current.isSearching,
            )
        }
    }

    private fun retrySingleSource(sourceId: String) {
        val source = runtimeManager.getSource(sourceId) ?: return
        val state = _uiState.value
        val query = state.activeQuery.ifBlank { state.query }.trim()
        if (query.isEmpty()) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    progressBySource = it.progressBySource + (
                        sourceId to SourceSearchProgress(sourceId, source.name, SourceSearchStatus.RUNNING)
                        ),
                )
            }
            val (progress, entries) = searchUseCase.searchSingleSource(query, source, filters = SearchFilterOptions())
            if (entries.isNotEmpty()) {
                rawAggregatedResults = searchUseCase.mergeEntries(rawAggregatedResults, sourceId, entries)
            }
            _uiState.update { current ->
                val ranked = SearchRelevanceScorer.filterAndRank(
                    groups = rawAggregatedResults,
                    query = query,
                    filters = current.filters,
                    showAllOverride = current.showAllExactOverride,
                )
                current.copy(
                    progressBySource = current.progressBySource + (sourceId to progress),
                    results = ranked.visibleGroups,
                    hiddenBroadCount = ranked.hiddenBroadCount,
                )
            }
        }
    }

    private companion object {
        const val RERANK_DEBOUNCE_MS = 120L
    }

    private fun verifyAndRetrySource(sourceId: String, challenge: CloudflareChallengeException) {
        viewModelScope.launch {
            val verified = cfCoordinator.requestVerification(challenge)
            if (verified) {
                retrySingleSource(sourceId)
            } else {
                _effects.trySend(SearchUiEffect.ShowMessage("已取消验证"))
            }
        }
    }
}
