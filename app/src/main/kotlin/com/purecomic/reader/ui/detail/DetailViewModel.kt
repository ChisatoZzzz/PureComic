package com.purecomic.reader.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.purecomic.core.domain.model.Chapter
import com.purecomic.core.domain.model.ReadingProgress
import com.purecomic.core.domain.model.SourceBinding
import com.purecomic.core.domain.model.Work
import com.purecomic.core.domain.repository.DownloadRepository
import com.purecomic.core.domain.repository.PreferencesRepository
import com.purecomic.core.domain.repository.ReadingProgressRepository
import com.purecomic.core.domain.repository.SourceBindingRepository
import com.purecomic.core.domain.repository.WorkRepository
import com.purecomic.reader.data.SourceRuntimeManager
import com.purecomic.reader.domain.AggregateSearchUseCase
import com.purecomic.reader.domain.ChapterProgressAligner
import com.purecomic.reader.domain.SourceSearchEntry
import com.purecomic.reader.download.DownloadManager
import com.purecomic.reader.ui.cf.CloudflareChallengeCoordinator
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class DetailViewModel(
    initialSourceId: String,
    initialComicId: String,
    private val initialTitle: String,
    private val runtimeManager: SourceRuntimeManager,
    private val workRepository: WorkRepository,
    private val bindingRepository: SourceBindingRepository,
    private val progressRepository: ReadingProgressRepository,
    private val downloadRepository: DownloadRepository,
    private val downloadManager: DownloadManager,
    private val searchUseCase: AggregateSearchUseCase,
    private val cfCoordinator: CloudflareChallengeCoordinator,
    private val preferencesRepository: PreferencesRepository,
) : ViewModel() {

    private var downloadObserveJob: Job? = null
    private var progressObserveJob: Job? = null
    private var reversedWorkIds: Set<String> = emptySet()

    private val _uiState = MutableStateFlow(
        DetailUiState(sourceId = initialSourceId, comicId = initialComicId),
    )
    val uiState: StateFlow<DetailUiState> = _uiState.asStateFlow()

    private val _effects = Channel<DetailUiEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    init {
        viewModelScope.launch {
            preferencesRepository.preferences.collect { prefs ->
                reversedWorkIds = prefs.reversedChapterWorkIds
                _uiState.update { state ->
                    val reversed = isStateReversed(state, reversedWorkIds)
                    if (reversed == state.isReverseOrder) state
                    else state.copy(
                        isReverseOrder = reversed,
                        displayedChapters = buildDisplayedChapters(state.detail?.chapters.orEmpty(), reversed),
                    )
                }
            }
        }
        loadDetail(initialSourceId, initialComicId)
    }

    private fun isStateReversed(state: DetailUiState, ids: Set<String>): Boolean =
        (state.workId != null && state.workId in ids) || "${state.sourceId}:${state.comicId}" in ids

    fun onIntent(intent: DetailUiIntent) {
        when (intent) {
            DetailUiIntent.Retry -> loadDetail(_uiState.value.sourceId, _uiState.value.comicId)
            DetailUiIntent.ToggleFavorite -> toggleFavorite()
            DetailUiIntent.ToggleChapterOrder -> toggleChapterOrder()
            DetailUiIntent.ToggleChapterLayout -> _uiState.update { it.copy(isChapterGrid = !it.isChapterGrid) }
            DetailUiIntent.ToggleDownloadSelectMode -> _uiState.update {
                val next = !it.isDownloadSelectMode
                it.copy(isDownloadSelectMode = next, selectedDownloadPaths = if (next) it.selectedDownloadPaths else emptySet())
            }
            is DetailUiIntent.ToggleSelectDownloadChapter -> _uiState.update { state ->
                val next = state.selectedDownloadPaths.toMutableSet().apply {
                    if (!add(intent.chapterPath)) remove(intent.chapterPath)
                }
                state.copy(selectedDownloadPaths = next)
            }
            DetailUiIntent.SelectAllDownloadChapters -> _uiState.update { state ->
                val all = state.displayedChapters.map { it.chapter.path }.toSet()
                val next = if (state.selectedDownloadPaths.size == all.size) emptySet() else all
                state.copy(selectedDownloadPaths = next)
            }
            DetailUiIntent.StartBatchDownload -> startBatchDownload()
            is DetailUiIntent.DownloadSingleChapter -> enqueueChapters(listOf(intent.chapter))
            is DetailUiIntent.SelectShunt -> selectShunt(intent.index)
            DetailUiIntent.OpenSwitchSource -> openSwitchSource()
            DetailUiIntent.DismissSwitchSource -> _uiState.update { it.copy(isSwitchSheetVisible = false) }
            is DetailUiIntent.SwitchToSource -> switchToSource(intent.entry)
            is DetailUiIntent.RecordChapterOpen -> recordChapterOpen(intent.chapter, intent.preferredWorkId)
        }
    }

    private fun loadDetail(sourceId: String, comicId: String) {
        viewModelScope.launch {
            runtimeManager.syncFromDatabase()
            val source = runtimeManager.getSource(sourceId)
            if (source == null) {
                _uiState.update { it.copy(isLoading = false, errorMessage = "图源未启用或已删除：$sourceId") }
                return@launch
            }
            _uiState.update {
                it.copy(
                    sourceId = sourceId,
                    sourceName = source.name,
                    comicId = comicId,
                    isLoading = true,
                    errorMessage = null,
                )
            }
            try {
                val headers = runCatching { source.getImageHeaders("") }.getOrDefault(emptyMap())
                val detail = cfCoordinator.runWithCfRetry { source.getDetail(comicId) }

                val existingBinding = bindingRepository.findByRemote(sourceId, comicId)
                val workId = existingBinding?.workId ?: _uiState.value.workId
                val work = workId?.let { workRepository.getById(it) }
                val progress = workId?.let { progressRepository.getProgress(it) }
                val currentReadIdx = ChapterProgressAligner.findAlignedChapterIndexOrNull(progress, detail.chapters)
                val observedKey = workId ?: "$sourceId:$comicId"
                observeDownloadsForWork(observedKey)
                if (workId != null) observeProgressForWork(workId)

                val reversed = (workId != null && workId in reversedWorkIds) ||
                    "$sourceId:$comicId" in reversedWorkIds
                _uiState.update {
                    it.copy(
                        workId = workId,
                        detail = detail,
                        isReverseOrder = reversed,
                        displayedChapters = buildDisplayedChapters(detail.chapters, reversed),
                        selectedShuntIndex = if (detail.shunts.isNotEmpty()) 0 else -1,
                        imageHeaders = headers,
                        isFavorite = work?.isFavorite ?: false,
                        progress = progress,
                        currentReadChapterIndex = currentReadIdx,
                        alignedChapterIndex = currentReadIdx ?: 0,
                        isLoading = false,
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, errorMessage = e.message ?: "详情加载失败") }
            }
        }
    }

    private fun observeDownloadsForWork(workId: String) {
        downloadObserveJob?.cancel()
        downloadObserveJob = viewModelScope.launch {
            downloadRepository.observeByWorkId(workId).collect { tasks ->
                _uiState.update { it.copy(chapterDownloads = tasks.associateBy { t -> t.chapterId }) }
            }
        }
    }

    private fun observeProgressForWork(workId: String) {
        progressObserveJob?.cancel()
        progressObserveJob = viewModelScope.launch {
            progressRepository.observeProgress(workId).collect { progress ->
                _uiState.update { state ->
                    val chapters = state.detail?.chapters.orEmpty()
                    val currentReadIdx = ChapterProgressAligner.findAlignedChapterIndexOrNull(progress, chapters)
                    state.copy(
                        progress = progress,
                        currentReadChapterIndex = currentReadIdx,
                        alignedChapterIndex = currentReadIdx ?: 0,
                    )
                }
            }
        }
    }

    private fun startBatchDownload() {
        val state = _uiState.value
        val detail = state.detail ?: return
        val targets = detail.chapters.filter { it.path in state.selectedDownloadPaths }
        if (targets.isEmpty()) {
            _effects.trySend(DetailUiEffect.ShowMessage("请先选择要下载的章节"))
            return
        }
        _uiState.update { it.copy(isDownloadSelectMode = false, selectedDownloadPaths = emptySet()) }
        enqueueChapters(targets)
    }

    private fun enqueueChapters(chapters: List<Chapter>) {
        val state = _uiState.value
        val detail = state.detail ?: return
        viewModelScope.launch {
            val workId = ensureWorkAndBinding(
                title = detail.title,
                author = detail.author,
                coverUrl = detail.coverUrl,
                sourceId = state.sourceId,
                comicId = state.comicId,
                lastChapterTitle = detail.chapters.lastOrNull()?.title.orEmpty(),
            )
            observeDownloadsForWork(workId)
            observeProgressForWork(workId)
            val enqueued = downloadManager.enqueueChapters(
                workId = workId,
                workTitle = detail.title.ifBlank { initialTitle },
                sourceId = state.sourceId,
                comicId = state.comicId,
                chapters = chapters,
            )
            _uiState.update { it.copy(workId = workId) }
            val msg = if (enqueued.isEmpty()) "所选章节已全部下载" else "已加入下载队列（${enqueued.size} 章）"
            _effects.trySend(DetailUiEffect.ShowMessage(msg))
        }
    }

    private fun selectShunt(index: Int) {
        val state = _uiState.value
        val shunt = state.detail?.shunts?.getOrNull(index) ?: return
        val source = runtimeManager.getSource(state.sourceId) ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(selectedShuntIndex = index, isLoading = true) }
            try {
                val chapters = cfCoordinator.runWithCfRetry { source.getShuntChapters(state.comicId, shunt.url) }
                val updated = state.detail.copy(chapters = chapters.ifEmpty { state.detail.chapters })
                _uiState.update {
                    val currentReadIdx = ChapterProgressAligner.findAlignedChapterIndexOrNull(it.progress, updated.chapters)
                    it.copy(
                        detail = updated,
                        displayedChapters = buildDisplayedChapters(updated.chapters, it.isReverseOrder),
                        currentReadChapterIndex = currentReadIdx,
                        alignedChapterIndex = currentReadIdx ?: 0,
                        isLoading = false,
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false) }
                _effects.trySend(DetailUiEffect.ShowMessage("切换分流失败：${e.message}"))
            }
        }
    }

    private fun toggleFavorite() {
        val state = _uiState.value
        val detail = state.detail ?: return
        viewModelScope.launch {
            val workId = ensureWorkAndBinding(
                detail.title,
                detail.author,
                detail.coverUrl,
                state.sourceId,
                state.comicId,
                detail.chapters.lastOrNull()?.title.orEmpty(),
            )
            observeProgressForWork(workId)
            val nextFav = !state.isFavorite
            workRepository.setFavorite(workId, nextFav)
            _uiState.update { it.copy(workId = workId, isFavorite = nextFav) }
            _effects.trySend(DetailUiEffect.ShowMessage(if (nextFav) "已加入书架" else "已移出书架"))
        }
    }

    private fun openSwitchSource() {
        val state = _uiState.value
        val title = state.detail?.title?.ifBlank { initialTitle } ?: initialTitle
        if (title.isBlank()) return
        val otherSources = runtimeManager.getEnabledSources().filterNot { it.id == state.sourceId }
        if (otherSources.isEmpty()) {
            _effects.trySend(DetailUiEffect.ShowMessage("没有其他启用的图源可切换"))
            return
        }
        _uiState.update { it.copy(isSwitchSheetVisible = true, isSearchingSwitchTargets = true, switchCandidates = emptyList()) }
        viewModelScope.launch {
            val aggregated = searchUseCase.searchAll(query = title, sources = otherSources, concurrency = 4)
            val candidates = aggregated.flatMap { it.entries }
            _uiState.update { it.copy(isSearchingSwitchTargets = false, switchCandidates = candidates) }
        }
    }

    private fun switchToSource(entry: SourceSearchEntry) {
        val state = _uiState.value
        val detail = state.detail
        viewModelScope.launch {
            val workId = ensureWorkAndBinding(
                title = detail?.title ?: entry.summary.title,
                author = detail?.author ?: entry.summary.author,
                coverUrl = detail?.coverUrl ?: entry.summary.coverUrl,
                sourceId = state.sourceId,
                comicId = state.comicId,
                lastChapterTitle = detail?.chapters?.lastOrNull()?.title.orEmpty(),
            )
            val existingNew = bindingRepository.findByRemote(entry.sourceId, entry.summary.id)
            val newBindingId = existingNew?.bindingId ?: UUID.randomUUID().toString()
            bindingRepository.upsert(
                SourceBinding(
                    bindingId = newBindingId,
                    workId = workId,
                    sourceId = entry.sourceId,
                    remoteComicId = entry.summary.id,
                    isActive = true,
                    lastChapterTitle = entry.summary.latestUpdate,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
            bindingRepository.setActiveBinding(workId, newBindingId)
            _uiState.update { it.copy(workId = workId, isSwitchSheetVisible = false) }
            _effects.trySend(DetailUiEffect.ShowMessage("已切换到 ${entry.sourceName}，阅读进度已保留"))
            loadDetail(entry.sourceId, entry.summary.id)
        }
    }

    private fun recordChapterOpen(chapter: Chapter, preferredWorkId: String? = null) {
        val state = _uiState.value
        val detail = state.detail ?: return
        viewModelScope.launch {
            val workId = ensureWorkAndBinding(
                title = detail.title,
                author = detail.author,
                coverUrl = detail.coverUrl,
                sourceId = state.sourceId,
                comicId = state.comicId,
                lastChapterTitle = detail.chapters.lastOrNull()?.title.orEmpty(),
                preferredWorkId = preferredWorkId,
            )
            observeProgressForWork(workId)
            val idx = detail.chapters.indexOfFirst { it.id == chapter.id }.coerceAtLeast(0)
            val existingProgress = progressRepository.getProgress(workId)
            val sameChapter = existingProgress != null &&
                ChapterProgressAligner.findAlignedChapterIndexOrNull(existingProgress, detail.chapters) == idx
            val nextPage = if (sameChapter) existingProgress.pageIndex else 0
            val saved = ReadingProgress(
                workId = workId,
                chapterIndex = idx,
                chapterTitleNormalized = ChapterProgressAligner.normalizeChapterTitle(chapter.title),
                pageIndex = nextPage,
                updatedAt = System.currentTimeMillis(),
            )
            progressRepository.saveProgress(saved)
            _uiState.update { it.copy(workId = workId) }
        }
    }

    private fun toggleChapterOrder() {
        val state = _uiState.value
        val nextReversed = !state.isReverseOrder
        val fallbackKey = "${state.sourceId}:${state.comicId}"
        val primaryKey = state.workId ?: fallbackKey
        _uiState.update { current ->
            current.copy(
                isReverseOrder = nextReversed,
                displayedChapters = buildDisplayedChapters(current.detail?.chapters.orEmpty(), nextReversed),
            )
        }
        viewModelScope.launch {
            preferencesRepository.update { prefs ->
                val nextSet = prefs.reversedChapterWorkIds.toMutableSet().apply {
                    if (nextReversed) {
                        add(primaryKey)
                        if (state.workId != null) add(state.workId)
                    } else {
                        remove(fallbackKey)
                        state.workId?.let(::remove)
                    }
                }
                prefs.copy(reversedChapterWorkIds = nextSet)
            }
        }
    }

    private fun buildDisplayedChapters(chapters: List<Chapter>, reversed: Boolean): List<DetailChapterItem> {
        val indexed = chapters.mapIndexed { idx, ch -> DetailChapterItem(canonicalIndex = idx, chapter = ch) }
        return if (reversed) indexed.reversed() else indexed
    }

    private suspend fun ensureWorkAndBinding(
        title: String,
        author: String,
        coverUrl: String,
        sourceId: String,
        comicId: String,
        lastChapterTitle: String,
        preferredWorkId: String? = null,
    ): String {
        val existingBinding = bindingRepository.findByRemote(sourceId, comicId)
        val workId = existingBinding?.workId
            ?: _uiState.value.workId
            ?: preferredWorkId?.takeIf { it.isNotBlank() }
            ?: "$sourceId:$comicId"
        val existingWork = workRepository.getById(workId)
        if (existingWork == null) {
            workRepository.upsert(
                Work(
                    workId = workId,
                    title = title.ifBlank { initialTitle },
                    author = author,
                    coverUrl = coverUrl,
                    createdAt = System.currentTimeMillis(),
                ),
            )
        }
        val bindingId = existingBinding?.bindingId ?: UUID.randomUUID().toString()
        bindingRepository.upsert(
            SourceBinding(
                bindingId = bindingId,
                workId = workId,
                sourceId = sourceId,
                remoteComicId = comicId,
                isActive = true,
                lastChapterTitle = lastChapterTitle,
                updatedAt = System.currentTimeMillis(),
            ),
        )
        val fallbackKey = "$sourceId:$comicId"
        if (fallbackKey in reversedWorkIds && workId !in reversedWorkIds) {
            preferencesRepository.update { prefs ->
                prefs.copy(reversedChapterWorkIds = prefs.reversedChapterWorkIds + workId)
            }
        }
        return workId
    }
}
