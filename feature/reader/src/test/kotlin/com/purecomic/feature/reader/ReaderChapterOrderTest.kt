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
import com.purecomic.feature.reader.engine.BoundaryDirection
import com.purecomic.feature.reader.engine.BoundaryTransitionDecision
import com.purecomic.feature.reader.engine.ChapterTransitionGuard
import com.purecomic.feature.reader.engine.LoadedWebtoonChapter
import com.purecomic.feature.reader.engine.ReaderCfHandler
import com.purecomic.feature.reader.engine.ReaderEngine
import com.purecomic.feature.reader.engine.ReaderImagePrefetcher
import com.purecomic.feature.reader.engine.ReaderLaunchArgs
import com.purecomic.feature.reader.engine.ReaderPageItem
import com.purecomic.feature.reader.engine.ReaderSourceProvider
import com.purecomic.feature.reader.engine.ReaderUiIntent
import com.purecomic.feature.reader.engine.WebtoonChapterWindow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderChapterOrderTest {

    private fun pageItems(prefix: String, count: Int) =
        (0 until count).map { ReaderPageItem(it, "https://img.example/$prefix/$it.jpg", "https://img.example/$prefix/$it.jpg", false, emptyMap()) }

    private fun pageImages(prefix: String, count: Int) =
        (0 until count).map { PageImage(it, "https://img.example/$prefix/$it.jpg") }

    private fun loaded(index: Int, pageCount: Int) =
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
        override suspend fun getDetail(comicId: String) = ComicDetail(comicId, id, "Order Comic", "", chapters = chapters)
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
        override suspend fun getById(workId: String) = Work(workId, "Order Comic")
        override suspend fun upsert(work: Work) = Unit
        override suspend fun setFavorite(workId: String, isFavorite: Boolean) = Unit
        override suspend fun setPinned(workId: String, isPinned: Boolean) = Unit
        override suspend fun updateReaderModeOverride(workId: String, mode: ReaderMode?) = Unit
        override suspend fun addReadSeconds(workId: String, deltaSeconds: Long) = Unit
        override suspend fun delete(workId: String) = Unit
    }

    private class FakeProgressRepo : ReadingProgressRepository {
        val saved = mutableListOf<ReadingProgress>()
        override fun observeProgress(workId: String): Flow<ReadingProgress?> = MutableStateFlow(saved.lastOrNull())
        override fun observeRecent(limit: Int): Flow<List<ReadingProgress>> = MutableStateFlow(saved.toList())
        override suspend fun getProgress(workId: String): ReadingProgress? = saved.lastOrNull()
        override suspend fun saveProgress(progress: ReadingProgress) { saved.add(progress) }
        override suspend fun deleteProgress(workId: String) { saved.clear() }
    }

    @Test
    fun reversedWebtoonWindowAppendsLowerIndexAndPrependsHigherIndex() {
        val window = WebtoonChapterWindow(maxChapters = 3)
        val init = window.resetTo(loaded(2, 5), isReversed = true, totalChapters = 5)
        assertEquals(2, init.startChapterIndex)
        assertEquals(2, init.endChapterIndex)
        assertEquals(1, window.nextChapterIndexToAppend(5))
        assertEquals(3, window.prevChapterIndexToPrepend(5))

        // Appending chapter 3 in reversed mode must be rejected; chapter 1 succeeds.
        assertNull(window.appendNext(loaded(3, 4)))
        val appended = window.appendNext(loaded(1, 4))
        assertNotNull(appended)
        assertEquals(2, appended!!.startChapterIndex)
        assertEquals(1, appended.endChapterIndex)
        assertEquals(0, appended.scrollIndexDelta)

        // Prepending chapter 3 succeeds with exact positive delta.
        val prepended = window.prependPrevious(loaded(3, 6))
        assertNotNull(prepended)
        assertEquals(3, prepended!!.startChapterIndex)
        assertEquals(1, prepended.endChapterIndex)
        assertEquals(7, prepended.scrollIndexDelta)
    }

    @Test
    fun reversedOrderReversesWebtoonStreamingAndPagedNextPrevChapter() = runTest {
        val chapters = (0..4).map { Chapter("c$it", "第${it + 1}话", "/c$it", it) }
        val pages = chapters.associate { ch -> ch.path to pageImages(ch.id, 15) }
        val source = FakeSource(chapters, pages)
        val prefsFlow = MutableStateFlow(
            UserPreferences(
                defaultReaderMode = ReaderMode.WEBTOON,
                reversedChapterWorkIds = setOf("w1"),
            ),
        )
        val prefsRepo = object : PreferencesRepository {
            override val preferences: Flow<UserPreferences> = prefsFlow
            override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
                prefsFlow.value = transform(prefsFlow.value)
            }
        }
        val engine = ReaderEngine(
            args = ReaderLaunchArgs("w1", "fake", "100", "/c2", "第3话"),
            scope = backgroundScope,
            sourceProvider = object : ReaderSourceProvider { override fun getSource(sourceId: String) = source },
            cfHandler = passThroughCf,
            prefetcher = noOpPrefetcher,
            workRepository = fakeWorkRepo,
            progressRepository = FakeProgressRepo(),
            preferencesRepository = prefsRepo,
        )
        runCurrent()
        assertTrue(engine.uiState.value.isChapterOrderReversed)
        assertEquals(2, engine.uiState.value.currentChapterIndex)

        // Scroll to bottom of chapter 2 -> appends canonical index 1 (not 3).
        val lastFlat = engine.uiState.value.webtoonItems.lastIndex
        engine.onIntent(ReaderUiIntent.OnWebtoonPositionChanged(flatIndex = lastFlat, userScrolled = true))
        runCurrent()
        assertEquals(1, engine.uiState.value.webtoonWindowEndChapter)

        // Scroll to top of chapter 2 -> prepends canonical index 3 (not 1).
        engine.onIntent(ReaderUiIntent.OnWebtoonPositionChanged(flatIndex = 1, userScrolled = true))
        runCurrent()
        assertEquals(3, engine.uiState.value.webtoonWindowStartChapter)

        // Switch to paged mode: NextChapter advances 2 -> 1, PrevChapter returns 1 -> 2.
        engine.onIntent(ReaderUiIntent.SetReaderMode(ReaderMode.LTR))
        runCurrent()
        engine.onIntent(ReaderUiIntent.NextChapter)
        runCurrent()
        assertEquals(1, engine.uiState.value.currentChapterIndex)

        engine.onIntent(ReaderUiIntent.PrevChapter)
        runCurrent()
        assertEquals(2, engine.uiState.value.currentChapterIndex)
    }

    @Test
    fun midReadingTogglePreservesCurrentChapterAndPageWhileRebuildingWindow() = runTest {
        val chapters = (0..4).map { Chapter("c$it", "第${it + 1}话", "/c$it", it) }
        val pages = chapters.associate { ch -> ch.path to pageImages(ch.id, 15) }
        val source = FakeSource(chapters, pages)
        val prefsFlow = MutableStateFlow(UserPreferences(defaultReaderMode = ReaderMode.WEBTOON))
        val prefsRepo = object : PreferencesRepository {
            override val preferences: Flow<UserPreferences> = prefsFlow
            override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
                prefsFlow.value = transform(prefsFlow.value)
            }
        }
        val engine = ReaderEngine(
            args = ReaderLaunchArgs("w1", "fake", "100", "/c2", "第3话"),
            scope = backgroundScope,
            sourceProvider = object : ReaderSourceProvider { override fun getSource(sourceId: String) = source },
            cfHandler = passThroughCf,
            prefetcher = noOpPrefetcher,
            workRepository = fakeWorkRepo,
            progressRepository = FakeProgressRepo(),
            preferencesRepository = prefsRepo,
        )
        runCurrent()
        // Move to page 9 (past 50% of 15-page chapter 2) -> appends chapter 3 in normal order.
        engine.onIntent(ReaderUiIntent.OnWebtoonPositionChanged(flatIndex = 10, userScrolled = true))
        runCurrent()
        assertEquals(2, engine.uiState.value.currentChapterIndex)
        assertEquals(9, engine.uiState.value.currentPageIndex)
        assertEquals(3, engine.uiState.value.webtoonWindowEndChapter)

        // Toggle chapter order mid-reading: stays on chapter 2 page 9, persists workId, rebuilds to append chapter 1.
        engine.onIntent(ReaderUiIntent.ToggleChapterOrder)
        runCurrent()
        assertTrue(engine.uiState.value.isChapterOrderReversed)
        assertTrue("w1" in prefsFlow.value.reversedChapterWorkIds)
        assertEquals(2, engine.uiState.value.currentChapterIndex)
        assertEquals(9, engine.uiState.value.currentPageIndex)
        assertEquals(2, engine.uiState.value.webtoonWindowStartChapter)
        assertEquals(1, engine.uiState.value.webtoonWindowEndChapter)

        // Toggle back to normal order: removes workId, stays on chapter 2 page 9, rebuilds to append chapter 3.
        engine.onIntent(ReaderUiIntent.ToggleChapterOrder)
        runCurrent()
        assertFalse(engine.uiState.value.isChapterOrderReversed)
        assertFalse("w1" in prefsFlow.value.reversedChapterWorkIds)
        assertEquals(2, engine.uiState.value.currentChapterIndex)
        assertEquals(9, engine.uiState.value.currentPageIndex)
        assertEquals(3, engine.uiState.value.webtoonWindowEndChapter)
    }

    @Test
    fun transitionGuardFollowsReversedDirectionAndBoundaryToasts() {
        var now = 10_000L
        val guard = ChapterTransitionGuard(cooldownMs = 500L, clockMillis = { now })

        val next = guard.evaluate(BoundaryDirection.NEXT, true, false, currentChapterIndex = 2, chapterCount = 5, isReversed = true)
        assertEquals(BoundaryTransitionDecision.Switch(targetChapterIndex = 1, startAtEnd = false), next)

        now += 1_000L
        val prev = guard.evaluate(BoundaryDirection.PREVIOUS, true, false, currentChapterIndex = 2, chapterCount = 5, isReversed = true)
        assertEquals(BoundaryTransitionDecision.Switch(targetChapterIndex = 3, startAtEnd = true), prev)

        now += 1_000L
        val atEnd = guard.evaluate(BoundaryDirection.NEXT, true, false, currentChapterIndex = 0, chapterCount = 5, isReversed = true)
        assertEquals(BoundaryTransitionDecision.BoundaryToast("已是最后一话"), atEnd)

        now += 1_000L
        val atStart = guard.evaluate(BoundaryDirection.PREVIOUS, true, false, currentChapterIndex = 4, chapterCount = 5, isReversed = true)
        assertEquals(BoundaryTransitionDecision.BoundaryToast("已是第一话"), atStart)
    }
}
