package com.purecomic.reader

import com.purecomic.core.domain.error.CloudflareChallengeException
import com.purecomic.core.domain.model.CategoryTab
import com.purecomic.core.domain.model.ComicDetail
import com.purecomic.core.domain.model.ComicSource
import com.purecomic.core.domain.model.ComicSummary
import com.purecomic.core.domain.model.EngineType
import com.purecomic.core.domain.model.PageImage
import com.purecomic.core.domain.model.PagedResult
import com.purecomic.core.domain.model.SourceCapabilities
import com.purecomic.reader.domain.AggregateSearchUseCase
import com.purecomic.reader.domain.SearchFilterOptions
import com.purecomic.reader.domain.SourceSearchProgress
import com.purecomic.reader.domain.SourceSearchStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AggregateSearchUseCaseTest {

    private fun fakeSource(
        id: String,
        name: String,
        searchBlock: suspend (String) -> List<ComicSummary>,
    ): ComicSource = object : ComicSource {
        override val id: String = id
        override val name: String = name
        override val engineType: EngineType = EngineType.ZSCOMIC
        override val capabilities: SourceCapabilities = SourceCapabilities()

        override suspend fun getCategories(): List<CategoryTab> = emptyList()
        override suspend fun getCategoryComics(categoryUrl: String, page: Int): PagedResult<ComicSummary> =
            PagedResult(emptyList(), page, false)
        override suspend fun search(query: String, page: Int): PagedResult<ComicSummary> =
            PagedResult(searchBlock(query), page, false)
        override suspend fun getDetail(comicId: String): ComicDetail = ComicDetail(comicId, id, "Detail", "")
        override suspend fun getChapterImages(comicId: String, chapterPath: String): List<PageImage> = emptyList()
        override suspend fun getImageHeaders(imageUrl: String): Map<String, String> = emptyMap()
    }

    @Test
    fun aggregatesByNormalizedTitleAndIsolatesErrorsAndCfChallenges() = runTest {
        val progress = mutableListOf<SourceSearchProgress>()
        val s1 = fakeSource("s1", "源A") {
            listOf(ComicSummary("1", "s1", "海贼王！", "https://img/a.jpg", "尾田"))
        }
        val s2 = fakeSource("s2", "源B") {
            listOf(
                ComicSummary("2", "s2", "海贼王", "", "尾田荣一郎"),
                ComicSummary("3", "s2", "火影忍者", "https://img/b.jpg", "岸本"),
            )
        }
        val s3 = fakeSource("s3", "源C") {
            throw RuntimeException("502 Bad Gateway")
        }
        val s4 = fakeSource("s4", "源D") {
            throw CloudflareChallengeException("https://cf.example/search", 403, host = "cf.example", sourceId = "s4")
        }

        val useCase = AggregateSearchUseCase()
        val results = useCase.searchAll(
            query = "海贼王",
            sources = listOf(s1, s2, s3, s4),
            concurrency = 2,
            onProgress = { progress.add(it) },
        )

        assertEquals(2, results.size)
        val merged = results.first()
        assertEquals(2, merged.entries.size)
        assertEquals("https://img/a.jpg", merged.coverUrl)

        assertTrue(progress.any { it.sourceId == "s3" && it.status == SourceSearchStatus.FAILED })
        assertTrue(progress.any { it.sourceId == "s4" && it.status == SourceSearchStatus.CF_REQUIRED })
        assertTrue(progress.any { it.sourceId == "s1" && it.status == SourceSearchStatus.SUCCESS })
    }

    @Test
    fun filtersExactMatchAndAuthorOnlyAndSupportsCancellation() = runTest {
        val s1 = fakeSource("s1", "源A") {
            listOf(
                ComicSummary("1", "s1", "One Piece", "", "Oda"),
                ComicSummary("2", "s1", "One Piece Red", "", "Tanaka"),
            )
        }
        val useCase = AggregateSearchUseCase()
        val exact = useCase.searchAll("one piece", listOf(s1), filters = SearchFilterOptions(exactTitleMatch = true))
        assertEquals(1, exact.size)
        assertEquals("One Piece", exact.first().displayTitle)

        val author = useCase.searchAll("Oda", listOf(s1), filters = SearchFilterOptions(authorOnly = true))
        assertEquals(1, author.size)
        assertEquals("One Piece", author.first().displayTitle)

        var cancelled = false
        val slow = fakeSource("slow", "慢源") {
            try {
                delay(10_000)
                emptyList()
            } catch (e: CancellationException) {
                cancelled = true
                throw e
            }
        }
        val job = launch { useCase.searchAll("test", listOf(slow)) }
        delay(50)
        job.cancel()
        job.join()
        assertTrue(cancelled)
    }
}
