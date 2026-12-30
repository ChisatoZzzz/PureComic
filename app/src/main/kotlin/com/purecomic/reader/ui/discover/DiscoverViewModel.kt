package com.purecomic.reader.ui.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.purecomic.core.domain.model.DiscoverPaginationMode
import com.purecomic.core.domain.model.EngineType
import com.purecomic.core.domain.repository.PreferencesRepository
import com.purecomic.core.domain.repository.SourceRuleRepository
import com.purecomic.reader.data.SourceRuntimeManager
import com.purecomic.reader.ui.cf.CloudflareChallengeCoordinator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class DiscoverViewModel(
    private val sourceRuleRepository: SourceRuleRepository,
    private val preferencesRepository: PreferencesRepository,
    private val runtimeManager: SourceRuntimeManager,
    private val cfCoordinator: CloudflareChallengeCoordinator,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DiscoverUiState())
    val uiState: StateFlow<DiscoverUiState> = _uiState.asStateFlow()

    private val _effects = Channel<DiscoverUiEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    private var loadJob: Job? = null
    private var latestLatencies: Map<String, Long?> = emptyMap()
    private var persistedSourceId: String? = null

    var savedScrollIndex: Int = 0
        private set
    var savedScrollOffset: Int = 0
        private set

    init {
        viewModelScope.launch {
            val initialPrefs = preferencesRepository.preferences.first()
            persistedSourceId = initialPrefs.lastDiscoverSourceId
            _uiState.update {
                it.copy(
                    paginationMode = initialPrefs.discoverPaginationMode,
                    gridColumnsPortrait = initialPrefs.gridColumnsPortrait,
                    gridColumnsLandscape = initialPrefs.gridColumnsLandscape,
                )
            }

            launch {
                preferencesRepository.preferences.collect { prefs ->
                    persistedSourceId = prefs.lastDiscoverSourceId
                    _uiState.update {
                        it.copy(
                            paginationMode = prefs.discoverPaginationMode,
                            gridColumnsPortrait = prefs.gridColumnsPortrait,
                            gridColumnsLandscape = prefs.gridColumnsLandscape,
                        )
                    }
                }
            }
            sourceRuleRepository.observeEnabled().collect { enabledRules ->
                latestLatencies = enabledRules.associate { it.sourceId to it.latencyMs }
                runtimeManager.syncFromDatabase()
                refreshSources()
            }
        }
    }

    fun onIntent(intent: DiscoverUiIntent) {
        when (intent) {
            DiscoverUiIntent.RefreshSources -> viewModelScope.launch {
                runtimeManager.syncFromDatabase()
                refreshSources()
            }
            is DiscoverUiIntent.SelectSource -> selectSource(intent.sourceId, persist = true, resetScroll = true)
            is DiscoverUiIntent.SelectCategory -> loadCategory(intent.index, targetPage = 1, append = false, resetScroll = true)
            DiscoverUiIntent.LoadNextPage -> {
                val s = _uiState.value
                if (!s.isLoading && !s.isLoadingMore && s.hasNextPage) {
                    val append = s.paginationMode == DiscoverPaginationMode.INFINITE_SCROLL
                    loadCategory(s.selectedCategoryIndex, targetPage = s.page + 1, append = append, resetScroll = !append)
                }
            }
            DiscoverUiIntent.LoadPreviousPage -> {
                val s = _uiState.value
                if (!s.isLoading && !s.isLoadingMore && s.page > 1) {
                    loadCategory(s.selectedCategoryIndex, targetPage = s.page - 1, append = false, resetScroll = true)
                }
            }
            DiscoverUiIntent.Retry -> {
                val s = _uiState.value
                loadCategory(s.selectedCategoryIndex, targetPage = s.page.coerceAtLeast(1), append = false, resetScroll = false)
            }
            DiscoverUiIntent.ToggleLayout -> _uiState.update { it.copy(isGridMode = !it.isGridMode) }
            DiscoverUiIntent.TogglePaginationMode -> togglePaginationMode()
            is DiscoverUiIntent.SetGridColumns -> viewModelScope.launch {
                val sanitized = if (intent.columns <= 0) 0 else intent.columns.coerceIn(2, 8)
                preferencesRepository.update {
                    if (intent.isLandscape) it.copy(gridColumnsLandscape = sanitized)
                    else it.copy(gridColumnsPortrait = sanitized)
                }
            }
            is DiscoverUiIntent.SaveScrollPosition -> {
                savedScrollIndex = intent.index.coerceAtLeast(0)
                savedScrollOffset = intent.offset.coerceAtLeast(0)
            }
            is DiscoverUiIntent.MarkScrollResetHandled -> _uiState.update { s ->
                if (intent.nonce > s.lastHandledResetNonce) s.copy(lastHandledResetNonce = intent.nonce) else s
            }
        }
    }

    private fun togglePaginationMode() {
        val current = _uiState.value
        val nextMode = if (current.paginationMode == DiscoverPaginationMode.INFINITE_SCROLL) {
            DiscoverPaginationMode.PAGED
        } else {
            DiscoverPaginationMode.INFINITE_SCROLL
        }
        viewModelScope.launch {
            preferencesRepository.update { it.copy(discoverPaginationMode = nextMode) }
            val label = if (nextMode == DiscoverPaginationMode.PAGED) {
                "已切换为翻页模式"
            } else {
                "已切换为滚动连接模式"
            }
            _effects.trySend(DiscoverUiEffect.ShowMessage(label))
            if (nextMode == DiscoverPaginationMode.PAGED && current.page > 1) {
                loadCategory(current.selectedCategoryIndex, targetPage = 1, append = false, resetScroll = true)
            }
        }
    }

    private fun refreshSources() {
        val options = runtimeManager.getEnabledSources()
            .filter { it.engineType != EngineType.LOCAL }
            .map { DiscoverSourceOption(it.id, it.name, latencyMs = latestLatencies[it.id]) }
        val prevId = _uiState.value.selectedSourceId
        val nextId = DiscoverSourceSelector.resolveSelectedSourceId(
            options = options,
            currentSelectedId = prevId,
            persistedSourceId = persistedSourceId,
        )
        _uiState.update { it.copy(sources = options, selectedSourceId = nextId) }
        if (nextId != null && (nextId != prevId || _uiState.value.categories.isEmpty())) {
            selectSource(nextId, persist = false, resetScroll = nextId != prevId && prevId != null)
        } else if (nextId == null) {
            loadJob?.cancel()
            savedScrollIndex = 0
            savedScrollOffset = 0
            _uiState.update {
                it.copy(
                    categories = emptyList(),
                    items = emptyList(),
                    errorMessage = null,
                    hasNextPage = false,
                    isLoading = false,
                    isLoadingMore = false,
                )
            }
        }
    }

    private fun selectSource(sourceId: String, persist: Boolean, resetScroll: Boolean) {
        loadJob?.cancel()
        if (persist) {
            persistedSourceId = sourceId
        }
        if (resetScroll) {
            savedScrollIndex = 0
            savedScrollOffset = 0
        }
        viewModelScope.launch {
            if (persist) {
                preferencesRepository.update { it.copy(lastDiscoverSourceId = sourceId) }
            }
            val source = runtimeManager.getSource(sourceId) ?: return@launch
            val headers = runCatching { source.getImageHeaders("") }.getOrDefault(emptyMap())
            val categories = runCatching { source.getCategories() }.getOrDefault(emptyList())
            _uiState.update {
                it.copy(
                    selectedSourceId = sourceId,
                    categories = categories,
                    selectedCategoryIndex = 0,
                    items = emptyList(),
                    imageHeaders = headers,
                    page = 1,
                    hasNextPage = false,
                    isLoading = false,
                    isLoadingMore = false,
                    scrollResetNonce = if (resetScroll) it.scrollResetNonce + 1L else it.scrollResetNonce,
                    errorMessage = null,
                )
            }
            if (categories.isNotEmpty()) {
                loadCategory(0, targetPage = 1, append = false, resetScroll = resetScroll)
            }
        }
    }

    private fun loadCategory(index: Int, targetPage: Int, append: Boolean, resetScroll: Boolean) {
        val snapshot = _uiState.value
        val sourceId = snapshot.selectedSourceId ?: return
        val source = runtimeManager.getSource(sourceId) ?: return
        val tab = snapshot.categories.getOrNull(index) ?: return

        if (resetScroll) {
            savedScrollIndex = 0
            savedScrollOffset = 0
        }
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    selectedCategoryIndex = index,
                    isLoading = !append,
                    isLoadingMore = append,
                    errorMessage = null,
                )
            }
            try {
                val result = cfCoordinator.runWithCfRetry {
                    source.getCategoryComics(tab.url, targetPage)
                }
                val latest = _uiState.value
                if (append) {
                    val existingIds = latest.items.map { item -> item.id }.toSet()
                    val newItems = result.items.filter { item -> item.id !in existingIds }
                    if (result.items.isEmpty() || newItems.isEmpty()) {
                        _uiState.update {
                            it.copy(
                                hasNextPage = false,
                                isLoading = false,
                                isLoadingMore = false,
                            )
                        }
                        _effects.trySend(DiscoverUiEffect.ShowMessage("没有更多内容了"))
                    } else {
                        _uiState.update {
                            it.copy(
                                items = latest.items + newItems,
                                page = targetPage,
                                hasNextPage = result.hasNextPage,
                                isLoading = false,
                                isLoadingMore = false,
                            )
                        }
                    }
                } else {
                    if (targetPage > 1 && latest.selectedCategoryIndex == index) {
                        val prevIds = latest.items.map { item -> item.id }.toSet()
                        val allDuplicate = result.items.isNotEmpty() &&
                            targetPage > latest.page &&
                            result.items.all { item -> item.id in prevIds }
                        if (result.items.isEmpty() || allDuplicate) {
                            _uiState.update {
                                it.copy(
                                    hasNextPage = false,
                                    isLoading = false,
                                    isLoadingMore = false,
                                )
                            }
                            _effects.trySend(DiscoverUiEffect.ShowMessage("没有更多内容了"))
                            return@launch
                        }
                    }
                    _uiState.update {
                        it.copy(
                            items = result.items.distinctBy { item -> item.id },
                            page = targetPage,
                            hasNextPage = result.hasNextPage,
                            isLoading = false,
                            isLoadingMore = false,
                            scrollResetNonce = if (resetScroll) it.scrollResetNonce + 1L else it.scrollResetNonce,
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        errorMessage = e.message ?: "加载失败",
                    )
                }
            }
        }
    }
}