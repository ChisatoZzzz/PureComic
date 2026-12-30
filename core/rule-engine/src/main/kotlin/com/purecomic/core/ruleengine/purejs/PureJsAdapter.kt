package com.purecomic.core.ruleengine.purejs

import com.purecomic.core.domain.model.CategoryTab
import com.purecomic.core.domain.model.ComicDetail
import com.purecomic.core.domain.model.ComicSource
import com.purecomic.core.domain.model.ComicSummary
import com.purecomic.core.domain.model.EngineType
import com.purecomic.core.domain.model.PageImage
import com.purecomic.core.domain.model.PagedResult
import com.purecomic.core.domain.model.SourceCapabilities

data class PureJsManifest(
    val id: String,
    val name: String,
    val version: Int = 1,
    val baseUrl: String,
)

/**
 * Reserved adapter skeleton for future structured `PureJS` module plugins.
 * Full async runtime bindings will be implemented once PureJS sources are introduced.
 */
class PureJsAdapter(
    val manifest: PureJsManifest,
    val scriptSource: String,
) : ComicSource {
    override val id: String = manifest.id
    override val name: String = manifest.name
    override val engineType: EngineType = EngineType.PURE_JS
    override val capabilities: SourceCapabilities = SourceCapabilities(
        supportsCategories = false,
        supportsShunt = false,
        supportsLogin = false,
        supportsLazyImage = false,
    )

    override suspend fun getCategories(): List<CategoryTab> = emptyList()

    override suspend fun getCategoryComics(categoryUrl: String, page: Int): PagedResult<ComicSummary> =
        throw UnsupportedOperationException("PureJS runtime is not yet implemented for source: $id")

    override suspend fun search(query: String, page: Int): PagedResult<ComicSummary> =
        throw UnsupportedOperationException("PureJS runtime is not yet implemented for source: $id")

    override suspend fun getDetail(comicId: String): ComicDetail =
        throw UnsupportedOperationException("PureJS runtime is not yet implemented for source: $id")

    override suspend fun getChapterImages(comicId: String, chapterPath: String): List<PageImage> =
        throw UnsupportedOperationException("PureJS runtime is not yet implemented for source: $id")

    override suspend fun getImageHeaders(imageUrl: String): Map<String, String> = emptyMap()
}
