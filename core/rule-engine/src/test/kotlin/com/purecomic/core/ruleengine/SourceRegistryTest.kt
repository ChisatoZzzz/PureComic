package com.purecomic.core.ruleengine

import com.purecomic.core.domain.error.SourceNotFoundException
import com.purecomic.core.domain.model.CategoryTab
import com.purecomic.core.domain.model.ComicDetail
import com.purecomic.core.domain.model.ComicSource
import com.purecomic.core.domain.model.ComicSummary
import com.purecomic.core.domain.model.EngineType
import com.purecomic.core.domain.model.PageImage
import com.purecomic.core.domain.model.PagedResult
import com.purecomic.core.domain.model.SourceCapabilities
import com.purecomic.core.ruleengine.registry.SourceRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class SourceRegistryTest {

    private fun fakeSource(id: String): ComicSource = object : ComicSource {
        override val id: String = id
        override val name: String = "Source $id"
        override val engineType: EngineType = EngineType.ZSCOMIC
        override val capabilities: SourceCapabilities = SourceCapabilities(supportsCategories = true)

        override suspend fun getCategories(): List<CategoryTab> = emptyList()
        override suspend fun getCategoryComics(categoryUrl: String, page: Int): PagedResult<ComicSummary> =
            PagedResult(emptyList(), page, false)
        override suspend fun search(query: String, page: Int): PagedResult<ComicSummary> =
            PagedResult(emptyList(), page, false)
        override suspend fun getDetail(comicId: String): ComicDetail =
            ComicDetail(comicId, id, "Title", "")
        override suspend fun getChapterImages(comicId: String, chapterPath: String): List<PageImage> =
            emptyList()
        override suspend fun getImageHeaders(imageUrl: String): Map<String, String> = emptyMap()
    }

    @Test
    fun registerGetAndClearWorkCorrectly() {
        val registry = SourceRegistry()
        val s1 = fakeSource("s1")
        val s2 = fakeSource("s2")

        registry.register(s1)
        registry.registerAll(listOf(s2))

        assertSame(s1, registry.get("s1"))
        assertSame(s2, registry.require("s2"))
        assertEquals(2, registry.getAll().size)

        registry.unregister("s1")
        assertNull(registry.get("s1"))
        assertEquals(1, registry.getAll().size)

        registry.clear()
        assertEquals(0, registry.getAll().size)
    }

    @Test(expected = SourceNotFoundException::class)
    fun requireThrowsWhenSourceMissing() {
        SourceRegistry().require("missing")
    }
}
