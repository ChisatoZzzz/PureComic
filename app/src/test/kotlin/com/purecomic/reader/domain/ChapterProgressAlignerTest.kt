package com.purecomic.reader.domain

import com.purecomic.core.domain.model.Chapter
import com.purecomic.core.domain.model.ReadingProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChapterProgressAlignerTest {
    private val chapters = listOf(
        Chapter("c0", "第1话 启程", "/c0", 0),
        Chapter("c1", "第2话：初遇！", "/c1", 1),
        Chapter("c2", "第3话 归来", "/c2", 2),
        Chapter("c3", "第4话 终章", "/c3", 3),
    )

    @Test
    fun unreadWorkReturnsNullAndClassifiesAllChaptersUnread() {
        val idx = ChapterProgressAligner.findAlignedChapterIndexOrNull(null, chapters)
        assertNull(idx)
        chapters.indices.forEach { i ->
            assertEquals(ChapterReadState.UNREAD, ChapterProgressAligner.classifyChapterReadState(i, idx))
        }
    }

    @Test
    fun matchesNormalizedTitleEvenWithPunctuationFromReaderEngine() {
        // ReaderEngine's ChapterTitleNormalizer preserves punctuation and single spaces.
        val progress = ReadingProgress(
            workId = "w1",
            chapterIndex = 0, // intentionally mismatched index (e.g. after switching source)
            chapterTitleNormalized = "第2话：初遇！",
            pageIndex = 7,
            updatedAt = 100L,
        )
        assertEquals(1, ChapterProgressAligner.findAlignedChapterIndexOrNull(progress, chapters))
    }

    @Test
    fun fallsBackToClampedChapterIndexWhenTitleMissing() {
        val progress = ReadingProgress(
            workId = "w1",
            chapterIndex = 99,
            chapterTitleNormalized = "不存在的标题",
            pageIndex = 2,
            updatedAt = 100L,
        )
        assertEquals(3, ChapterProgressAligner.findAlignedChapterIndexOrNull(progress, chapters))
    }

    @Test
    fun threeStateClassificationRemainsAccurateWhenDisplayedReversed() {
        val currentIdx = 2
        val reversedCanonicalIndices = chapters.indices.toList().reversed() // [3, 2, 1, 0]
        val states = reversedCanonicalIndices.map {
            ChapterProgressAligner.classifyChapterReadState(it, currentIdx)
        }
        assertEquals(
            listOf(
                ChapterReadState.UNREAD,  // canonical 3 (newer, unread!)
                ChapterReadState.CURRENT, // canonical 2
                ChapterReadState.READ,    // canonical 1
                ChapterReadState.READ,    // canonical 0
            ),
            states,
        )
    }
}
