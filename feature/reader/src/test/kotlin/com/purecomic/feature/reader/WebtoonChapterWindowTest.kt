package com.purecomic.feature.reader

import com.purecomic.core.domain.error.CloudflareChallengeException
import com.purecomic.core.domain.model.CategoryTab
import com.purecomic.core.domain.model.Chapter
import com.purecomic.core.domain.model.ComicDetail
import com.purecomic.core.domain.model.ComicSource
import com.purecomic.core.domain.model.ComicSummary
import com.purecomic.core.domain.model.EngineType
import com.purecomic.core.domain.model.PageImage
import com.purecomic.core.domain.model.PagedResult
import com.purecomic.core.domain.model.ReaderMode
import com.purecomic.core.domain.model.ReadingProgress
import com.purecomic.core.domain.model.SourceCapabilities
import com.purecomic.core.domain.model.UserPreferences
import com.purecomic.core.domain.model.Work
import com.purecomic.core.domain.repository.PreferencesRepository
import com.purecomic.core.domain.repository.ReadingProgressRepository
import com.purecomic.core.domain.repository.WorkRepository
import com.purecomic.feature.reader.engine.LoadedWebtoonChapter
import com.purecomic.feature.reader.engine.ReaderCfHandler
import com.purecomic.feature.reader.engine.ReaderEngine
import com.purecomic.feature.reader.engine.ReaderImagePrefetcher
import com.purecomic.feature.reader.engine.ReaderLaunchArgs
import com.purecomic.feature.reader.engine.ReaderPageItem
import com.purecomic.feature.reader.engine.ReaderSourceProvider
import com.purecomic.feature.reader.engine.ReaderUiIntent
import com.purecomic.feature.reader.engine.WebtoonChapterWindow
import com.purecomic.feature.reader.engine.WebtoonScrollCompensation
import com.purecomic.feature.reader.engine.WebtoonStreamItem
import com.purecomic.feature.reader.engine.resolveWebtoonAnchorTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WebtoonChapterWindowTest {

    private fun pageItems(prefix: String, count: Int) =
        (0 until count).map { ReaderPageItem(it, "https://img.example/$prefix/$it.jpg", "https://img.example/$prefix/$it.jpg", false, emptyMap()) }

    private fun pageImages(prefix: String, count: Int) =
        (0 until count).map { PageImage(it, "https://img.example/$prefix/$it.jpg") }

    private fun chapter(index: Int, pageCount: Int) =
        LoadedWebtoonChapter(index, "/c$index", "第${index + 1}话", pageItems("c$index", pageCount))

    private class FakeSource(
        private val chapters: List<Chapter>,
        private val pagesByPath: Map<String, List<PageImage>>,
    ) : ComicSource {
        override val id = "fake"
        override val name = "Fake"
        override val engineType = EngineType.ZSCOMIC
        override val capabilities = SourceCapabilities()
        override suspend fun getCategories() = emptyList<CategoryTab>()
        override suspend fun getCategoryComics(categoryUrl: String, page: Int) = PagedResult<ComicSummary>(emptyList(), page, false)
        override suspend fun search(query: String, page: Int) = PagedResult<ComicSummary>(emptyList(), page, false)
        override suspend fun getDetail(comicId: String) = ComicDetail(comicId, id, "Stream Comic", "", chapters = chapters)
        override suspend fun getChapterImages(comicId: String, chapterPath: String) = pagesByPath[chapterPath].orEmpty()
        override suspend fun getImageHeaders(imageUrl: String) = emptyMap<String, String>()
    }

    private val noOpPrefetcher = object : ReaderImagePrefetcher {
        override fun prefetch(url: String, headers: Map<String, String>) = Unit
        override fun cancel(url: String) = Unit
        override fun cancelAll() = Unit
    }

    private val passThroughCf = object : ReaderCfHandler {
        override suspend fun <T> runWithCfRetry(block: suspend () -> T): T = block()
        override suspend fun requestVerification(challenge: CloudflareChallengeException) = false
    }

    private val fakeWorkRepo = object : WorkRepository {
        override fun observeFavorites(): Flow<List<Work>> = MutableStateFlow(emptyList())
        override fun observeAll(): Flow<List<Work>> = MutableStateFlow(emptyList())
        override suspend fun getById(workId: String) = Work(workId, "Stream Comic")
        override suspend fun upsert(work: Work) = Unit
        override suspend fun setFavorite(workId: String, isFavorite: Boolean) = Unit
        override suspend fun setPinned(workId: String, isPinned: Boolean) = Unit
        override suspend fun updateReaderModeOverride(workId: String, mode: ReaderMode?) = Unit
        override suspend fun addReadSeconds(workId: String, deltaSeconds: Long) = Unit
        override suspend fun delete(workId: String) = Unit
    }

    private class RecordingProgressRepo : ReadingProgressRepository {
        val saved = mutableListOf<ReadingProgress>()
        override fun observeProgress(workId: String): Flow<ReadingProgress?> = MutableStateFlow(saved.lastOrNull())
        override fun observeRecent(limit: Int): Flow<List<ReadingProgress>> = MutableStateFlow(saved.toList())
        override suspend fun getProgress(workId: String): ReadingProgress? = saved.lastOrNull()
        override suspend fun saveProgress(progress: ReadingProgress) { saved.add(progress) }
        override suspend fun deleteProgress(workId: String) { saved.clear() }
    }

    @Test
    fun appendNextFlattensDividerAndPagesWithZeroDeltaUnderLimit() {
        val window = WebtoonChapterWindow(maxChapters = 3)
        val init = window.resetTo(chapter(0, 5))
        assertEquals(6, init.items.size)
        assertEquals(0, init.scrollIndexDelta)
        assertTrue(init.items[0] is WebtoonStreamItem.ChapterDivider)
        assertTrue(init.items[1] is WebtoonStreamItem.PageItem)

        val appended = window.appendNext(chapter(1, 4))!!
        assertEquals(11, appended.items.size)
        assertEquals(0, appended.scrollIndexDelta)
        assertEquals(0, appended.startChapterIndex)
        assertEquals(1, appended.endChapterIndex)
        assertEquals("/c1", (appended.items[6] as WebtoonStreamItem.ChapterDivider).chapterPath)
    }

    @Test
    fun prependPreviousReturnsExactPositiveDeltaKeepingAnchorKeyStable() {
        val window = WebtoonChapterWindow(maxChapters = 3)
        val init = window.resetTo(chapter(2, 6))
        val anchorOldIndex = 1 // First page of chapter 2
        val anchorKey = init.items[anchorOldIndex].key

        val prepended = window.prependPrevious(chapter(1, 8))!!
        val expectedDelta = 1 + 8
        assertEquals(expectedDelta, prepended.scrollIndexDelta)
        assertEquals(1, prepended.startChapterIndex)
        assertEquals(2, prepended.endChapterIndex)
        assertEquals(anchorKey, prepended.items[anchorOldIndex + prepended.scrollIndexDelta].key)
    }

    @Test
    fun windowPrunesFarthestChapterWhenExceedingThreeChapters() {
        val window = WebtoonChapterWindow(maxChapters = 3)
        window.resetTo(chapter(0, 4)) // 5 items
        window.appendNext(chapter(1, 5)) // 6 items
        window.appendNext(chapter(2, 6)) // 7 items -> total 18

        // Appending chapter 3 prunes chapter 0 (5 items) => delta = -5
        val appended = window.appendNext(chapter(3, 3))!!
        assertEquals(3, window.loadedChapterCount())
        assertEquals(-5, appended.scrollIndexDelta)
        assertEquals(1, appended.startChapterIndex)
        assertEquals(3, appended.endChapterIndex)

        // Prepending chapter 0 adds 5 items and prunes tail chapter 3 => delta = +5
        val prepended = window.prependPrevious(chapter(0, 4))!!
        assertEquals(3, window.loadedChapterCount())
        assertEquals(5, prepended.scrollIndexDelta)
        assertEquals(0, prepended.startChapterIndex)
        assertEquals(2, prepended.endChapterIndex)
    }

    @Test
    fun updatePageAndPositionMappingWorkAcrossChapters() {
        val window = WebtoonChapterWindow(maxChapters = 3)
        window.resetTo(chapter(0, 3)) // indices: 0=div, 1..3=pages
        window.appendNext(chapter(1, 2)) // indices: 4=div, 5..6=pages

        val updated = window.updatePage("/c1", 1) { it.copy(errorMessage = "boom") }
        assertNotNull(updated)
        val item = updated!![6] as WebtoonStreamItem.PageItem
        assertEquals("boom", item.page.errorMessage)

        assertEquals(5, window.findFlatIndex(1, 0))
        val pos = window.resolvePosition(6)!!
        assertEquals(1, pos.chapterIndex)
        assertEquals("/c1", pos.chapterPath)
        assertEquals(1, pos.pageIndex)

        val divPos = window.resolvePosition(4)!!
        assertEquals(1, divPos.chapterIndex)
        assertEquals(0, divPos.pageIndex)
    }

    @Test
    fun engineStreamsAdjacentChaptersUpdatesProgressAndRespectsIncognito() = runTest {
        val chapters = (0..3).map { Chapter("c$it", "第${it + 1}话", "/c$it", it) }
        val pages = chapters.associate { ch -> ch.path to pageImages(ch.id, 15) }
        val source = FakeSource(chapters, pages)
        val progressRepo = RecordingProgressRepo()
        val prefsFlow = MutableStateFlow(UserPreferences(defaultReaderMode = ReaderMode.WEBTOON))
        val prefsRepo = object : PreferencesRepository {
            override val preferences: Flow<UserPreferences> = prefsFlow
            override suspend fun update(transform: (UserPreferences) -> UserPreferences) { prefsFlow.value = transform(prefsFlow.value) }
        }
        var now = 1_000L
        val engine = ReaderEngine(
            args = ReaderLaunchArgs("w1", "fake", "100", "/c1", "第2话"),
            scope = backgroundScope,
            sourceProvider = object : ReaderSourceProvider { override fun getSource(sourceId: String) = source },
            cfHandler = passThroughCf,
            prefetcher = noOpPrefetcher,
            workRepository = fakeWorkRepo,
            progressRepository = progressRepo,
            preferencesRepository = prefsRepo,
            debounceMs = 200L,
            clockMillis = { now },
        )
        runCurrent()
        assertEquals(1, engine.uiState.value.currentChapterIndex)
        assertEquals(16, engine.uiState.value.webtoonItems.size)
        assertNull(engine.uiState.value.webtoonScrollCompensation)

        // User scrolls up near page 0 -> seamless prepend of chapter 0 with +16 compensation.
        engine.onIntent(ReaderUiIntent.OnWebtoonPositionChanged(flatIndex = 1, userScrolled = true))
        runCurrent()
        assertEquals(0, engine.uiState.value.webtoonWindowStartChapter)
        assertEquals(16, engine.uiState.value.webtoonScrollCompensation?.deltaItems)

        // Scroll past 50% of chapter 1 (flatIndex = 16 + 10 = 26) -> appends chapter 2 seamlessly.
        engine.onIntent(ReaderUiIntent.OnWebtoonPositionChanged(flatIndex = 26, userScrolled = true))
        runCurrent()
        assertEquals(2, engine.uiState.value.webtoonWindowEndChapter)

        // Cross into chapter 2 page 1 (flatIndex = 16 + 16 + 2 = 34) -> active chapter & progress follow.
        now += 2_000L
        engine.onIntent(ReaderUiIntent.OnWebtoonPositionChanged(flatIndex = 34, userScrolled = true))
        runCurrent()
        assertEquals(2, engine.uiState.value.currentChapterIndex)
        assertEquals("第3话", engine.uiState.value.currentChapterTitle)
        assertEquals(1, engine.uiState.value.currentPageIndex)
        advanceTimeBy(250L)
        runCurrent()
        assertEquals(2, progressRepo.saved.last().chapterIndex)
        assertEquals(1, progressRepo.saved.last().pageIndex)

        // Enable incognito -> no further progress writes.
        val countBeforeIncognito = progressRepo.saved.size
        prefsFlow.value = prefsFlow.value.copy(incognitoMode = true)
        runCurrent()
        engine.onIntent(ReaderUiIntent.OnWebtoonPositionChanged(flatIndex = 35, userScrolled = true))
        advanceTimeBy(500L)
        runCurrent()
        assertEquals(countBeforeIncognito, progressRepo.saved.size)
    }

    @Test
    fun rapidScrollingAcrossFiveChaptersStaysBoundedOnImmediateDispatcher() = runTest {
        val chapters = (0..5).map { Chapter("c$it", "第${it + 1}话", "/c$it", it) }
        val pages = chapters.associate { ch -> ch.path to pageImages(ch.id, 5) }
        val source = FakeSource(chapters, pages)
        val prefsRepo = object : PreferencesRepository {
            private val flow = MutableStateFlow(UserPreferences(defaultReaderMode = ReaderMode.WEBTOON))
            override val preferences: Flow<UserPreferences> = flow
            override suspend fun update(transform: (UserPreferences) -> UserPreferences) { flow.value = transform(flow.value) }
        }
        val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler))
        try {
            val engine = ReaderEngine(
                args = ReaderLaunchArgs("w1", "fake", "100", "/c0", "第1话"),
                scope = scope,
                sourceProvider = object : ReaderSourceProvider { override fun getSource(sourceId: String) = source },
                cfHandler = passThroughCf,
                prefetcher = noOpPrefetcher,
                workRepository = fakeWorkRepo,
                progressRepository = RecordingProgressRepo(),
                preferencesRepository = prefsRepo,
            )
            // Walk across all 6 chapters triggering continuous appends & head pruning.
            repeat(5) {
                val tail = engine.uiState.value.webtoonItems.lastIndex
                engine.onIntent(ReaderUiIntent.OnWebtoonPositionChanged(flatIndex = tail, userScrolled = true))
                val loadedSpan = engine.uiState.value.webtoonWindowEndChapter - engine.uiState.value.webtoonWindowStartChapter + 1
                assertTrue("Expected <= 3 chapters in window, got $loadedSpan", loadedSpan <= 3)
            }
            assertEquals(5, engine.uiState.value.webtoonWindowEndChapter)
            assertEquals(3, engine.uiState.value.webtoonWindowStartChapter)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun scenarioA_appendNextWithoutHeadPruneProducesNoScrollCompensation() = runTest {
        val chapters = (0..1).map { Chapter("c$it", "第${it + 1}话", "/c$it", it) }
        val pages = chapters.associate { ch -> ch.path to pageImages(ch.id, 15) }
        val source = FakeSource(chapters, pages)
        val prefsRepo = object : PreferencesRepository {
            private val flow = MutableStateFlow(UserPreferences(defaultReaderMode = ReaderMode.WEBTOON))
            override val preferences: Flow<UserPreferences> = flow
            override suspend fun update(transform: (UserPreferences) -> UserPreferences) { flow.value = transform(flow.value) }
        }
        val engine = ReaderEngine(
            args = ReaderLaunchArgs("w1", "fake", "100", "/c0", "第1话"),
            scope = backgroundScope,
            sourceProvider = object : ReaderSourceProvider { override fun getSource(sourceId: String) = source },
            cfHandler = passThroughCf,
            prefetcher = noOpPrefetcher,
            workRepository = fakeWorkRepo,
            progressRepository = RecordingProgressRepo(),
            preferencesRepository = prefsRepo,
        )
        runCurrent()
        val beforeItems = engine.uiState.value.webtoonItems
        val lastPageFlatIdx = beforeItems.lastIndex // Chapter 0 last page (page 5)
        engine.onIntent(ReaderUiIntent.OnWebtoonPositionChanged(flatIndex = lastPageFlatIdx, userScrolled = true))
        runCurrent()

        val afterState = engine.uiState.value
        assertEquals(0, afterState.webtoonWindowStartChapter)
        assertEquals(1, afterState.webtoonWindowEndChapter)
        assertNull(afterState.webtoonScrollCompensation)
        assertNull(resolveWebtoonAnchorTarget(beforeItems, afterState.webtoonItems, lastPageFlatIdx, null))
        assertNull(resolveWebtoonAnchorTarget(beforeItems, afterState.webtoonItems, lastPageFlatIdx, WebtoonScrollCompensation(1L, 0)))
    }

    @Test
    fun scenarioB_headPruneOnAppendPinsCurrentLastPageAndNeverFallsBackToZero() {
        val window = WebtoonChapterWindow(maxChapters = 3)
        window.resetTo(chapter(0, 4)) // 5 items (0..4)
        window.appendNext(chapter(1, 5)) // 6 items (5..10)
        val threeChapters = window.appendNext(chapter(2, 6))!! // 7 items (11..17), ch2 last page at 17
        val prevItems = threeChapters.items
        val lastPageFlatIdx = prevItems.lastIndex
        val lastPageKey = prevItems[lastPageFlatIdx].key

        val afterPrune = window.appendNext(chapter(3, 4))!! // prunes ch0 (5 items) => delta = -5
        val comp = WebtoonScrollCompensation(nonce = 1L, deltaItems = afterPrune.scrollIndexDelta)
        assertEquals(-5, afterPrune.scrollIndexDelta)

        val anchorTarget = resolveWebtoonAnchorTarget(prevItems, afterPrune.items, lastPageFlatIdx, comp)
        assertNotNull(anchorTarget)
        assertEquals(lastPageKey, afterPrune.items[anchorTarget!!].key)
        assertEquals(lastPageFlatIdx - 5, anchorTarget)

        // When liveKey is missing (e.g. already pruned), must return null and never jump to index 0 or page 1.
        assertNull(resolveWebtoonAnchorTarget(prevItems, afterPrune.items, currentFirstVisibleIndex = 1, compensation = comp))
    }

    @Test
    fun scenarioC_appendNextFailureKeepsWindowAndLastPageIntact() = runTest {
        val chapters = (0..1).map { Chapter("c$it", "第${it + 1}话", "/c$it", it) }
        val failingSource = object : ComicSource {
            override val id = "fake"
            override val name = "Fake"
            override val engineType = EngineType.ZSCOMIC
            override val capabilities = SourceCapabilities()
            override suspend fun getCategories() = emptyList<CategoryTab>()
            override suspend fun getCategoryComics(categoryUrl: String, page: Int) = PagedResult<ComicSummary>(emptyList(), page, false)
            override suspend fun search(query: String, page: Int) = PagedResult<ComicSummary>(emptyList(), page, false)
            override suspend fun getDetail(comicId: String) = ComicDetail(comicId, id, "Stream Comic", "", chapters = chapters)
            override suspend fun getChapterImages(comicId: String, chapterPath: String): List<PageImage> {
                if (chapterPath == "/c1") throw RuntimeException("network error")
                return pageImages("c0", 6)
            }
            override suspend fun getImageHeaders(imageUrl: String) = emptyMap<String, String>()
        }
        val prefsRepo = object : PreferencesRepository {
            private val flow = MutableStateFlow(UserPreferences(defaultReaderMode = ReaderMode.WEBTOON))
            override val preferences: Flow<UserPreferences> = flow
            override suspend fun update(transform: (UserPreferences) -> UserPreferences) { flow.value = transform(flow.value) }
        }
        val engine = ReaderEngine(
            args = ReaderLaunchArgs("w1", "fake", "100", "/c0", "第1话"),
            scope = backgroundScope,
            sourceProvider = object : ReaderSourceProvider { override fun getSource(sourceId: String) = failingSource },
            cfHandler = passThroughCf,
            prefetcher = noOpPrefetcher,
            workRepository = fakeWorkRepo,
            progressRepository = RecordingProgressRepo(),
            preferencesRepository = prefsRepo,
        )
        runCurrent()
        val initialItems = engine.uiState.value.webtoonItems
        val lastFlat = initialItems.lastIndex
        engine.onIntent(ReaderUiIntent.OnWebtoonPositionChanged(flatIndex = lastFlat, userScrolled = true))
        runCurrent()

        val afterState = engine.uiState.value
        assertEquals(initialItems, afterState.webtoonItems)
        assertEquals(0, afterState.currentChapterIndex)
        assertEquals(5, afterState.currentPageIndex)
        assertNull(afterState.webtoonScrollCompensation)
    }
}
