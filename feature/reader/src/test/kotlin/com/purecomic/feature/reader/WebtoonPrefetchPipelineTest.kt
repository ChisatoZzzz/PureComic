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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class WebtoonPrefetchPipelineTest {

    private fun pageItems(prefix: String, count: Int) =
        (0 until count).map { ReaderPageItem(it, "https://img.example/$prefix/$it.jpg", "https://img.example/$prefix/$it.jpg", false, emptyMap()) }

    private fun pageImages(prefix: String, count: Int, lazy: Boolean = false) =
        (0 until count).map { PageImage(it, if (lazy) "lazy:$prefix:$it" else "https://img.example/$prefix/$it.jpg", isLazy = lazy) }

    private class RecordingPrefetcher : ReaderImagePrefetcher {
        val records = mutableListOf<Pair<String, Int?>>()
        val cancelled = mutableListOf<String>()
        override fun prefetch(url: String, headers: Map<String, String>) {
            synchronized(records) { records.add(url to null) }
        }
        override fun prefetch(url: String, headers: Map<String, String>, targetWidthPx: Int?) {
            synchronized(records) { records.add(url to targetWidthPx) }
        }
        override fun cancel(url: String) {
            synchronized(cancelled) { cancelled.add(url) }
        }
        override fun cancelAll() {
            synchronized(cancelled) { cancelled.add("<ALL>") }
        }
    }

    private val passThroughCf = object : ReaderCfHandler {
        override suspend fun <T> runWithCfRetry(block: suspend () -> T): T = block()
        override suspend fun requestVerification(challenge: CloudflareChallengeException) = false
    }

    private val fakeWorkRepo = object : WorkRepository {
        override fun observeFavorites(): Flow<List<Work>> = MutableStateFlow(emptyList())
        override fun observeAll(): Flow<List<Work>> = MutableStateFlow(emptyList())
        override suspend fun getById(workId: String) = Work(workId, "Prefetch Comic")
        override suspend fun upsert(work: Work) = Unit
        override suspend fun setFavorite(workId: String, isFavorite: Boolean) = Unit
        override suspend fun setPinned(workId: String, isPinned: Boolean) = Unit
        override suspend fun updateReaderModeOverride(workId: String, mode: ReaderMode?) = Unit
        override suspend fun addReadSeconds(workId: String, deltaSeconds: Long) = Unit
        override suspend fun delete(workId: String) = Unit
    }

    private val fakeProgressRepo = object : ReadingProgressRepository {
        override fun observeProgress(workId: String): Flow<ReadingProgress?> = MutableStateFlow(null)
        override fun observeRecent(limit: Int): Flow<List<ReadingProgress>> = MutableStateFlow(emptyList())
        override suspend fun getProgress(workId: String): ReadingProgress? = null
        override suspend fun saveProgress(progress: ReadingProgress) = Unit
        override suspend fun deleteProgress(workId: String) = Unit
    }

    private fun webtoonPrefsRepo() = object : PreferencesRepository {
        private val flow = MutableStateFlow(UserPreferences(defaultReaderMode = ReaderMode.WEBTOON))
        override val preferences: Flow<UserPreferences> = flow
        override suspend fun update(transform: (UserPreferences) -> UserPreferences) { flow.value = transform(flow.value) }
    }

    @Test
    fun windowTriggersAppendAtHalfProgressOrSixRemainingAndImmediatelyForShortChapter() {
        val window = WebtoonChapterWindow(maxChapters = 3)

        // 20-page chapter: flat 0=div, 1..20=pages (0..19)
        window.resetTo(LoadedWebtoonChapter(0, "/c0", "第1话", pageItems("c0", 20)), totalChapters = 3)
        assertFalse(window.shouldAppendNext(flatIndex = 1, totalChapters = 3))  // page 0
        assertFalse(window.shouldAppendNext(flatIndex = 9, totalChapters = 3))  // page 8 (9/20 = 45%, 11 remaining)
        assertTrue(window.shouldAppendNext(flatIndex = 10, totalChapters = 3))  // page 9 (10/20 = 50%!)
        assertTrue(window.shouldAppendNext(flatIndex = 14, totalChapters = 3))  // page 13 (6 remaining)

        // Short chapter (6 pages <= 10): triggers immediately at page 0
        window.resetTo(LoadedWebtoonChapter(0, "/c0", "第1话", pageItems("c0", 6)), totalChapters = 3)
        assertTrue(window.shouldAppendNext(flatIndex = 1, totalChapters = 3))

        // Prepend threshold: <= 6 pages from top of 20-page chapter, or anywhere in <= 10-page chapter
        window.resetTo(LoadedWebtoonChapter(1, "/c1", "第2话", pageItems("c1", 20)), totalChapters = 3)
        assertTrue(window.shouldPrependPrevious(flatIndex = 7, totalChapters = 3))  // page 6 <= 6
        assertFalse(window.shouldPrependPrevious(flatIndex = 8, totalChapters = 3)) // page 7 > 6
    }

    @Test
    fun shortChapterAppendsNextImmediatelyAndNonFirstChapterWarmsPrevTailWithoutMovingViewport() = runTest {
        val chapters = listOf(
            Chapter("c0", "第1话", "/c0", 0),
            Chapter("c1", "第2话", "/c1", 1),
            Chapter("c2", "第3话", "/c2", 2),
        )
        val fetchCounts = mutableMapOf<String, Int>()
        val source = object : ComicSource {
            override val id = "fake"
            override val name = "Fake"
            override val engineType = EngineType.ZSCOMIC
            override val capabilities = SourceCapabilities()
            override suspend fun getCategories() = emptyList<CategoryTab>()
            override suspend fun getCategoryComics(categoryUrl: String, page: Int) = PagedResult<ComicSummary>(emptyList(), page, false)
            override suspend fun search(query: String, page: Int) = PagedResult<ComicSummary>(emptyList(), page, false)
            override suspend fun getDetail(comicId: String) = ComicDetail(comicId, id, "Short Comic", "", chapters = chapters)
            override suspend fun getChapterImages(comicId: String, chapterPath: String): List<PageImage> {
                fetchCounts[chapterPath] = (fetchCounts[chapterPath] ?: 0) + 1
                return pageImages(chapterPath.removePrefix("/"), 6)
            }
            override suspend fun getImageHeaders(imageUrl: String) = emptyMap<String, String>()
        }
        val prefetcher = RecordingPrefetcher()
        val engine = ReaderEngine(
            args = ReaderLaunchArgs("w1", "fake", "100", "/c1", "第2话"),
            scope = backgroundScope,
            sourceProvider = object : ReaderSourceProvider { override fun getSource(sourceId: String) = source },
            cfHandler = passThroughCf,
            prefetcher = prefetcher,
            workRepository = fakeWorkRepo,
            progressRepository = fakeProgressRepo,
            preferencesRepository = webtoonPrefsRepo(),
            prefetchDebounceMs = 0L,
        )
        engine.onIntent(ReaderUiIntent.UpdateWebtoonDecodeWidth(1360))
        runCurrent()

        val state = engine.uiState.value
        // Short chapter c1 (6 pages <= 10) immediately appended c2, while c0 is warmed in cache ONLY (not prepended yet).
        assertEquals(1, state.webtoonWindowStartChapter)
        assertEquals(2, state.webtoonWindowEndChapter)
        assertNull(state.webtoonScrollCompensation)
        assertEquals(1, fetchCounts["/c0"])
        assertEquals(1, fetchCounts["/c1"])
        assertEquals(1, fetchCounts["/c2"])

        // Previous chapter's last 3 images (c0/3, c0/4, c0/5) were warmed into prefetcher with exact targetWidthPx.
        val warmedUrls = prefetcher.records.map { it.first }
        assertTrue(warmedUrls.contains("https://img.example/c0/3.jpg"))
        assertTrue(warmedUrls.contains("https://img.example/c0/4.jpg"))
        assertTrue(warmedUrls.contains("https://img.example/c0/5.jpg"))
        assertTrue(prefetcher.records.filter { it.first.contains("/c0/") }.all { it.second == 1360 })

        // User touches and scrolls up -> c0 prepends instantaneously from cache (zero additional fetch!).
        engine.onIntent(ReaderUiIntent.OnWebtoonPositionChanged(flatIndex = 1, userScrolled = true))
        runCurrent()
        assertEquals(0, engine.uiState.value.webtoonWindowStartChapter)
        assertEquals(1, fetchCounts["/c0"])
    }

    @Test
    fun crossChapterFlatStreamPrefetchesForwardFiveBackwardTwoWithSemaphoreThree() = runTest {
        val chapters = listOf(
            Chapter("c0", "第1话", "/c0", 0),
            Chapter("c1", "第2话", "/c1", 1),
        )
        val inFlight = AtomicInteger(0)
        val maxInFlight = AtomicInteger(0)
        val source = object : ComicSource {
            override val id = "lazy"
            override val name = "Lazy"
            override val engineType = EngineType.ZSCOMIC
            override val capabilities = SourceCapabilities(supportsLazyImage = true)
            override suspend fun getCategories() = emptyList<CategoryTab>()
            override suspend fun getCategoryComics(categoryUrl: String, page: Int) = PagedResult<ComicSummary>(emptyList(), page, false)
            override suspend fun search(query: String, page: Int) = PagedResult<ComicSummary>(emptyList(), page, false)
            override suspend fun getDetail(comicId: String) = ComicDetail(comicId, id, "Cross Comic", "", chapters = chapters)
            override suspend fun getChapterImages(comicId: String, chapterPath: String) =
                pageImages(chapterPath.removePrefix("/"), 12, lazy = true)
            override suspend fun resolveLazyImage(lazyUrl: String): String {
                val cur = inFlight.incrementAndGet()
                maxInFlight.updateAndGet { prev -> maxOf(prev, cur) }
                try {
                    delay(40L)
                    return "https://cdn.example/$lazyUrl.jpg"
                } finally {
                    inFlight.decrementAndGet()
                }
            }
            override suspend fun getImageHeaders(imageUrl: String) = emptyMap<String, String>()
        }
        val prefetcher = RecordingPrefetcher()
        val engine = ReaderEngine(
            args = ReaderLaunchArgs("w1", "lazy", "100", "/c0", "第1话"),
            scope = backgroundScope,
            sourceProvider = object : ReaderSourceProvider { override fun getSource(sourceId: String) = source },
            cfHandler = passThroughCf,
            prefetcher = prefetcher,
            workRepository = fakeWorkRepo,
            progressRepository = fakeProgressRepo,
            preferencesRepository = webtoonPrefsRepo(),
            prefetchDebounceMs = 70L,
            maxConcurrentPrefetches = 3,
        )
        engine.onIntent(ReaderUiIntent.UpdateWebtoonDecodeWidth(1440))
        advanceTimeBy(150L)
        runCurrent()

        // Scroll to page 9 of c0 (flatIndex = 10; remaining = 2 -> c1 is appended; +5 spans c0:10, c0:11, c1:0, c1:1, c1:2; -2 spans c0:8, c0:7).
        engine.onIntent(ReaderUiIntent.OnWebtoonPositionChanged(flatIndex = 10, userScrolled = true))
        advanceTimeBy(400L)
        runCurrent()

        assertEquals(1, engine.uiState.value.webtoonWindowEndChapter)
        assertTrue("Expected max concurrent prefetches <= 3, got ${maxInFlight.get()}", maxInFlight.get() <= 3)

        val prefetchedUrls = prefetcher.records.map { it.first }.toSet()
        // Crossed ChapterDivider seamlessly into next chapter pages 0, 1, 2!
        assertTrue(prefetchedUrls.contains("https://cdn.example/lazy:c1:0.jpg"))
        assertTrue(prefetchedUrls.contains("https://cdn.example/lazy:c1:1.jpg"))
        assertTrue(prefetchedUrls.contains("https://cdn.example/lazy:c1:2.jpg"))
        // Backward -1 and -2 pages also covered!
        assertTrue(prefetchedUrls.contains("https://cdn.example/lazy:c0:8.jpg"))
        assertTrue(prefetchedUrls.contains("https://cdn.example/lazy:c0:7.jpg"))
        // Every webtoon prefetch carried the exact renderer decode width (1440px).
        assertTrue(prefetcher.records.all { it.second == 1440 })
    }
}
