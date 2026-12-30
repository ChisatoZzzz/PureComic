package com.purecomic.reader

import com.purecomic.core.domain.model.ComicSummary
import com.purecomic.reader.domain.AggregateSearchUseCase
import com.purecomic.reader.domain.AggregatedComic
import com.purecomic.reader.domain.ChapterProgressAligner
import com.purecomic.reader.domain.ChapterReadState
import com.purecomic.reader.domain.SearchFilterOptions
import com.purecomic.reader.domain.SearchRelevanceScorer
import com.purecomic.reader.domain.SearchTextNormalizer
import com.purecomic.reader.domain.SourceSearchEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchRelevanceScorerTest {

    private fun entry(
        sourceId: String,
        comicId: String,
        title: String,
        author: String = "",
    ) = SourceSearchEntry(
        sourceId = sourceId,
        sourceName = "Source-$sourceId",
        summary = ComicSummary(id = comicId, sourceId = sourceId, title = title, coverUrl = "https://img/$comicId.jpg", author = author),
    )

    private fun group(
        title: String,
        author: String = "",
        sourceCount: Int = 1,
    ): AggregatedComic {
        val entries = (1..sourceCount).map { idx ->
            entry("s$idx", "${title}_$idx", title, author)
        }
        return AggregatedComic(
            normalizedTitle = SearchTextNormalizer.normalizeForKey(title),
            displayTitle = title,
            coverUrl = "https://img/cover.jpg",
            author = author,
            latestUpdate = "",
            entries = entries,
        )
    }

    @Test
    fun traditionalSimplifiedUnificationAggregatesAndHighlightsCorrectly() {
        val useCase = AggregateSearchUseCase()
        val aggregated = useCase.aggregateEntries(
            listOf(
                entry("s1", "1", "鬼滅之刃(全彩)", author = "吾峠呼世晴"),
                entry("s2", "2", "鬼灭之刃", author = "吾峠呼世晴"),
                entry("s3", "3", "【高清】鬼滅之刃", author = "吾峠呼世晴"),
            ),
        )
        assertEquals(1, aggregated.size)
        assertEquals(3, aggregated.first().entries.size)
        assertEquals("鬼灭之刃", aggregated.first().normalizedTitle)

        val ranges = SearchTextNormalizer.findHighlightRanges("鬼滅之刃(全彩)", "鬼灭之刃")
        assertEquals(listOf(0..3), ranges)
    }

    @Test
    fun fourTierRelevanceRankingAndMultiSourceConsensusTieBreak() {
        val exactOneSource = group("海贼王", sourceCount = 1)
        val exactThreeSources = group("海賊王(全彩)", sourceCount = 3)
        val prefixContains = group("海贼王剧场版红发歌姬", sourceCount = 5)
        val midContains = group("新海贼王外传", sourceCount = 4)
        val authorMatch = group("尾田短篇集", author = "海贼王作者", sourceCount = 6)
        val broadNoise = group("完全不相关的推荐漫画", sourceCount = 9)

        val ranked = SearchRelevanceScorer.filterAndRank(
            groups = listOf(broadNoise, authorMatch, midContains, prefixContains, exactOneSource, exactThreeSources),
            query = "海贼王",
        )
        assertEquals(0, ranked.hiddenBroadCount)
        assertEquals(
            listOf("海賊王(全彩)", "海贼王", "海贼王剧场版红发歌姬", "新海贼王外传", "尾田短篇集", "完全不相关的推荐漫画"),
            ranked.visibleGroups.map { it.displayTitle },
        )
    }

    @Test
    fun exactModeKeepsTier1And2HidesBroadNoiseAndSupportsShowAllOverride() {
        val exactBracketed = group("鬼滅之刃（全彩版）", sourceCount = 2)
        val subtitleContains = group("鬼灭之刃 无限列车篇", sourceCount = 1)
        val tokenOnly = group("鬼与刃之灭世录", sourceCount = 2)
        val broad = group("热门国漫合集", sourceCount = 4)

        val filtered = SearchRelevanceScorer.filterAndRank(
            groups = listOf(broad, tokenOnly, subtitleContains, exactBracketed),
            query = "鬼灭之刃",
            filters = SearchFilterOptions(exactTitleMatch = true, authorOnly = false),
            showAllOverride = false,
        )
        assertEquals(listOf("鬼滅之刃（全彩版）", "鬼灭之刃 无限列车篇"), filtered.visibleGroups.map { it.displayTitle })
        assertEquals(2, filtered.hiddenBroadCount)

        val expanded = SearchRelevanceScorer.filterAndRank(
            groups = listOf(broad, tokenOnly, subtitleContains, exactBracketed),
            query = "鬼灭之刃",
            filters = SearchFilterOptions(exactTitleMatch = true, authorOnly = false),
            showAllOverride = true,
        )
        assertEquals(4, expanded.visibleGroups.size)
        assertEquals(0, expanded.hiddenBroadCount)
    }

    @Test
    fun exactAndAuthorOnlyCombinationMatchesAuthorOnly() {
        val byAuthor = group("进击的巨人", author = "諫山創", sourceCount = 2)
        val byAuthorTokenOnly = group("异世界", author = "谏山 特别创刊", sourceCount = 1)
        val titleOnly = group("谏山创访谈录", author = "编辑部", sourceCount = 3)

        val result = SearchRelevanceScorer.filterAndRank(
            groups = listOf(titleOnly, byAuthorTokenOnly, byAuthor),
            query = "谏山创",
            filters = SearchFilterOptions(exactTitleMatch = true, authorOnly = true),
        )
        assertEquals(listOf("进击的巨人"), result.visibleGroups.map { it.displayTitle })
        assertTrue(result.hiddenBroadCount >= 0)
    }

    @Test
    fun chapterReadStateAlignsWithNormalAndReversedOrder() {
        // Normal order (0 -> 4), currently reading index 2: 0,1 = READ; 2 = CURRENT; 3,4 = UNREAD
        assertEquals(ChapterReadState.READ, ChapterProgressAligner.classifyChapterReadState(0, 2, isReversed = false))
        assertEquals(ChapterReadState.READ, ChapterProgressAligner.classifyChapterReadState(1, 2, isReversed = false))
        assertEquals(ChapterReadState.CURRENT, ChapterProgressAligner.classifyChapterReadState(2, 2, isReversed = false))
        assertEquals(ChapterReadState.UNREAD, ChapterProgressAligner.classifyChapterReadState(3, 2, isReversed = false))

        // Reversed order (4 -> 0), currently reading index 2: 4,3 = READ; 2 = CURRENT; 1,0 = UNREAD
        assertEquals(ChapterReadState.UNREAD, ChapterProgressAligner.classifyChapterReadState(0, 2, isReversed = true))
        assertEquals(ChapterReadState.UNREAD, ChapterProgressAligner.classifyChapterReadState(1, 2, isReversed = true))
        assertEquals(ChapterReadState.CURRENT, ChapterProgressAligner.classifyChapterReadState(2, 2, isReversed = true))
        assertEquals(ChapterReadState.READ, ChapterProgressAligner.classifyChapterReadState(3, 2, isReversed = true))
        assertEquals(ChapterReadState.READ, ChapterProgressAligner.classifyChapterReadState(4, 2, isReversed = true))
    }

    @Test
    fun tierThreeMultiTokenPrefersMultiSourceConsensusOverLength() {
        val multiSourceLongTitle = group("转生成史莱姆关于我转生变成超长副标题史莱姆", sourceCount = 4)
        val singleSourceShortTitle = group("关于史莱姆转生", sourceCount = 1)
        val broadNoise = group("异世界冒险物语", sourceCount = 8)

        val ranked = SearchRelevanceScorer.filterAndRank(
            groups = listOf(broadNoise, singleSourceShortTitle, multiSourceLongTitle),
            query = "转生 史莱姆",
        )
        assertEquals(
            listOf(
                "转生成史莱姆关于我转生变成超长副标题史莱姆",
                "关于史莱姆转生",
                "异世界冒险物语",
            ),
            ranked.visibleGroups.map { it.displayTitle },
        )
    }
}
