package com.purecomic.feature.reader.engine

import com.purecomic.core.domain.error.CloudflareChallengeException
import com.purecomic.core.domain.model.PageImage
import com.purecomic.core.domain.model.ReaderMode
import com.purecomic.core.domain.model.TapZoneAction
import com.purecomic.core.domain.model.defaultTapZoneSingleActions
import com.purecomic.core.domain.repository.PreferencesRepository
import com.purecomic.core.domain.repository.ReadingProgressRepository
import com.purecomic.core.domain.repository.WorkRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/**
 * Pure Kotlin reader state machine coordinating chapter loading, bounded 3-chapter seamless
 * webtoon streaming, debounced progress persistence, read duration tracking, and incognito guarding.
 */
class ReaderEngine(
    private val args: ReaderLaunchArgs,
    private val scope: CoroutineScope,
    private val sourceProvider: ReaderSourceProvider,
    private val cfHandler: ReaderCfHandler,
    prefetcher: ReaderImagePrefetcher,
    private val workRepository: WorkRepository,
    private val progressRepository: ReadingProgressRepository,
    private val preferencesRepository: PreferencesRepository,
    debounceMs: Long = DEFAULT_PROGRESS_DEBOUNCE_MS,
    clockMillis: () -> Long = System::currentTimeMillis,
    prefetchDebounceMs: Long = ReaderPrefetchCoordinator.DEFAULT_PREFETCH_DEBOUNCE_MS,
    maxConcurrentPrefetches: Int = ReaderPrefetchCoordinator.DEFAULT_MAX_CONCURRENT_PREFETCHES,
    private val offlineChapterProvider: ReaderOfflineChapterProvider? = null,
    autoSwitchCooldownMs: Long = ChapterTransitionGuard.DEFAULT_COOLDOWN_MS,
) {
    private val _uiState = MutableStateFlow(
        ReaderUiState(
            workId = args.workId, sourceId = args.sourceId, comicId = args.comicId,
            currentChapterPath = args.chapterPath, currentChapterTitle = args.chapterTitle,
        ),
    )
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()
    private val _effects = Channel<ReaderUiEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    private val persistence = ReaderPersistenceHelper(
        scope = scope, workRepository = workRepository, progressRepository = progressRepository,
        debounceMs = debounceMs, clockMillis = clockMillis, stateProvider = { _uiState.value },
    )
    private val prefetchCoordinator = ReaderPrefetchCoordinator(
        scope = scope, sourceId = args.sourceId, comicId = args.comicId,
        sourceProvider = sourceProvider, prefetcher = prefetcher,
        runWithCf = { block -> runWithCf { block() } },
        getPages = { _uiState.value.pages }, updatePage = ::updatePage,
        prefetchDebounceMs = prefetchDebounceMs, maxConcurrentPrefetches = maxConcurrentPrefetches,
    )
    private val webtoonCoordinator = WebtoonStreamCoordinator(
        scope = scope, sourceId = args.sourceId, sourceProvider = sourceProvider,
        runWithCf = { block -> runWithCf { block() } },
        fetchChapterPages = { ch -> fetchChapterImages(ch.path) },
        onWindowMutated = { mutation, compensation ->
            _uiState.update { s ->
                s.copy(
                    webtoonItems = mutation.items, webtoonWindowStartChapter = mutation.startChapterIndex,
                    webtoonWindowEndChapter = mutation.endChapterIndex,
                    webtoonScrollCompensation = compensation ?: s.webtoonScrollCompensation,
                )
            }
            scheduleCurrentPrefetch(_uiState.value.currentPageIndex)
        },
        onItemsUpdated = { items -> _uiState.update { it.copy(webtoonItems = items) } },
        onLoadingFlagsChanged = { prev, next ->
            _uiState.update { it.copy(isLoadingPrevChapter = prev, isLoadingNextChapter = next) }
        },
    )
    private val transitionGuard = ChapterTransitionGuard(autoSwitchCooldownMs, clockMillis)
    private var chapterLoadJob: Job? = null
    private val loadGeneration = AtomicLong(0L)
    private var workModeOverride: ReaderMode? = null
    @Volatile private var isSwitchingChapter = false

    init {
        scope.launch {
            preferencesRepository.preferences.collect { prefs ->
                _uiState.update {
                    it.copy(
                        preferences = prefs,
                        activeReaderMode = workModeOverride ?: prefs.defaultReaderMode,
                        isChapterOrderReversed = isWorkChapterOrderReversed(prefs, args.workId, args.sourceId, args.comicId),
                    )
                }
            }
        }
        bootstrap()
    }

    private fun bootstrap() {
        scope.launch {
            val prefs = preferencesRepository.preferences.first()
            val work = workRepository.getById(args.workId)
            workModeOverride = work?.readerModeOverride
            val existingProgress = progressRepository.getProgress(args.workId)
            val source = sourceProvider.getSource(args.sourceId)
            _uiState.update {
                it.copy(
                    comicTitle = work?.title.orEmpty(), rememberModeForWork = workModeOverride != null,
                    isChapterOrderReversed = isWorkChapterOrderReversed(prefs, args.workId, args.sourceId, args.comicId),
                    activeReaderMode = workModeOverride ?: prefs.defaultReaderMode,
                    highestReadChapterIndex = existingProgress?.chapterIndex ?: -1, preferences = prefs,
                )
            }
            if (source == null && offlineChapterProvider?.getOfflineChapterImages(args.workId, args.chapterPath).isNullOrEmpty()) {
                _uiState.update { it.copy(isLoadingChapter = false, errorMessage = "未找到图源：${args.sourceId}") }
                return@launch
            }
            val detail = source?.let { s -> runCatching { runWithCf { s.getDetail(args.comicId) } }.getOrNull() }
            val chapters = detail?.chapters.orEmpty()
            val matchedIndex = chapters.indexOfFirst { it.path == args.chapterPath }.takeIf { it >= 0 }
                ?: chapters.indexOfFirst { ChapterTitleNormalizer.normalize(it.title) == ChapterTitleNormalizer.normalize(args.chapterTitle) }
            val startPage = if (existingProgress != null && matchedIndex >= 0 && existingProgress.chapterIndex == matchedIndex) {
                existingProgress.pageIndex
            } else 0
            _uiState.update { s ->
                s.copy(
                    comicTitle = detail?.title?.ifBlank { s.comicTitle } ?: s.comicTitle,
                    chapters = chapters, currentChapterIndex = matchedIndex,
                    currentChapterTitle = chapters.getOrNull(matchedIndex)?.title ?: s.currentChapterTitle,
                    highestReadChapterIndex = maxOf(s.highestReadChapterIndex, matchedIndex),
                )
            }
            persistence.ensureParentWorkExists(
                title = detail?.title?.ifBlank { args.chapterTitle } ?: args.chapterTitle,
                author = detail?.author.orEmpty(),
                coverUrl = detail?.coverUrl.orEmpty(),
            )
            persistence.startSession()
            loadChapter(args.chapterPath, args.chapterTitle, matchedIndex, initialPage = startPage, startAtEnd = false)
        }
    }

    fun onIntent(intent: ReaderUiIntent) {
        when (intent) {
            ReaderUiIntent.RetryChapter -> {
                val s = _uiState.value
                prefetchCoordinator.removeCachedChapter(s.currentChapterPath)
                loadChapter(s.currentChapterPath, s.currentChapterTitle, s.currentChapterIndex, s.currentPageIndex, false)
            }
            is ReaderUiIntent.RetryPage -> prefetchCoordinator.resolveAndPrefetchPage(intent.pageIndex, forceRetry = true)
            is ReaderUiIntent.RetryWebtoonPage -> {
                if (intent.chapterPath == _uiState.value.currentChapterPath) {
                    prefetchCoordinator.resolveAndPrefetchPage(intent.pageIndex, forceRetry = true)
                } else {
                    webtoonCoordinator.retryAdjacentPage(_uiState.value.webtoonItems, intent.chapterPath, intent.pageIndex)
                }
            }
            is ReaderUiIntent.OnWebtoonPositionChanged -> handleWebtoonPositionChanged(intent.flatIndex, intent.userScrolled)
            is ReaderUiIntent.UpdateWebtoonDecodeWidth -> prefetchCoordinator.setWebtoonTargetWidthPx(intent.targetWidthPx)
            ReaderUiIntent.ClearWebtoonCompensation -> _uiState.update { it.copy(webtoonScrollCompensation = null) }
            is ReaderUiIntent.JumpToPage -> updateActivePage(intent.pageIndex, emitJump = true)
            is ReaderUiIntent.OnPageChanged -> updateActivePage(intent.pageIndex, emitJump = false)
            is ReaderUiIntent.StepPage -> stepPage(intent.delta, intent.fromAutoRead)
            is ReaderUiIntent.SwitchChapter -> switchChapter(intent.chapterIndex, intent.startAtEnd, intent.notifyUser)
            is ReaderUiIntent.AutoBoundaryTransition -> handleAutoBoundaryTransition(intent.direction, intent.userInitiated)
            ReaderUiIntent.NextChapter -> {
                val s = _uiState.value
                if (s.hasNextChapter) switchChapter(s.currentChapterIndex + s.stepDirection, false, true)
                else _effects.trySend(ReaderUiEffect.ShowToast("已是最后一章"))
            }
            ReaderUiIntent.PrevChapter -> {
                val s = _uiState.value
                if (s.hasPrevChapter) switchChapter(s.currentChapterIndex - s.stepDirection, false, true)
                else _effects.trySend(ReaderUiEffect.ShowToast("已是第一章"))
            }
            ReaderUiIntent.ToggleChapterOrder -> toggleChapterOrder()
            ReaderUiIntent.ToggleMenu -> _uiState.update { s ->
                val v = !s.isMenuVisible
                s.copy(isMenuVisible = v, isAutoReading = if (v) false else s.isAutoReading)
            }
            ReaderUiIntent.DismissMenu -> _uiState.update { it.copy(isMenuVisible = false) }
            is ReaderUiIntent.SetTocVisible -> _uiState.update { it.copy(isTocVisible = intent.visible) }
            is ReaderUiIntent.SetSettingsVisible -> _uiState.update { it.copy(isSettingsVisible = intent.visible) }
            is ReaderUiIntent.SetTapZoneDialogVisible -> _uiState.update { it.copy(isTapZoneDialogVisible = intent.visible) }
            is ReaderUiIntent.SetZoomed -> _uiState.update { it.copy(isZoomed = intent.zoomed) }
            ReaderUiIntent.ToggleAutoRead -> _uiState.update { s ->
                val next = !s.isAutoReading
                s.copy(isAutoReading = next, isMenuVisible = if (next) false else s.isMenuVisible)
            }
            ReaderUiIntent.PauseAutoRead -> _uiState.update { if (it.isAutoReading) it.copy(isAutoReading = false) else it }
            is ReaderUiIntent.ExecuteTapAction -> executeTapAction(intent.action, intent.fromHardwareKey)
            is ReaderUiIntent.SetReaderMode -> setReaderMode(intent.mode)
            is ReaderUiIntent.SetRememberModeForWork -> setRememberModeForWork(intent.remember)
            ReaderUiIntent.CycleReaderMode -> {
                val next = _uiState.value.activeReaderMode.nextMode()
                setReaderMode(next)
                _effects.trySend(ReaderUiEffect.ShowToast("已切换至：${next.displayLabel()}"))
            }
            is ReaderUiIntent.UpdatePreferences -> scope.launch { preferencesRepository.update(intent.transform) }
            is ReaderUiIntent.ApplyTapZonePreset -> scope.launch {
                preferencesRepository.update { it.copy(tapZonePreset = intent.preset, tapZoneSingleActions = defaultTapZoneSingleActions(intent.preset)) }
            }
            is ReaderUiIntent.UpdateTapZoneAction -> updateTapZonePreference(scope, preferencesRepository, intent.isLongPress, intent.cellIndex, intent.action)
            ReaderUiIntent.OnLifecycleResume -> persistence.markSessionActive()
            ReaderUiIntent.OnLifecyclePause -> {
                _uiState.update { it.copy(isAutoReading = false) }
                persistence.flushNow()
            }
            ReaderUiIntent.FlushAndExit -> persistence.flushNow()
            ReaderUiIntent.ClearPageJump -> _uiState.update { it.copy(pageJumpTarget = null) }
            ReaderUiIntent.RequestSaveCurrentPage -> buildSavePageEffect(_uiState.value)?.let(_effects::trySend)
        }
    }

    fun flushAndCancelPrefetches() {
        persistence.flushNow()
        webtoonCoordinator.cancelAll()
        prefetchCoordinator.cancelAllPagePrefetches()
        chapterLoadJob?.cancel()
    }

    private suspend fun fetchChapterImages(path: String): List<PageImage> {
        val offline = offlineChapterProvider?.getOfflineChapterImages(args.workId, path)
        if (!offline.isNullOrEmpty()) return offline
        val source = sourceProvider.getSource(args.sourceId) ?: error("未找到图源：${args.sourceId}")
        return prefetchCoordinator.getCachedChapter(path)
            ?: runWithCf { source.getChapterImages(args.comicId, path) }
                .also { prefetchCoordinator.putCachedChapter(path, it) }
    }

    private fun loadChapter(path: String, title: String, chapterIndex: Int, initialPage: Int, startAtEnd: Boolean) {
        chapterLoadJob?.cancel()
        prefetchCoordinator.cancelAllPagePrefetches()
        webtoonCoordinator.cancelAll()
        val generation = loadGeneration.incrementAndGet()
        chapterLoadJob = scope.launch {
            _uiState.update {
                it.copy(
                    currentChapterPath = path, currentChapterTitle = title, currentChapterIndex = chapterIndex,
                    highestReadChapterIndex = maxOf(it.highestReadChapterIndex, chapterIndex),
                    isLoadingChapter = true, errorMessage = null, pages = emptyList(),
                    webtoonItems = emptyList(), webtoonScrollCompensation = null,
                )
            }
            try {
                val rawImages = fetchChapterImages(path)
                if (loadGeneration.get() != generation) return@launch
                val items = rawImages.mapIndexed { idx, img ->
                    ReaderPageItem(idx, img.url, if (img.isLazy) null else img.url, img.isLazy, img.headers)
                }
                val targetPage = when {
                    items.isEmpty() -> 0
                    startAtEnd -> items.lastIndex
                    else -> initialPage.coerceIn(0, items.lastIndex)
                }
                val sNow = _uiState.value
                val mutation = webtoonCoordinator.resetTo(
                    LoadedWebtoonChapter(chapterIndex, path, title, items),
                    isReversed = sNow.isChapterOrderReversed,
                    totalChapters = sNow.chapters.size,
                )
                _uiState.update {
                    it.copy(
                        pages = items, webtoonItems = mutation.items,
                        webtoonWindowStartChapter = mutation.startChapterIndex,
                        webtoonWindowEndChapter = mutation.endChapterIndex,
                        webtoonScrollCompensation = null, currentPageIndex = targetPage,
                        pageJumpTarget = targetPage, chapterJumpNonce = it.chapterJumpNonce + 1,
                        isLoadingChapter = false, isAutoTransitioning = false,
                    )
                }
                if (items.isNotEmpty()) {
                    scheduleCurrentPrefetch(targetPage)
                    triggerAdjacentChapterPrefetch(targetPage, items.size)
                    persistence.scheduleDebouncedSave()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                if (loadGeneration.get() == generation) {
                    _uiState.update { it.copy(isLoadingChapter = false, isAutoTransitioning = false, errorMessage = e.message ?: "章节加载失败") }
                }
            } finally {
                if (loadGeneration.get() == generation) {
                    isSwitchingChapter = false
                    _uiState.update { if (it.isAutoTransitioning) it.copy(isAutoTransitioning = false) else it }
                }
            }
        }
    }

    private fun handleWebtoonPositionChanged(flatIndex: Int, userScrolled: Boolean) {
        val state = _uiState.value
        val pos = webtoonCoordinator.resolvePosition(flatIndex) ?: return
        val chapterChanged = pos.chapterIndex != state.currentChapterIndex
        val pageChanged = pos.pageIndex != state.currentPageIndex
        if (chapterChanged) {
            val chapterPages = webtoonCoordinator.pagesForChapter(pos.chapterIndex)
            val movingForward = (pos.chapterIndex - state.currentChapterIndex) * state.stepDirection > 0
            val pauseAuto = movingForward && state.isAutoReading && !state.preferences.autoReadContinueChapter
            _uiState.update {
                it.copy(
                    currentChapterIndex = pos.chapterIndex, currentChapterPath = pos.chapterPath,
                    currentChapterTitle = pos.chapterTitle, highestReadChapterIndex = maxOf(it.highestReadChapterIndex, pos.chapterIndex),
                    pages = chapterPages, currentPageIndex = pos.pageIndex, isAutoReading = if (pauseAuto) false else it.isAutoReading,
                )
            }
            if (pauseAuto) _effects.trySend(ReaderUiEffect.ShowToast("已到本章末尾"))
            persistence.markDirty()
            if (chapterPages.isNotEmpty()) {
                scheduleCurrentPrefetch(pos.pageIndex, flatIndex)
                triggerAdjacentChapterPrefetch(pos.pageIndex, chapterPages.size)
            }
            persistence.scheduleDebouncedSave()
        } else if (pageChanged) {
            _uiState.update { it.copy(currentPageIndex = pos.pageIndex) }
            persistence.markDirty()
            if (state.pages.isNotEmpty()) {
                scheduleCurrentPrefetch(pos.pageIndex, flatIndex)
                triggerAdjacentChapterPrefetch(pos.pageIndex, state.pages.size)
            }
            persistence.scheduleDebouncedSave()
        }
        webtoonCoordinator.maybeExpandAround(flatIndex, _uiState.value.chapters, allowPrepend = userScrolled)
    }

    private fun updateActivePage(pageIndex: Int, emitJump: Boolean) {
        val state = _uiState.value
        if (state.pages.isEmpty()) return
        val clamped = pageIndex.coerceIn(0, state.pages.lastIndex)
        if (!emitJump && clamped == state.currentPageIndex) return
        _uiState.update { if (emitJump) it.copy(currentPageIndex = clamped, pageJumpTarget = clamped) else it.copy(currentPageIndex = clamped) }
        persistence.markDirty()
        scheduleCurrentPrefetch(clamped)
        triggerAdjacentChapterPrefetch(clamped, state.pages.size)
        persistence.scheduleDebouncedSave()
    }

    private fun scheduleCurrentPrefetch(pageIndex: Int, explicitFlatIndex: Int? = null) {
        val s = _uiState.value
        if (s.activeReaderMode == ReaderMode.WEBTOON && s.webtoonItems.isNotEmpty()) {
            val flat = explicitFlatIndex ?: webtoonCoordinator.findFlatIndex(s.currentChapterIndex, pageIndex)
            prefetchCoordinator.scheduleWebtoonStreamWindow(s.webtoonItems, flat, ::updateStreamPage)
        } else {
            prefetchCoordinator.scheduleSlidingWindow(pageIndex)
        }
    }

    private fun triggerAdjacentChapterPrefetch(currentPageIndex: Int, totalPages: Int) {
        val s = _uiState.value
        val step = s.stepDirection
        val prevChapter = if (s.hasPrevChapter) s.chapters.getOrNull(s.currentChapterIndex - step) else null
        if (s.activeReaderMode == ReaderMode.WEBTOON && s.chapters.isNotEmpty()) {
            webtoonCoordinator.maybeExpandAround(webtoonCoordinator.findFlatIndex(s.currentChapterIndex, currentPageIndex), s.chapters, allowPrepend = false)
            prefetchCoordinator.maybePrefetchPrevChapter(currentPageIndex, prevChapter, warmTailImages = true)
        } else {
            prefetchCoordinator.maybePrefetchNextChapter(currentPageIndex, totalPages, if (s.hasNextChapter) s.chapters.getOrNull(s.currentChapterIndex + step) else null)
            prefetchCoordinator.maybePrefetchPrevChapter(currentPageIndex, prevChapter, warmTailImages = false)
        }
    }

    private fun toggleChapterOrder() {
        val s = _uiState.value
        val nextReversed = !s.isChapterOrderReversed
        persistWorkReversedOrder(scope, preferencesRepository, args.workId, args.sourceId, args.comicId, nextReversed)
        prefetchCoordinator.cancelAllPagePrefetches()
        if (s.currentChapterIndex >= 0 && s.pages.isNotEmpty()) {
            val mutation = webtoonCoordinator.resetTo(
                LoadedWebtoonChapter(s.currentChapterIndex, s.currentChapterPath, s.currentChapterTitle, s.pages),
                isReversed = nextReversed, totalChapters = s.chapters.size,
            )
            _uiState.update {
                it.copy(
                    isChapterOrderReversed = nextReversed, webtoonItems = mutation.items,
                    webtoonWindowStartChapter = mutation.startChapterIndex, webtoonWindowEndChapter = mutation.endChapterIndex,
                    webtoonScrollCompensation = null, pageJumpTarget = it.currentPageIndex, chapterJumpNonce = it.chapterJumpNonce + 1,
                )
            }
            triggerAdjacentChapterPrefetch(s.currentPageIndex, s.pages.size)
        } else _uiState.update { it.copy(isChapterOrderReversed = nextReversed) }
    }

    private fun stepPage(delta: Int, fromAutoRead: Boolean) {
        val s = _uiState.value
        if (s.pages.isEmpty()) return
        val next = s.currentPageIndex + delta
        when {
            next in s.pages.indices -> updateActivePage(next, emitJump = true)
            delta > 0 && s.hasNextChapter -> {
                if (isSwitchingChapter) return
                if (fromAutoRead && !s.preferences.autoReadContinueChapter) {
                    _uiState.update { it.copy(isAutoReading = false) }
                    _effects.trySend(ReaderUiEffect.ShowToast("已到本章末尾"))
                } else switchChapter(s.currentChapterIndex + s.stepDirection, startAtEnd = false, notifyUser = true)
            }
            delta < 0 && s.hasPrevChapter -> if (!isSwitchingChapter) switchChapter(s.currentChapterIndex - s.stepDirection, startAtEnd = true, notifyUser = true)
            delta > 0 -> {
                if (fromAutoRead) _uiState.update { it.copy(isAutoReading = false) }
                _effects.trySend(ReaderUiEffect.ShowToast("已是最后一页"))
            }
            else -> _effects.trySend(ReaderUiEffect.ShowToast("已是第一页"))
        }
    }

    private fun handleAutoBoundaryTransition(direction: BoundaryDirection, userInitiated: Boolean) {
        val s = _uiState.value
        when (val d = transitionGuard.evaluate(direction, userInitiated, isSwitchingChapter, s.currentChapterIndex, s.chapters.size, s.isChapterOrderReversed)) {
            is BoundaryTransitionDecision.Switch -> {
                _uiState.update { it.copy(isAutoTransitioning = true) }
                switchChapter(d.targetChapterIndex, d.startAtEnd, notifyUser = true, toastPrefix = "已衔接")
            }
            is BoundaryTransitionDecision.BoundaryToast -> _effects.trySend(ReaderUiEffect.ShowToast(d.message))
            BoundaryTransitionDecision.Ignored -> Unit
        }
    }

    private fun switchChapter(chapterIndex: Int, startAtEnd: Boolean, notifyUser: Boolean, toastPrefix: String = "已切换至") {
        if (isSwitchingChapter) return
        val s = _uiState.value
        if (chapterIndex == s.currentChapterIndex) return
        val target = s.chapters.getOrNull(chapterIndex) ?: return
        isSwitchingChapter = true
        transitionGuard.markManualSwitch()
        persistence.flushNow()
        if (notifyUser) _effects.trySend(ReaderUiEffect.ShowToast("$toastPrefix：${target.title}"))
        loadChapter(target.path, target.title, chapterIndex, initialPage = 0, startAtEnd = startAtEnd)
    }

    private fun setReaderMode(mode: ReaderMode) {
        _uiState.update { it.copy(activeReaderMode = mode) }
        if (mode == ReaderMode.WEBTOON) {
            val s = _uiState.value
            if (s.chapters.isNotEmpty() && s.currentChapterIndex >= 0) {
                webtoonCoordinator.maybeExpandAround(webtoonCoordinator.findFlatIndex(s.currentChapterIndex, s.currentPageIndex), s.chapters, allowPrepend = false)
            }
        }
        scope.launch {
            if (_uiState.value.rememberModeForWork) {
                workModeOverride = mode
                workRepository.updateReaderModeOverride(args.workId, mode)
            } else preferencesRepository.update { it.copy(defaultReaderMode = mode) }
        }
    }

    private fun setRememberModeForWork(remember: Boolean) {
        workModeOverride = if (remember) _uiState.value.activeReaderMode else null
        _uiState.update { it.copy(rememberModeForWork = remember) }
        scope.launch { workRepository.updateReaderModeOverride(args.workId, workModeOverride) }
    }

    private fun executeTapAction(action: TapZoneAction, fromHardwareKey: Boolean) {
        when (sanitizeTapActionForMode(_uiState.value.activeReaderMode, action, fromHardwareKey)) {
            TapZoneAction.PREV_PAGE -> stepPage(-1, false)
            TapZoneAction.NEXT_PAGE -> stepPage(1, false)
            TapZoneAction.TOGGLE_MENU -> onIntent(ReaderUiIntent.ToggleMenu)
            TapZoneAction.PREV_CHAPTER -> onIntent(ReaderUiIntent.PrevChapter)
            TapZoneAction.NEXT_CHAPTER -> onIntent(ReaderUiIntent.NextChapter)
            TapZoneAction.TOGGLE_AUTO_READ -> onIntent(ReaderUiIntent.ToggleAutoRead)
            TapZoneAction.TOGGLE_DIRECTION -> onIntent(ReaderUiIntent.CycleReaderMode)
            TapZoneAction.NONE -> Unit
        }
    }

    private fun updatePage(pageIndex: Int, transform: (ReaderPageItem) -> ReaderPageItem) {
        updateStreamPage(_uiState.value.currentChapterPath, pageIndex, transform)
    }

    private fun updateStreamPage(chapterPath: String, pageIndex: Int, transform: (ReaderPageItem) -> ReaderPageItem) {
        val updatedWebtoon = webtoonCoordinator.updatePage(chapterPath, pageIndex, transform)
        _uiState.update { s ->
            val nextPages = if (chapterPath == s.currentChapterPath && pageIndex in s.pages.indices) {
                s.pages.toMutableList().apply { this[pageIndex] = transform(this[pageIndex]) }
            } else s.pages
            s.copy(pages = nextPages, webtoonItems = updatedWebtoon ?: s.webtoonItems)
        }
    }

    private suspend fun <T> runWithCf(block: suspend () -> T): T = try {
        cfHandler.runWithCfRetry(block)
    } catch (cf: CloudflareChallengeException) {
        _effects.trySend(ReaderUiEffect.RequestCfVerify(cf))
        if (cfHandler.requestVerification(cf)) block() else throw cf
    }

    companion object { const val DEFAULT_PROGRESS_DEBOUNCE_MS = 1_500L }
}
