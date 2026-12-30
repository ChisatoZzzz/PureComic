package com.purecomic.core.domain

import com.purecomic.core.domain.error.CloudflareChallengeException
import com.purecomic.core.domain.error.PureComicException
import com.purecomic.core.domain.error.ScriptSecurityException
import com.purecomic.core.domain.error.ScriptTimeoutException
import com.purecomic.core.domain.model.CategoryTab
import com.purecomic.core.domain.model.ComicDetail
import com.purecomic.core.domain.model.ComicSource
import com.purecomic.core.domain.model.ComicSummary
import com.purecomic.core.domain.model.EngineType
import com.purecomic.core.domain.model.PageImage
import com.purecomic.core.domain.model.PagedResult
import com.purecomic.core.domain.model.ReaderBackground
import com.purecomic.core.domain.model.ReaderMode
import com.purecomic.core.domain.model.SourceCapabilities
import com.purecomic.core.domain.model.UserPreferences
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainContractTest {

    private val stubSource = object : ComicSource {
        override val id: String = "stub"
        override val name: String = "Stub"
        override val engineType: EngineType = EngineType.PURE_JS
        override val capabilities: SourceCapabilities = SourceCapabilities()

        override suspend fun getCategories(): List<CategoryTab> = emptyList()
        override suspend fun getCategoryComics(categoryUrl: String, page: Int): PagedResult<ComicSummary> =
            PagedResult(emptyList(), page, false)
        override suspend fun search(query: String, page: Int): PagedResult<ComicSummary> =
            PagedResult(emptyList(), page, false)
        override suspend fun getDetail(comicId: String): ComicDetail =
            ComicDetail(id = comicId, sourceId = id, title = "Sample", coverUrl = "")
        override suspend fun getChapterImages(comicId: String, chapterPath: String): List<PageImage> =
            emptyList()
        override suspend fun getImageHeaders(imageUrl: String): Map<String, String> = emptyMap()
    }

    @Test
    fun defaultResolveLazyImageReturnsOriginalUrl() = runTest {
        val url = "https://img.example/page1.jpg"
        assertEquals(url, stubSource.resolveLazyImage(url))
    }

    @Test
    fun errorHierarchyExtendsPureComicException() {
        val cf: PureComicException = CloudflareChallengeException("https://example.com", 403)
        val timeout: PureComicException = ScriptTimeoutException(5_000L)
        val security: PureComicException = ScriptSecurityException("java.lang.Runtime")

        assertTrue(cf is CloudflareChallengeException)
        assertTrue(timeout is ScriptTimeoutException)
        assertTrue(security is ScriptSecurityException)
    }

    @Test
    fun userPreferencesDefaultsAreSafe() {
        val prefs = UserPreferences()
        assertEquals(ReaderMode.WEBTOON, prefs.defaultReaderMode)
        assertEquals(ReaderBackground.WHITE, prefs.readerBackground)
        assertTrue(prefs.wifiOnlyDownload)
        assertFalse(prefs.incognitoMode)
        assertFalse(prefs.appLockEnabled)
    }
}
