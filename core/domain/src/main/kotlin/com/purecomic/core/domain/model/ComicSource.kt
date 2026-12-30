package com.purecomic.core.domain.model

enum class EngineType {
    ZSCOMIC,
    PURE_JS,
    LOCAL,
}

data class SourceCapabilities(
    val supportsCategories: Boolean = false,
    val supportsShunt: Boolean = false,
    val supportsLogin: Boolean = false,
    val supportsLazyImage: Boolean = false,
)

interface ComicSource {
    val id: String
    val name: String
    val engineType: EngineType
    val capabilities: SourceCapabilities

    suspend fun getCategories(): List<CategoryTab>
    suspend fun getCategoryComics(categoryUrl: String, page: Int): PagedResult<ComicSummary>
    suspend fun search(query: String, page: Int): PagedResult<ComicSummary>
    suspend fun getDetail(comicId: String): ComicDetail
    suspend fun getShuntChapters(comicId: String, shuntUrl: String): List<Chapter> = emptyList()
    suspend fun getChapterImages(comicId: String, chapterPath: String): List<PageImage>
    suspend fun resolveLazyImage(lazyUrl: String): String = lazyUrl
    suspend fun getImageHeaders(imageUrl: String): Map<String, String>
}
