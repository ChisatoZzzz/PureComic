package com.purecomic.reader.domain

import com.purecomic.core.domain.model.Chapter
import com.purecomic.core.domain.model.ReadingProgress

enum class ChapterReadState {
    CURRENT,
    READ,
    UNREAD,
}

object ChapterProgressAligner {
    private val CLEAN_REGEX = Regex("[\\s\\p{Punct}\\u3000-\\u303F]+")

    fun normalizeChapterTitle(title: String): String =
        CLEAN_REGEX.replace(title.trim().lowercase(), "")

    /**
     * Returns the canonical 0-based chapter index in `chapters` matching `progress`,
     * or `null` when there is no reading progress or no chapters (so unread comics
     * never falsely highlight Chapter 1).
     */
    fun findAlignedChapterIndexOrNull(progress: ReadingProgress?, chapters: List<Chapter>): Int? {
        if (progress == null || chapters.isEmpty()) return null
        val targetNorm = normalizeChapterTitle(progress.chapterTitleNormalized)
        if (targetNorm.isNotBlank()) {
            val matched = chapters.indexOfFirst { normalizeChapterTitle(it.title) == targetNorm }
            if (matched >= 0) return matched
        }
        return progress.chapterIndex.coerceIn(0, chapters.lastIndex)
    }

    fun findAlignedChapterIndex(progress: ReadingProgress?, chapters: List<Chapter>): Int =
        findAlignedChapterIndexOrNull(progress, chapters) ?: 0

    /**
     * Classifies chapter read state along the active reading direction:
     * - Normal (`isReversed = false`): indices below `currentReadIndex` are read.
     * - Reversed (`isReversed = true`): indices above `currentReadIndex` are read.
     */
    fun classifyChapterReadState(
        canonicalIndex: Int,
        currentReadIndex: Int?,
        isReversed: Boolean = false,
    ): ChapterReadState = when {
        currentReadIndex == null -> ChapterReadState.UNREAD
        canonicalIndex == currentReadIndex -> ChapterReadState.CURRENT
        !isReversed && canonicalIndex < currentReadIndex -> ChapterReadState.READ
        isReversed && canonicalIndex > currentReadIndex -> ChapterReadState.READ
        else -> ChapterReadState.UNREAD
    }
}
