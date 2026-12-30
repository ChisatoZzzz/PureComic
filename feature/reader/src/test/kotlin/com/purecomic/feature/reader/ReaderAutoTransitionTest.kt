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
import com.purecomic.feature.reader.engine.ReaderCfHandler
import com.purecomic.feature.reader.engine.ReaderEngine
import com.purecomic.feature.reader.engine.ReaderImagePrefetcher
import com.purecomic.feature.reader.engine.ReaderLaunchArgs
import com.purecomic.feature.reader.engine.ReaderSourceProvider
import com.purecomic.feature.reader.engine.ReaderUiEffect
import com.purecomic.feature.reader.engine.ReaderUiIntent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderAutoTransitionTest {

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
        override suspend fun getDetail(comicId: String) = ComicDetail(comicId, id, "Auto Comic", "", chapters = chapters)
        override suspend fun getChapterImages(comicId: String, chapterPath: String): List<PageImage> {
            fetchedChapterPaths.add(chapterPath)
            return pagesByPath[chapterPath].orEmpty()
        }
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
        override suspend fun getById(workId: String) = Work(workId, "Auto Comic")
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

    private val fakePrefsRepo = object : PreferencesRepository {
        private val flow = MutableStateFlow(UserPreferences(defaultReaderMode = ReaderMode.WEBTOON))
        override val preferences: Flow<UserPreferences> = flow
        override suspend fun update(transform: (UserPreferences) -> UserPreferences) { flow.value = transform(flow.value) }
    }

    private fun pages(prefix: String, count: Int) =
        (0 until count).map { PageImage(it, "https://img.example/$prefix/$it.jpg") }

    private fun buildThreeChapterSource() = FakeSource(
        chapters = listOf(
            Chapter("c0", "第1话", "/c0", 0),
            Chapter("c1", "第2话", "/c1", 1),
            Chapter("c2", "第3话", "/c2", 2),
        ),
        pagesByPath = mapOf(
            "/c0" to pages("c0", 4),
            "/c1" to pages("c1", 4),
            "/c2" to pages("c2", 4),
        ),
    )

    @Test
    fun openingChapterAtStartDoesNotAutoSwitchToPrevious() = runTest {
        val source = buildThreeChapterSource()
        var now = 1_000L
        val engine = ReaderEngine(
            args = ReaderLaunchArgs("w1", "fake", "100", "/c1", "第2话"),
            scope = backgroundScope,
            sourceProvider = object : ReaderSourceProvider { override fun getSource(sourceId: String) = source },
            cfHandler = passThroughCf,
            prefetcher = noOpPrefetcher,
            workRepository = fakeWorkRepo,
            progressRepository = fakeProgressRepo,
            preferencesRepository = fakePrefsRepo,
            clockMillis = { now },
        )
        runCurrent()
        assertEquals(1, engine.uiState.value.currentChapterIndex)
        assertEquals(0, engine.uiState.value.currentPageIndex)

        engine.onIntent(ReaderUiIntent.AutoBoundaryTransition(BoundaryDirection.PREVIOUS, userInitiated = false))
        runCurrent()

        assertEquals(1, engine.uiState.value.currentChapterIndex)
        assertEquals(0, engine.uiState.value.currentPageIndex)
    }

    @Test
    fun userUpwardPullAtChapterStartSwitchesToPreviousChapterLastPage() = runTest {
        val source = buildThreeChapterSource()
        var now = 1_000L
        val engine = ReaderEngine(
            args = ReaderLaunchArgs("w1", "fake", "100", "/c1", "第2话"),
            scope = backgroundScope,
            sourceProvider = object : ReaderSourceProvider { override fun getSource(sourceId: String) = source },
            cfHandler = passThroughCf,
            prefetcher = noOpPrefetcher,
            workRepository = fakeWorkRepo,
            progressRepository = fakeProgressRepo,
            preferencesRepository = fakePrefsRepo,
            clockMillis = { now },
        )
        runCurrent()
        assertEquals(1, engine.uiState.value.currentChapterIndex)

        now += 1_000L
        engine.onIntent(ReaderUiIntent.AutoBoundaryTransition(BoundaryDirection.PREVIOUS, userInitiated = true))
        runCurrent()

        assertEquals(0, engine.uiState.value.currentChapterIndex)
        assertEquals(3, engine.uiState.value.currentPageIndex)
    }

    @Test
    fun downwardScrollAtChapterEndSwitchesToNextAndRespectsCooldown() = runTest {
        val source = buildThreeChapterSource()
        var now = 1_000L
        val engine = ReaderEngine(
            args = ReaderLaunchArgs("w1", "fake", "100", "/c0", "第1话"),
            scope = backgroundScope,
            sourceProvider = object : ReaderSourceProvider { override fun getSource(sourceId: String) = source },
            cfHandler = passThroughCf,
            prefetcher = noOpPrefetcher,
            workRepository = fakeWorkRepo,
            progressRepository = fakeProgressRepo,
            preferencesRepository = fakePrefsRepo,
            clockMillis = { now },
            autoSwitchCooldownMs = 700L,
        )
        runCurrent()
        assertEquals(0, engine.uiState.value.currentChapterIndex)

        engine.onIntent(ReaderUiIntent.AutoBoundaryTransition(BoundaryDirection.NEXT, userInitiated = true))
        runCurrent()
        assertEquals(1, engine.uiState.value.currentChapterIndex)

        // Within cooldown window (< 700ms): must be ignored without skipping to chapter 2.
        now += 300L
        engine.onIntent(ReaderUiIntent.AutoBoundaryTransition(BoundaryDirection.NEXT, userInitiated = true))
        runCurrent()
        assertEquals(1, engine.uiState.value.currentChapterIndex)

        // After cooldown elapses (>= 700ms): transitions cleanly to chapter 2.
        now += 500L
        engine.onIntent(ReaderUiIntent.AutoBoundaryTransition(BoundaryDirection.NEXT, userInitiated = true))
        runCurrent()
        assertEquals(2, engine.uiState.value.currentChapterIndex)
    }

    @Test
    fun boundaryGuardPreventsOutOfBoundsAndEmitsEdgeToasts() = runTest {
        val source = buildThreeChapterSource()
        var now = 1_000L
        val engine = ReaderEngine(
            args = ReaderLaunchArgs("w1", "fake", "100", "/c0", "第1话"),
            scope = backgroundScope,
            sourceProvider = object : ReaderSourceProvider { override fun getSource(sourceId: String) = source },
            cfHandler = passThroughCf,
            prefetcher = noOpPrefetcher,
            workRepository = fakeWorkRepo,
            progressRepository = fakeProgressRepo,
            preferencesRepository = fakePrefsRepo,
            clockMillis = { now },
        )
        runCurrent()
        engine.onIntent(ReaderUiIntent.AutoBoundaryTransition(BoundaryDirection.PREVIOUS, userInitiated = true))
        runCurrent()
        assertEquals(0, engine.uiState.value.currentChapterIndex)
        assertEquals(ReaderUiEffect.ShowToast("已是第一话"), engine.effects.first())

        now += 1_000L
        engine.onIntent(ReaderUiIntent.SwitchChapter(2, startAtEnd = false, notifyUser = false))
        runCurrent()
        assertEquals(2, engine.uiState.value.currentChapterIndex)

        now += 1_000L
        engine.onIntent(ReaderUiIntent.AutoBoundaryTransition(BoundaryDirection.NEXT, userInitiated = true))
        runCurrent()
        assertEquals(2, engine.uiState.value.currentChapterIndex)
        assertEquals(ReaderUiEffect.ShowToast("已是最后一话"), engine.effects.first())
    }

    @Test
    fun openingSecondChapterSilentlyPrefetchesPreviousChapter() = runTest {
        val source = buildThreeChapterSource()
        val engine = ReaderEngine(
            args = ReaderLaunchArgs("w1", "fake", "100", "/c1", "第2话"),
            scope = backgroundScope,
            sourceProvider = object : ReaderSourceProvider { override fun getSource(sourceId: String) = source },
            cfHandler = passThroughCf,
            prefetcher = noOpPrefetcher,
            workRepository = fakeWorkRepo,
            progressRepository = fakeProgressRepo,
            preferencesRepository = fakePrefsRepo,
        )
        runCurrent()
        assertEquals(1, engine.uiState.value.currentChapterIndex)
        assertTrue(source.fetchedChapterPaths.contains("/c0"))
    }

    @Test
    fun cachedChapterAutoSwitchOnImmediateDispatcherDoesNotCrashAndHandlesPageCountMutations() = runTest {
        val source = FakeSource(
            chapters = listOf(
                Chapter("c0", "第1话", "/c0", 0),
                Chapter("c1", "第2话", "/c1", 1),
                Chapter("c2", "第3话", "/c2", 2),
                Chapter("c3", "第4话(空)", "/c3", 3),
            ),
            pagesByPath = mapOf(
                "/c0" to pages("c0", 25),
                "/c1" to pages("c1", 5),
                "/c2" to pages("c2", 40),
                "/c3" to emptyList(),
            ),
        )
        var now = 10_000L
        val immediateDispatcher = UnconfinedTestDispatcher(testScheduler)
        val immediateScope = CoroutineScope(SupervisorJob() + immediateDispatcher)
        try {
            val engine = ReaderEngine(
                args = ReaderLaunchArgs("w1", "fake", "100", "/c0", "第1话"),
                scope = immediateScope,
                sourceProvider = object : ReaderSourceProvider { override fun getSource(sourceId: String) = source },
                cfHandler = passThroughCf,
                prefetcher = noOpPrefetcher,
                workRepository = fakeWorkRepo,
                progressRepository = fakeProgressRepo,
                preferencesRepository = fakePrefsRepo,
                clockMillis = { now },
                autoSwitchCooldownMs = 700L,
            )
            // Jump to end of c0 (25 pages) to warm c1 (5 pages) into cache.
            engine.onIntent(ReaderUiIntent.JumpToPage(24))
            assertEquals(0, engine.uiState.value.currentChapterIndex)
            assertEquals(24, engine.uiState.value.currentPageIndex)

            // 25 -> 5 (cached hit executes synchronously on UnconfinedTestDispatcher, reproducing Main.immediate).
            now += 1_000L
            engine.onIntent(ReaderUiIntent.AutoBoundaryTransition(BoundaryDirection.NEXT, userInitiated = true))
            assertEquals(1, engine.uiState.value.currentChapterIndex)
            assertEquals(0, engine.uiState.value.currentPageIndex)
            assertFalse(engine.uiState.value.isAutoTransitioning)

            // Rapid burst inside cooldown must stay on c1.
            now += 100L
            engine.onIntent(ReaderUiIntent.AutoBoundaryTransition(BoundaryDirection.NEXT, userInitiated = true))
            assertEquals(1, engine.uiState.value.currentChapterIndex)

            // 5 -> 40 (cached).
            engine.onIntent(ReaderUiIntent.JumpToPage(4))
            now += 1_000L
            engine.onIntent(ReaderUiIntent.AutoBoundaryTransition(BoundaryDirection.NEXT, userInitiated = true))
            assertEquals(2, engine.uiState.value.currentChapterIndex)
            assertEquals(0, engine.uiState.value.currentPageIndex)
            assertEquals(40, engine.uiState.value.pages.size)

            // 40 -> 0 (empty chapter).
            engine.onIntent(ReaderUiIntent.JumpToPage(39))
            now += 1_000L
            engine.onIntent(ReaderUiIntent.AutoBoundaryTransition(BoundaryDirection.NEXT, userInitiated = true))
            assertEquals(3, engine.uiState.value.currentChapterIndex)
            assertEquals(0, engine.uiState.value.currentPageIndex)
            assertTrue(engine.uiState.value.pages.isEmpty())
            assertFalse(engine.uiState.value.isAutoTransitioning)

            // 0 -> 40 (lands safely at lastIndex = 39).
            now += 1_000L
            engine.onIntent(ReaderUiIntent.AutoBoundaryTransition(BoundaryDirection.PREVIOUS, userInitiated = true))
            assertEquals(2, engine.uiState.value.currentChapterIndex)
            assertEquals(39, engine.uiState.value.currentPageIndex)

            // 40 -> 5 (lands safely at lastIndex = 4).
            now += 1_000L
            engine.onIntent(ReaderUiIntent.AutoBoundaryTransition(BoundaryDirection.PREVIOUS, userInitiated = true))
            assertEquals(1, engine.uiState.value.currentChapterIndex)
            assertEquals(4, engine.uiState.value.currentPageIndex)

            // 5 -> 25 (lands safely at lastIndex = 24).
            now += 1_000L
            engine.onIntent(ReaderUiIntent.AutoBoundaryTransition(BoundaryDirection.PREVIOUS, userInitiated = true))
            assertEquals(0, engine.uiState.value.currentChapterIndex)
            assertEquals(24, engine.uiState.value.currentPageIndex)
            assertFalse(engine.uiState.value.isAutoTransitioning)
        } finally {
            immediateScope.cancel()
        }
    }
}
