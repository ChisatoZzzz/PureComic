package com.purecomic.core.domain.model

data class CategoryTab(
    val name: String,
    val url: String,
)

data class ComicSummary(
    val id: String,
    val sourceId: String,
    val title: String,
    val coverUrl: String,
    val author: String = "",
    val latestUpdate: String = "",
)

data class Chapter(
    val id: String,
    val title: String,
    val path: String,
    val orderIndex: Int,
    val updatedAt: String = "",
)

data class ShuntRoute(
    val name: String,
    val url: String,
)

data class ComicDetail(
    val id: String,
    val sourceId: String,
    val title: String,
    val coverUrl: String,
    val author: String = "",
    val intro: String = "",
    val status: String = "",
    val updatedAt: String = "",
    val chapters: List<Chapter> = emptyList(),
    val shunts: List<ShuntRoute> = emptyList(),
)

data class PageImage(
    val index: Int,
    val url: String,
    val isLazy: Boolean = false,
    val headers: Map<String, String> = emptyMap(),
)

data class PagedResult<T>(
    val items: List<T>,
    val page: Int,
    val hasNextPage: Boolean,
)
