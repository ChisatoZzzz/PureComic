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
import com.purecomic.core.domain.model.TapZoneAction
import com.purecomic.core.domain.model.UserPreferences
import com.purecomic.core.domain.model.Work
import com.purecomic.core.domain.repository.PreferencesRepository
import com.purecomic.core.domain.repository.ReadingProgressRepository
import com.purecomic.core.domain.repository.WorkRepository
import com.purecomic.feature.reader.engine.ReaderCfHandler
import com.purecomic.feature.reader.engine.ReaderEngine
import com.purecomic.feature.reader.engine.ReaderImagePrefetcher
import com.purecomic.feature.reader.engine.ReaderLaunchArgs
import com.purecomic.feature.reader.engine.ReaderSourceProvider
import com.purecomic.feature.reader.engine.ReaderUiIntent
import com.purecomic.feature.reader.input.TapZoneMapper
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WebtoonTapGuardTest {

    private class FakeSource : ComicSource {
        override val id = "fake"
        override val name = "Fake"
        override val engineType = EngineType.ZSCOMIC
        override val capabilities = SourceCapabilities()
        private val chapters = listOf(
            Chapter("c0", "第1话", "/c0", 0),
            Chapter("c1", "第2话", "/c1", 1),
        )
        override suspend fun getCategories() = emptyList<CategoryTab>()
        override suspend fun getCategoryComics(categoryUrl: String, page: Int) = PagedResult<ComicSummary>(emptyList(), page, false)
        override suspend fun search(query: String, page: Int) = PagedResult<ComicSummary>(emptyList(), page, false)
        override suspend fun getDetail(comicId: String) = ComicDetail(comicId, id, "Tap Comic", "", chapters = chapters)
        override suspend fun getChapterImages(comicId: String, chapterPath: String): List<PageImage> =
            (0 until 5).map { PageImage(it, "https://img.example$chapterPath/$it.jpg") }
        override suspend fun getImageHeaders(imageUrl: String) = emptyMap<String, String>()
    }

    private class StrictFkRepos {
        val works = LinkedHashMap<String, Work>()
        val progress = LinkedHashMap<String, ReadingProgress>()

        val workRepo = object : WorkRepository {
            override fun observeFavorites(): Flow<List<Work>> = MutableStateFlow(works.values.toList())
            override fun observeAll(): Flow<List<Work>> = MutableStateFlow(works.values.toList())
            override suspend fun getById(workId: String): Work? = works[workId]
            override suspend fun upsert(work: Work) { works[work.workId] = work }
            override suspend fun setFavorite(workId: String, isFavorite: Boolean) = Unit
            override suspend fun setPinned(workId: String, isPinned: Boolean) = Unit
            override suspend fun updateReaderModeOverride(workId: String, mode: ReaderMode?) = Unit
            override suspend fun addReadSeconds(workId: String, deltaSeconds: Long) = Unit
            override suspend fun delete(workId: String) {
                works.remove(workId)
                progress.remove(workId)
            }
        }

        val progressRepo = object : ReadingProgressRepository {
            override fun observeProgress(workId: String): Flow<ReadingProgress?> = MutableStateFlow(progress[workId])
            override fun observeRecent(limit: Int): Flow<List<ReadingProgress>> = MutableStateFlow(progress.values.toList())
            override suspend fun getProgress(workId: String): ReadingProgress? = progress[workId]
            override suspend fun saveProgress(progress: ReadingProgress) {
                if (progress.workId !in works) {
                    throw IllegalStateException("FOREIGN KEY constraint failed (code 787)")
                }
                this@StrictFkRepos.progress[progress.workId] = progress
            }
            override suspend fun deleteProgress(workId: String) { progress.remove(workId) }
        }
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

    @Test
    fun tapZoneMapperDisablesAllScreenTapPagingInWebtoonModeAndPreservesPagedModes() {
        val aggressiveActions = listOf(
            TapZoneAction.PREV_PAGE, TapZoneAction.PREV_PAGE, TapZoneAction.NEXT_PAGE,
            TapZoneAction.PREV_CHAPTER, TapZoneAction.TOGGLE_MENU, TapZoneAction.NEXT_CHAPTER,
            TapZoneAction.PREV_PAGE, TapZoneAction.NEXT_PAGE, TapZoneAction.NEXT_PAGE,
        )
        val coords = listOf(0.1f, 0.5f, 0.9f)
        for (y in coords) {
            for (x in coords) {
                assertEquals(
                    "WEBTOON must toggle menu for ($x, $y)",
                    TapZoneAction.TOGGLE_MENU,
                    TapZoneMapper.resolveTapActionForMode(ReaderMode.WEBTOON, x, y, aggressiveActions),
                )
            }
        }
        assertEquals(
            TapZoneAction.PREV_PAGE,
            TapZoneMapper.resolveTapActionForMode(ReaderMode.LTR, 0.5f, 0.1f, aggressiveActions),
        )
        assertEquals(
            TapZoneAction.NEXT_PAGE,
            TapZoneMapper.resolveTapActionForMode(ReaderMode.RTL, 0.5f, 0.9f, aggressiveActions),
        )
        assertEquals(
            TapZoneAction.NEXT_CHAPTER,
            TapZoneMapper.resolveTapActionForMode(ReaderMode.LTR, 0.9f, 0.5f, aggressiveActions),
        )
    }

    @Test
    fun engineBlocksTouchPagingInWebtoonModeButAllowsHardwareKeysAndPagedModes() = runTest {
        val source = FakeSource()
        val repos = StrictFkRepos()
        val prefsFlow = MutableStateFlow(UserPreferences(defaultReaderMode = ReaderMode.WEBTOON))
        val prefsRepo = object : PreferencesRepository {
            override val preferences: Flow<UserPreferences> = prefsFlow
            override suspend fun update(transform: (UserPreferences) -> UserPreferences) { prefsFlow.value = transform(prefsFlow.value) }
        }
        val engine = ReaderEngine(
            args = ReaderLaunchArgs("fake:100", "fake", "100", "/c0", "第1话"),
            scope = backgroundScope,
            sourceProvider = object : ReaderSourceProvider { override fun getSource(sourceId: String) = source },
            cfHandler = passThroughCf,
            prefetcher = noOpPrefetcher,
            workRepository = repos.workRepo,
            progressRepository = repos.progressRepo,
            preferencesRepository = prefsRepo,
        )
        runCurrent()
        assertEquals(0, engine.uiState.value.currentPageIndex)
        assertEquals(0, engine.uiState.value.currentChapterIndex)
        assertFalse(engine.uiState.value.isMenuVisible)

        // Screen tap actions must NOT turn page or switch chapter in WEBTOON mode; they only toggle menu.
        engine.onIntent(ReaderUiIntent.ExecuteTapAction(TapZoneAction.NEXT_PAGE, fromHardwareKey = false))
        assertEquals(0, engine.uiState.value.currentPageIndex)
        assertTrue(engine.uiState.value.isMenuVisible)

        engine.onIntent(ReaderUiIntent.ExecuteTapAction(TapZoneAction.PREV_PAGE, fromHardwareKey = false))
        assertEquals(0, engine.uiState.value.currentPageIndex)
        assertFalse(engine.uiState.value.isMenuVisible)

        engine.onIntent(ReaderUiIntent.ExecuteTapAction(TapZoneAction.NEXT_CHAPTER, fromHardwareKey = false))
        runCurrent()
        assertEquals(0, engine.uiState.value.currentChapterIndex)
        assertTrue(engine.uiState.value.isMenuVisible)

        engine.onIntent(ReaderUiIntent.ExecuteTapAction(TapZoneAction.PREV_CHAPTER, fromHardwareKey = false))
        runCurrent()
        assertEquals(0, engine.uiState.value.currentChapterIndex)
        assertFalse(engine.uiState.value.isMenuVisible)

        // Hardware keys STILL work in WEBTOON mode.
        engine.onIntent(ReaderUiIntent.ExecuteTapAction(TapZoneAction.NEXT_PAGE, fromHardwareKey = true))
        assertEquals(1, engine.uiState.value.currentPageIndex)

        // Switching to LTR restores screen-tap paging and chapter switching.
        engine.onIntent(ReaderUiIntent.SetReaderMode(ReaderMode.LTR))
        runCurrent()
        engine.onIntent(ReaderUiIntent.ExecuteTapAction(TapZoneAction.NEXT_PAGE, fromHardwareKey = false))
        assertEquals(2, engine.uiState.value.currentPageIndex)

        engine.onIntent(ReaderUiIntent.ExecuteTapAction(TapZoneAction.NEXT_CHAPTER, fromHardwareKey = false))
        runCurrent()
        assertEquals(1, engine.uiState.value.currentChapterIndex)
    }

    @Test
    fun openingNewWorkAutoCreatesParentBeforeProgressSaveAndRespectsIncognito() = runTest {
        val source = FakeSource()
        val normalRepos = StrictFkRepos()
        val normalPrefs = object : PreferencesRepository {
            private val flow = MutableStateFlow(UserPreferences(defaultReaderMode = ReaderMode.WEBTOON, incognitoMode = false))
            override val preferences: Flow<UserPreferences> = flow
            override suspend fun update(transform: (UserPreferences) -> UserPreferences) { flow.value = transform(flow.value) }
        }
        val normalEngine = ReaderEngine(
            args = ReaderLaunchArgs("fake:new_1", "fake", "new_1", "/c0", "第1话"),
            scope = backgroundScope,
            sourceProvider = object : ReaderSourceProvider { override fun getSource(sourceId: String) = source },
            cfHandler = passThroughCf,
            prefetcher = noOpPrefetcher,
            workRepository = normalRepos.workRepo,
            progressRepository = normalRepos.progressRepo,
            preferencesRepository = normalPrefs,
            debounceMs = 100L,
        )
        runCurrent()
        assertNotNull(normalRepos.works["fake:new_1"])

        normalEngine.onIntent(ReaderUiIntent.OnPageChanged(2))
        advanceTimeBy(200L)
        runCurrent()
        assertEquals(2, normalRepos.progress["fake:new_1"]?.pageIndex)

        // Incognito mode must create NEITHER parent work row NOR progress row.
        val incognitoRepos = StrictFkRepos()
        val incognitoPrefs = object : PreferencesRepository {
            private val flow = MutableStateFlow(UserPreferences(defaultReaderMode = ReaderMode.WEBTOON, incognitoMode = true))
            override val preferences: Flow<UserPreferences> = flow
            override suspend fun update(transform: (UserPreferences) -> UserPreferences) { flow.value = transform(flow.value) }
        }
        val incognitoEngine = ReaderEngine(
            args = ReaderLaunchArgs("fake:secret_1", "fake", "secret_1", "/c0", "第1话"),
            scope = backgroundScope,
            sourceProvider = object : ReaderSourceProvider { override fun getSource(sourceId: String) = source },
            cfHandler = passThroughCf,
            prefetcher = noOpPrefetcher,
            workRepository = incognitoRepos.workRepo,
            progressRepository = incognitoRepos.progressRepo,
            preferencesRepository = incognitoPrefs,
            debounceMs = 100L,
        )
        runCurrent()
        incognitoEngine.onIntent(ReaderUiIntent.OnPageChanged(3))
        advanceTimeBy(200L)
        runCurrent()
        assertNull(incognitoRepos.works["fake:secret_1"])
        assertNull(incognitoRepos.progress["fake:secret_1"])
    }
}
