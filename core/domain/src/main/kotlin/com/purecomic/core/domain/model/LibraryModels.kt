package com.purecomic.core.domain.model

enum class ReaderMode {
    WEBTOON,
    LTR,
    RTL,
}

data class Work(
    val workId: String,
    val title: String,
    val author: String = "",
    val coverUrl: String = "",
    val isFavorite: Boolean = false,
    val isPinned: Boolean = false,
    val readerModeOverride: ReaderMode? = null,
    val totalReadSeconds: Long = 0L,
    val createdAt: Long = 0L,
)

data class SourceBinding(
    val bindingId: String,
    val workId: String,
    val sourceId: String,
    val remoteComicId: String,
    val isActive: Boolean = true,
    val lastChapterTitle: String = "",
    val updatedAt: Long = 0L,
)

data class ReadingProgress(
    val workId: String,
    val chapterIndex: Int,
    val chapterTitleNormalized: String,
    val pageIndex: Int,
    val pageOffsetRatio: Float = 0f,
    val updatedAt: Long = 0L,
)
