package com.purecomic.reader.ui.bookshelf

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.purecomic.core.domain.repository.PreferencesRepository
import com.purecomic.core.domain.repository.ReadingProgressRepository
import com.purecomic.core.domain.repository.SourceBindingRepository
import com.purecomic.core.domain.repository.WorkRepository
import com.purecomic.reader.data.SourceRuntimeManager
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class BookshelfViewModel(
    private val workRepository: WorkRepository,
    private val bindingRepository: SourceBindingRepository,
    private val progressRepository: ReadingProgressRepository,
    private val preferencesRepository: PreferencesRepository,
    private val runtimeManager: SourceRuntimeManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(BookshelfUiState())
    val uiState: StateFlow<BookshelfUiState> = _uiState.asStateFlow()

    private val _effects = Channel<BookshelfUiEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    private val savedScrollIndices = IntArray(2)
    private val savedScrollOffsets = IntArray(2)

    fun savedScrollIndex(tab: Int): Int = savedScrollIndices.getOrElse(tab) { 0 }
    fun savedScrollOffset(tab: Int): Int = savedScrollOffsets.getOrElse(tab) { 0 }

    init {
        viewModelScope.launch {
            combine(
                workRepository.observeFavorites(),
                progressRepository.observeRecent(50),
                preferencesRepository.preferences,
            ) { favorites, recentProgress, prefs ->
                Triple(favorites, recentProgress, prefs)
            }.collect { (favorites, recentProgress, prefs) ->
                val favItems = favorites.map { work ->
                    val binding = bindingRepository.getActiveBinding(work.workId)
                    val progress = progressRepository.getProgress(work.workId)
                    val headers = binding?.let {
                        runCatching { runtimeManager.getSource(it.sourceId)?.getImageHeaders("") }.getOrNull()
                    }.orEmpty()
                    BookshelfItem(
                        work = work,
                        activeSourceId = binding?.sourceId.orEmpty(),
                        activeComicId = binding?.remoteComicId.orEmpty(),
                        lastChapterTitle = binding?.lastChapterTitle.orEmpty(),
                        progress = progress,
                        headers = headers,
                    )
                }

                val historyItems = recentProgress.mapNotNull { progress ->
                    val work = workRepository.getById(progress.workId) ?: return@mapNotNull null
                    val binding = bindingRepository.getActiveBinding(work.workId)
                    val headers = binding?.let {
                        runCatching { runtimeManager.getSource(it.sourceId)?.getImageHeaders("") }.getOrNull()
                    }.orEmpty()
                    BookshelfItem(
                        work = work,
                        activeSourceId = binding?.sourceId.orEmpty(),
                        activeComicId = binding?.remoteComicId.orEmpty(),
                        lastChapterTitle = binding?.lastChapterTitle.orEmpty(),
                        progress = progress,
                        headers = headers,
                    )
                }

                _uiState.update {
                    it.copy(
                        isIncognito = prefs.incognitoMode,
                        gridColumnsPortrait = prefs.gridColumnsPortrait,
                        gridColumnsLandscape = prefs.gridColumnsLandscape,
                        favorites = favItems,
                        history = historyItems,
                    )
                }
            }
        }
    }

    fun onIntent(intent: BookshelfUiIntent) {
        when (intent) {
            is BookshelfUiIntent.SelectTab -> _uiState.update { it.copy(selectedTab = intent.tab) }
            BookshelfUiIntent.ToggleLayout -> _uiState.update { it.copy(isGridMode = !it.isGridMode) }
            is BookshelfUiIntent.TogglePin -> viewModelScope.launch {
                workRepository.setPinned(intent.workId, !intent.isPinned)
            }
            is BookshelfUiIntent.RemoveFavorite -> viewModelScope.launch {
                workRepository.setFavorite(intent.workId, false)
                _effects.trySend(BookshelfUiEffect.ShowMessage("已取消收藏"))
            }
            is BookshelfUiIntent.SetGridColumns -> viewModelScope.launch {
                val sanitized = if (intent.columns <= 0) 0 else intent.columns.coerceIn(2, 8)
                preferencesRepository.update {
                    if (intent.isLandscape) it.copy(gridColumnsLandscape = sanitized)
                    else it.copy(gridColumnsPortrait = sanitized)
                }
            }
            is BookshelfUiIntent.SaveScrollPosition -> {
                if (intent.tab in savedScrollIndices.indices) {
                    savedScrollIndices[intent.tab] = intent.index.coerceAtLeast(0)
                    savedScrollOffsets[intent.tab] = intent.offset.coerceAtLeast(0)
                }
            }
        }
    }
}
