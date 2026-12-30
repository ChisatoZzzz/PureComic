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
import com.purecomic.feature.reader.engine.ReaderCfHandler
import com.purecomic.feature.reader.engine.ReaderEngine
import com.purecomic.feature.reader.engine.ReaderImagePrefetcher
import com.purecomic.feature.reader.engine.ReaderLaunchArgs
import com.purecomic.feature.reader.engine.ReaderOfflineChapterProvider
import com.purecomic.feature.reader.engine.ReaderSourceProvider
import com.purecomic.feature.reader.engine.ReaderUiEffect
import com.purecomic.feature.reader.engine.ReaderUiIntent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderEngineTest {

    private class FakeSource(
        private val chapters: List<Chapter>,
        private val pagesByPath: Map<String, List<PageImage>>,
    ) : ComicSource {
        val fetchedChapterPaths = mutableListOf<String>()
        override val id = "fake"
        override val name = "Fake"
        override val engineType = EngineType.ZSCOMIC
        override val capabilities = SourceCapabilities()

        override suspend fun getCategories() = emptyList<CategoryTab>()
        override suspend fun getCategoryComics(categoryUrl: String, page: Int) = PagedResult<ComicSummary>(emptyList(), page, false)
        override suspend fun search(query: String, page: Int) = PagedResult<ComicSummary>(emptyList(), page, false)
        override suspend fun getDetail(comicId: String) = ComicDetail(comicId, id, "Test Comic", "", chapters = chapters)
        override suspend fun getChapterImages(comicId: String, chapterPath: String): List<PageImage> {
            fetchedChapterPaths.add(chapterPath)
            return pagesByPath[chapterPath].orEmpty()
        }
        override suspend fun getImageHeaders(imageUrl: String) = mapOf("Referer" to "https://fake.example")
    }

    private class FakePrefetcher : ReaderImagePrefetcher {
        val prefetched = mutableListOf<String>()
        val cancelled = mutableListOf<String>()
        override fun prefetch(url: String, headers: Map<String, String>) { prefetched.add(url) }
        override fun cancel(url: String) { cancelled.add(url) }
        override fun cancelAll() { cancelled.add("<ALL>") }
    }

    private class FakeWorkRepo : WorkRepository {
        val addedSeconds = mutableListOf<Long>()
        var modeOverride: ReaderMode? = null
        override fun observeFavorites(): Flow<List<Work>> = MutableStateFlow(emptyList())
        override fun observeAll(): Flow<List<Work>> = MutableStateFlow(emptyList())
        override suspend fun getById(workId: String) = Work(workId, "Test Comic", readerModeOverride = modeOverride)
        override suspend fun upsert(work: Work) = Unit
        override suspend fun setFavorite(workId: String, isFavorite: Boolean) = Unit
        override suspend fun setPinned(workId: String, isPinned: Boolean) = Unit
        override suspend fun updateReaderModeOverride(workId: String, mode: ReaderMode?) { modeOverride = mode }
        override suspend fun addReadSeconds(workId: String, deltaSeconds: Long) { addedSeconds.add(deltaSeconds) }
        override suspend fun delete(workId: String) = Unit
    }

    private class FakeProgressRepo : ReadingProgressRepository {
        val saved = mutableListOf<ReadingProgress>()
        override fun observeProgress(workId: String): Flow<ReadingProgress?> = MutableStateFlow(null)
        override fun observeRecent(limit: Int): Flow<List<ReadingProgress>> = MutableStateFlow(emptyList())
        override suspend fun getProgress(workId: String): ReadingProgress? = saved.lastOrNull()
        override suspend fun saveProgress(progress: ReadingProgress) { saved.add(progress) }
        override suspend fun deleteProgress(workId: String) { saved.clear() }
    }

    private class FakePrefsRepo(initial: UserPreferences = UserPreferences()) : PreferencesRepository {
        private val flow = MutableStateFlow(initial)
        override val preferences: Flow<UserPreferences> = flow
        override suspend fun update(transform: (UserPreferences) -> UserPreferences) { flow.value = transform(flow.value) }
    }

    private val passThroughCf = object : ReaderCfHandler {
        override suspend fun <T> runWithCfRetry(block: suspend () -> T): T = block()
        override suspend fun requestVerification(challenge: CloudflareChallengeException) = false
    }

    private fun pages(prefix: String, count: Int): List<PageImage> =
        (0 until count).map { PageImage(it, "https://img.example/$prefix/$it.jpg") }

    @Test
    fun slidingWindowPrefetchesNextThreeAndCancelsOutOfWindowUrlsOnFastJump() = runTest {
        val ch1 = Chapter("c1", "第1话", "/c1", 0)
        val source = FakeSource(listOf(ch1), mapOf("/c1" to pages("c1", 10)))
        val prefetcher = FakePrefetcher()
        val engine = ReaderEngine(
            args = ReaderLaunchArgs("w1", "fake", "100", "/c1", "第1话"),
            scope = backgroundScope,
            sourceProvider = object : ReaderSourceProvider { override fun getSource(sourceId: String) = source },
            cfHandler = passThroughCf,
            prefetcher = prefetcher,
            workRepository = FakeWorkRepo(),
            progressRepository = FakeProgressRepo(),
            preferencesRepository = FakePrefsRepo(UserPreferences(defaultReaderMode = ReaderMode.LTR)),
            prefetchDebounceMs = 0L,
        )
        runCurrent()

        // Page 0 prefetches 0, 1, 2, 3.
        assertEquals(
            listOf(
                "https://img.example/c1/0.jpg",
                "https://img.example/c1/1.jpg",
                "https://img.example/c1/2.jpg",
                "https://img.example/c1/3.jpg",
            ),
            prefetcher.prefetched,
        )

        // Jumping far to page 7 cancels out-of-window pages (0..3) and prefetches 7, 8, 9.
        engine.onIntent(ReaderUiIntent.JumpToPage(7))
        runCurrent()
        assertTrue(prefetcher.cancelled.contains("https://img.example/c1/0.jpg"))
        assertTrue(prefetcher.cancelled.contains("https://img.example/c1/3.jpg"))
        assertTrue(prefetcher.prefetched.contains("https://img.example/c1/7.jpg"))
        assertTrue(prefetcher.prefetched.contains("https://img.example/c1/9.jpg"))
    }

    @Test
    fun debouncesProgressSavesAndFlushesImmediatelyOnExit() = runTest {
        var nowMs = 10_000L
        val progressRepo = FakeProgressRepo()
        val workRepo = FakeWorkRepo()
        val ch1 = Chapter("c1", "第1话", "/c1", 0)
        val source = FakeSource(listOf(ch1), mapOf("/c1" to pages("c1", 6)))

        val engine = ReaderEngine(
            args = ReaderLaunchArgs("w1", "fake", "100", "/c1", "第1话"),
            scope = backgroundScope,
            sourceProvider = object : ReaderSourceProvider { override fun getSource(sourceId: String) = source },
            cfHandler = passThroughCf,
            prefetcher = FakePrefetcher(),
            workRepository = workRepo,
            progressRepository = progressRepo,
            preferencesRepository = FakePrefsRepo(),
            debounceMs = 1_500L,
            clockMillis = { nowMs },
        )
        runCurrent()
        assertEquals(0, progressRepo.saved.size)

        // Rapid page turns coalesce into a single debounced write.
        engine.onIntent(ReaderUiIntent.OnPageChanged(1))
        advanceTimeBy(500L)
        engine.onIntent(ReaderUiIntent.OnPageChanged(2))
        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(0, progressRepo.saved.size)

        nowMs += 5_000L
        advanceTimeBy(600L)
        runCurrent()
        assertEquals(1, progressRepo.saved.size)
        assertEquals(2, progressRepo.saved.last().pageIndex)
        assertEquals(5L, workRepo.addedSeconds.sum())

        // Flush on exit saves immediately without waiting for debounce timer.
        engine.onIntent(ReaderUiIntent.OnPageChanged(4))
        nowMs += 3_000L
        engine.onIntent(ReaderUiIntent.FlushAndExit)
        runCurrent()
        assertEquals(2, progressRepo.saved.size)
        assertEquals(4, progressRepo.saved.last().pageIndex)
        assertEquals(8L, workRepo.addedSeconds.sum())
    }

    @Test
    fun incognitoModeStrictlyBlocksProgressAndDurationWrites() = runTest {
        var nowMs = 1_000L
        val progressRepo = FakeProgressRepo()
        val workRepo = FakeWorkRepo()
        val ch1 = Chapter("c1", "第1话", "/c1", 0)
        val source = FakeSource(listOf(ch1), mapOf("/c1" to pages("c1", 4)))

        val engine = ReaderEngine(
            args = ReaderLaunchArgs("w1", "fake", "100", "/c1", "第1话"),
            scope = backgroundScope,
            sourceProvider = object : ReaderSourceProvider { override fun getSource(sourceId: String) = source },
            cfHandler = passThroughCf,
            prefetcher = FakePrefetcher(),
            workRepository = workRepo,
            progressRepository = progressRepo,
            preferencesRepository = FakePrefsRepo(UserPreferences(incognitoMode = true)),
            debounceMs = 500L,
            clockMillis = { nowMs },
        )
        runCurrent()
        engine.onIntent(ReaderUiIntent.OnPageChanged(2))
        nowMs += 10_000L
        advanceTimeBy(1_000L)
        engine.onIntent(ReaderUiIntent.FlushAndExit)
        runCurrent()

        assertTrue(progressRepo.saved.isEmpty())
        assertTrue(workRepo.addedSeconds.isEmpty())
    }

    @Test
    fun prefetchesNextChapterInLastThreePagesAndSwitchesSeamlessly() = runTest {
        val ch1 = Chapter("c1", "第1话", "/c1", 0)
        val ch2 = Chapter("c2", "第2话", "/c2", 1)
        val source = FakeSource(
            listOf(ch1, ch2),
            mapOf("/c1" to pages("c1", 5), "/c2" to pages("c2", 4)),
        )
        val engine = ReaderEngine(
            args = ReaderLaunchArgs("w1", "fake", "100", "/c1", "第1话"),
            scope = backgroundScope,
            sourceProvider = object : ReaderSourceProvider { override fun getSource(sourceId: String) = source },
            cfHandler = passThroughCf,
            prefetcher = FakePrefetcher(),
            workRepository = FakeWorkRepo(),
            progressRepository = FakeProgressRepo(),
            preferencesRepository = FakePrefsRepo(UserPreferences(defaultReaderMode = ReaderMode.LTR)),
        )
        runCurrent()
        assertEquals(listOf("/c1"), source.fetchedChapterPaths)

        // Reaching page 2 (5 - 3 = 2) silently prefetches /c2.
        engine.onIntent(ReaderUiIntent.JumpToPage(2))
        runCurrent()
        val midState = engine.uiState.value
        assertEquals(
            "idx=${midState.currentChapterIndex} ch=${midState.chapters.size} pages=${midState.pages.size} curPage=${midState.currentPageIndex} hasNext=${midState.hasNextChapter}",
            listOf("/c1", "/c2"),
            source.fetchedChapterPaths,
        )

        // Jump to last page and step forward -> seamlessly enters ch2 page 0 (served from cache).
        engine.onIntent(ReaderUiIntent.JumpToPage(4))
        engine.onIntent(ReaderUiIntent.StepPage(1))
        runCurrent()

        val state = engine.uiState.value
        assertEquals(1, state.currentChapterIndex)
        assertEquals("/c2", state.currentChapterPath)
        assertEquals(0, state.currentPageIndex)
        assertEquals(2, source.fetchedChapterPaths.size) // Cache hit, no duplicate fetch!
        val effect = engine.effects.first()
        assertEquals(ReaderUiEffect.ShowToast("已切换至：第2话"), effect)

        // Stepping backward from ch2 page 0 enters ch1 last page.
        engine.onIntent(ReaderUiIntent.StepPage(-1))
        runCurrent()
        assertEquals(0, engine.uiState.value.currentChapterIndex)
        assertEquals(4, engine.uiState.value.currentPageIndex)
    }

    @Test
    fun stressTest100RapidPageFlipsAnd10RapidBoundaryChapterSwitchesZeroCrash() = runTest {
        val chapters = (0 until 5).map { Chapter("c$it", "第${it + 1}话", "/c$it", it) }
        val pagesMap = chapters.associate { ch -> ch.path to pages(ch.id, 20) }
        val source = object : ComicSource {
            override val id = "stress"
            override val name = "Stress"
            override val engineType = EngineType.ZSCOMIC
            override val capabilities = SourceCapabilities()
            override suspend fun getCategories() = emptyList<CategoryTab>()
            override suspend fun getCategoryComics(categoryUrl: String, page: Int) = PagedResult<ComicSummary>(emptyList(), page, false)
            override suspend fun search(query: String, page: Int) = PagedResult<ComicSummary>(emptyList(), page, false)
            override suspend fun getDetail(comicId: String) = ComicDetail(comicId, id, "Stress Comic", "", chapters = chapters)
            override suspend fun getChapterImages(comicId: String, chapterPath: String): List<PageImage> {
                delay(30L)
                return pagesMap[chapterPath].orEmpty()
            }
            override suspend fun getImageHeaders(imageUrl: String) = emptyMap<String, String>()
        }

        val engine = ReaderEngine(
            args = ReaderLaunchArgs("w1", "stress", "1", "/c0", "第1话"),
            scope = backgroundScope,
            sourceProvider = object : ReaderSourceProvider { override fun getSource(sourceId: String) = source },
            cfHandler = passThroughCf,
            prefetcher = FakePrefetcher(),
            workRepository = FakeWorkRepo(),
            progressRepository = FakeProgressRepo(),
            preferencesRepository = FakePrefsRepo(),
            prefetchDebounceMs = 140L,
        )
        advanceTimeBy(50L)
        runCurrent()
        assertEquals(0, engine.uiState.value.currentChapterIndex)
        assertEquals(20, engine.uiState.value.pages.size)

        // 100 rapid page flips including out-of-range targets (-5, 999).
        val targets = listOf(-5, 0, 19, 10, 999, 3, 18, 2, 17, 1)
        repeat(100) { i ->
            when (i % 4) {
                0 -> engine.onIntent(ReaderUiIntent.JumpToPage(targets[i % targets.size]))
                1 -> engine.onIntent(ReaderUiIntent.OnPageChanged(targets[(i + 3) % targets.size]))
                2 -> engine.onIntent(ReaderUiIntent.StepPage(1))
                else -> engine.onIntent(ReaderUiIntent.StepPage(-1))
            }
            val s = engine.uiState.value
            if (s.pages.isNotEmpty()) {
                assertTrue("Page index out of bounds: ${s.currentPageIndex}", s.currentPageIndex in s.pages.indices)
            }
        }
        advanceTimeBy(300L)
        runCurrent()

        // Jump to chapter end and hammer NextChapter / StepPage(+1) 10 times before load settles.
        val startCh = engine.uiState.value.currentChapterIndex.coerceAtMost(3)
        engine.onIntent(ReaderUiIntent.SwitchChapter(startCh, startAtEnd = true, notifyUser = false))
        advanceTimeBy(50L)
        runCurrent()
        repeat(10) {
            engine.onIntent(ReaderUiIntent.StepPage(1))
            engine.onIntent(ReaderUiIntent.NextChapter)
        }
        advanceTimeBy(100L)
        runCurrent()
        // Re-entrancy guard ensures exactly +1 chapter switch, never skipping multiple chapters.
        assertEquals(startCh + 1, engine.uiState.value.currentChapterIndex)
        assertEquals(0, engine.uiState.value.currentPageIndex)
        assertEquals(20, engine.uiState.value.pages.size)

        // Hammer PrevChapter at page 0 -> exactly -1 chapter, lands on last page.
        repeat(10) {
            engine.onIntent(ReaderUiIntent.StepPage(-1))
            engine.onIntent(ReaderUiIntent.PrevChapter)
        }
        advanceTimeBy(100L)
        runCurrent()
        assertEquals(startCh, engine.uiState.value.currentChapterIndex)
        assertEquals(19, engine.uiState.value.currentPageIndex)
    }

    @Test
    fun rapidPageFlipDebouncesPrefetchCancelsStaleAndCapsConcurrencyAtTwo() = runTest {
        val inFlight = AtomicInteger(0)
        val maxInFlight = AtomicInteger(0)
        val resolvedUrls = mutableListOf<String>()

        val ch1 = Chapter("c1", "第1话", "/c1", 0)
        val lazyPages = (0 until 20).map { PageImage(it, "lazy:$it", isLazy = true) }
        val source = object : ComicSource {
            override val id = "lazy"
            override val name = "Lazy"
            override val engineType = EngineType.ZSCOMIC
            override val capabilities = SourceCapabilities(supportsLazyImage = true)
            override suspend fun getCategories() = emptyList<CategoryTab>()
            override suspend fun getCategoryComics(categoryUrl: String, page: Int) = PagedResult<ComicSummary>(emptyList(), page, false)
            override suspend fun search(query: String, page: Int) = PagedResult<ComicSummary>(emptyList(), page, false)
            override suspend fun getDetail(comicId: String) = ComicDetail(comicId, id, "Lazy Comic", "", chapters = listOf(ch1))
            override suspend fun getChapterImages(comicId: String, chapterPath: String) = lazyPages
            override suspend fun resolveLazyImage(lazyUrl: String): String {
                val cur = inFlight.incrementAndGet()
                maxInFlight.updateAndGet { prev -> maxOf(prev, cur) }
                try {
                    delay(100L)
                    val out = "https://cdn.example/$lazyUrl.jpg"
                    synchronized(resolvedUrls) { resolvedUrls.add(lazyUrl) }
                    return out
                } finally {
                    inFlight.decrementAndGet()
                }
            }
            override suspend fun getImageHeaders(imageUrl: String) = emptyMap<String, String>()
        }

        val engine = ReaderEngine(
            args = ReaderLaunchArgs("w1", "lazy", "1", "/c1", "第1话"),
            scope = backgroundScope,
            sourceProvider = object : ReaderSourceProvider { override fun getSource(sourceId: String) = source },
            cfHandler = passThroughCf,
            prefetcher = FakePrefetcher(),
            workRepository = FakeWorkRepo(),
            progressRepository = FakeProgressRepo(),
            preferencesRepository = FakePrefsRepo(UserPreferences(defaultReaderMode = ReaderMode.LTR)),
            prefetchDebounceMs = 140L,
            maxConcurrentPrefetches = 2,
        )
        runCurrent()

        // Fling rapidly across pages 1..15 (20ms apart < 140ms debounce).
        for (p in 1..15) {
            engine.onIntent(ReaderUiIntent.OnPageChanged(p))
            advanceTimeBy(20L)
            runCurrent()
        }
        // Let debounce timer + capped lazy resolutions finish at final page 15.
        advanceTimeBy(800L)
        runCurrent()

        assertTrue("Max concurrent prefetches exceeded cap of 2: ${maxInFlight.get()}", maxInFlight.get() <= 2)
        // Only final window around page 15 (15, 16, 17, 18) should finish resolving; intermediate stale pages were cancelled.
        assertTrue(resolvedUrls.contains("lazy:15"))
        assertTrue(resolvedUrls.contains("lazy:16"))
        assertTrue(resolvedUrls.contains("lazy:17"))
        assertTrue(resolvedUrls.contains("lazy:18"))
        assertFalse("Stale page lazy:2 should have been cancelled before completion", resolvedUrls.contains("lazy:2"))
        assertFalse("Out-of-window page lazy:19 should not be resolved", resolvedUrls.contains("lazy:19"))
    }

    @Test
    fun offlineChapterProviderLoadsLocalPagesWithoutNetworkCall() = runTest {
        val ch1 = Chapter("c1", "第1话", "/c1", 0)
        val networkCalls = AtomicInteger(0)
        val source = object : ComicSource {
            override val id = "s1"
            override val name = "Mock"
            override val engineType = EngineType.ZSCOMIC
            override val capabilities = SourceCapabilities()
            override suspend fun getCategories() = emptyList<CategoryTab>()
            override suspend fun getCategoryComics(categoryUrl: String, page: Int) = PagedResult<ComicSummary>(emptyList(), page, false)
            override suspend fun search(query: String, page: Int) = PagedResult<ComicSummary>(emptyList(), page, false)
            override suspend fun getDetail(comicId: String) = ComicDetail(comicId, id, "Offline Comic", "", chapters = listOf(ch1))
            override suspend fun getChapterImages(comicId: String, chapterPath: String): List<PageImage> {
                networkCalls.incrementAndGet()
                return emptyList()
            }
            override suspend fun getImageHeaders(imageUrl: String) = emptyMap<String, String>()
        }
        val offlineProvider = object : ReaderOfflineChapterProvider {
            override suspend fun getOfflineChapterImages(workId: String, chapterPath: String): List<PageImage>? =
                if (workId == "w1" && chapterPath == "/c1") {
                    listOf(PageImage(0, "file:///tmp/0000.img"), PageImage(1, "file:///tmp/0001.img"))
                } else null
        }
        val engine = ReaderEngine(
            args = ReaderLaunchArgs("w1", "s1", "1", "/c1", "第1话"),
            scope = backgroundScope,
            sourceProvider = object : ReaderSourceProvider { override fun getSource(sourceId: String) = source },
            cfHandler = passThroughCf,
            prefetcher = FakePrefetcher(),
            workRepository = FakeWorkRepo(),
            progressRepository = FakeProgressRepo(),
            preferencesRepository = FakePrefsRepo(),
            offlineChapterProvider = offlineProvider,
        )
        runCurrent()

        assertEquals(0, networkCalls.get())
        assertEquals(listOf("file:///tmp/0000.img", "file:///tmp/0001.img"), engine.uiState.value.pages.map { it.rawUrl })
    }
}
