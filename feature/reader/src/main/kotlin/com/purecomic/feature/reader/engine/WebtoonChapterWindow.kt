package com.purecomic.feature.reader.engine

sealed interface WebtoonStreamItem {
    val key: String
    val chapterIndex: Int
    val chapterPath: String

    data class ChapterDivider(
        override val chapterIndex: Int,
        override val chapterPath: String,
        val chapterTitle: String,
        val isFirstChapter: Boolean,
    ) : WebtoonStreamItem {
        override val key: String get() = "div_${chapterIndex}_$chapterPath"
    }

    data class PageItem(
        override val chapterIndex: Int,
        override val chapterPath: String,
        val pageIndex: Int,
        val totalPagesInChapter: Int,
        val page: ReaderPageItem,
    ) : WebtoonStreamItem {
        override val key: String get() = "page_${chapterIndex}_${chapterPath}_${pageIndex}_${page.rawUrl}"
    }
}

data class LoadedWebtoonChapter(
    val chapterIndex: Int,
    val chapterPath: String,
    val chapterTitle: String,
    val pages: List<ReaderPageItem>,
)

data class WebtoonWindowMutation(
    val items: List<WebtoonStreamItem>,
    val scrollIndexDelta: Int,
    val startChapterIndex: Int,
    val endChapterIndex: Int,
)

data class WebtoonPosition(
    val chapterIndex: Int,
    val chapterPath: String,
    val chapterTitle: String,
    val pageIndex: Int,
)

data class WebtoonScrollCompensation(
    val nonce: Long,
    val deltaItems: Int,
)

/**
 * Bounded sliding window holding at most [maxChapters] loaded chapters for continuous
 * vertical webtoon reading. Thread-safe via [lock].
 */
class WebtoonChapterWindow(
    private val maxChapters: Int = MAX_WINDOW_CHAPTERS,
) {
    private val lock = Any()
    private val chapters = ArrayDeque<LoadedWebtoonChapter>()
    private var isReversed: Boolean = false
    private var totalChapters: Int = 0

    init {
        require(maxChapters >= 1) { "maxChapters must be >= 1" }
    }

    private fun step(): Int = if (isReversed) -1 else 1

    fun resetTo(
        chapter: LoadedWebtoonChapter,
        isReversed: Boolean = false,
        totalChapters: Int = 0,
    ): WebtoonWindowMutation = synchronized(lock) {
        this.isReversed = isReversed
        this.totalChapters = totalChapters
        chapters.clear()
        chapters.addLast(chapter)
        buildMutationLocked(scrollIndexDelta = 0)
    }

    fun appendNext(chapter: LoadedWebtoonChapter): WebtoonWindowMutation? = synchronized(lock) {
        val last = chapters.lastOrNull() ?: return null
        if (chapter.chapterIndex != last.chapterIndex + step()) return null
        chapters.addLast(chapter)
        var scrollDelta = 0
        while (chapters.size > maxChapters) {
            val removed = chapters.removeFirst()
            scrollDelta -= itemCountOf(removed)
        }
        buildMutationLocked(scrollIndexDelta = scrollDelta)
    }

    fun prependPrevious(chapter: LoadedWebtoonChapter): WebtoonWindowMutation? = synchronized(lock) {
        val first = chapters.firstOrNull() ?: return null
        if (chapter.chapterIndex != first.chapterIndex - step()) return null
        chapters.addFirst(chapter)
        val prependedCount = itemCountOf(chapter)
        while (chapters.size > maxChapters) {
            chapters.removeLast()
        }
        buildMutationLocked(scrollIndexDelta = prependedCount)
    }

    fun updatePage(
        chapterPath: String,
        pageIndex: Int,
        transform: (ReaderPageItem) -> ReaderPageItem,
    ): List<WebtoonStreamItem>? = synchronized(lock) {
        val idx = chapters.indexOfFirst { it.chapterPath == chapterPath }
        if (idx < 0) return null
        val chapter = chapters[idx]
        if (pageIndex !in chapter.pages.indices) return null
        val updatedPages = chapter.pages.toMutableList().apply {
            this[pageIndex] = transform(this[pageIndex])
        }
        chapters[idx] = chapter.copy(pages = updatedPages)
        flattenLocked()
    }

    fun pagesForChapter(chapterIndex: Int): List<ReaderPageItem> = synchronized(lock) {
        chapters.firstOrNull { it.chapterIndex == chapterIndex }?.pages.orEmpty()
    }

    fun chapterRange(): IntRange = synchronized(lock) {
        val first = chapters.firstOrNull() ?: return IntRange.EMPTY
        val last = chapters.lastOrNull() ?: return IntRange.EMPTY
        first.chapterIndex..last.chapterIndex
    }

    fun loadedChapterCount(): Int = synchronized(lock) { chapters.size }

    fun findFlatIndex(chapterIndex: Int, pageIndex: Int): Int = synchronized(lock) {
        if (chapters.isEmpty()) return 0
        var offset = 0
        for (chapter in chapters) {
            if (chapter.chapterIndex == chapterIndex) {
                return if (chapter.pages.isEmpty()) {
                    offset
                } else {
                    offset + 1 + pageIndex.coerceIn(0, chapter.pages.lastIndex)
                }
            }
            offset += itemCountOf(chapter)
        }
        0
    }

    fun resolvePosition(flatIndex: Int): WebtoonPosition? = synchronized(lock) {
        if (chapters.isEmpty()) return null
        val total = chapters.sumOf(::itemCountOf)
        if (total == 0) return null
        val clamped = flatIndex.coerceIn(0, total - 1)
        var offset = 0
        for (chapter in chapters) {
            val count = itemCountOf(chapter)
            if (clamped < offset + count) {
                val localIndex = clamped - offset
                val pageIndex = if (localIndex <= 0 || chapter.pages.isEmpty()) {
                    0
                } else {
                    (localIndex - 1).coerceIn(0, chapter.pages.lastIndex)
                }
                return WebtoonPosition(
                    chapterIndex = chapter.chapterIndex,
                    chapterPath = chapter.chapterPath,
                    chapterTitle = chapter.chapterTitle,
                    pageIndex = pageIndex,
                )
            }
            offset += count
        }
        val last = chapters.last()
        return WebtoonPosition(
            chapterIndex = last.chapterIndex,
            chapterPath = last.chapterPath,
            chapterTitle = last.chapterTitle,
            pageIndex = last.pages.lastIndex.coerceAtLeast(0),
        )
    }

    fun shouldAppendNext(flatIndex: Int, totalChapters: Int, thresholdPages: Int = APPEND_THRESHOLD_PAGES): Boolean =
        synchronized(lock) {
            if (nextChapterIndexToAppendLocked(totalChapters) == null) return false
            val total = chapters.sumOf(::itemCountOf)
            if (total == 0) return false
            val clamped = flatIndex.coerceIn(0, total - 1)
            val remainingFlat = (total - 1 - clamped).coerceAtLeast(0)
            if (remainingFlat <= thresholdPages) return true
            val last = chapters.last()
            val lastStartOffset = total - itemCountOf(last)
            if (clamped < lastStartOffset) return false
            val pageCount = last.pages.size
            if (pageCount <= SHORT_CHAPTER_PAGE_LIMIT) return true
            val localIndex = (clamped - lastStartOffset).coerceAtLeast(0)
            val pageIndex = (localIndex - 1).coerceAtLeast(0)
            val remainingPages = (pageCount - 1 - pageIndex).coerceAtLeast(0)
            val reachedHalf = (pageIndex + 1) * 2 >= pageCount
            remainingPages <= thresholdPages || reachedHalf
        }

    fun shouldPrependPrevious(
        flatIndex: Int,
        totalChapters: Int = this.totalChapters,
        thresholdPages: Int = PREPEND_THRESHOLD_PAGES,
    ): Boolean =
        synchronized(lock) {
            if (prevChapterIndexToPrependLocked(totalChapters) == null) return false
            val first = chapters.firstOrNull() ?: return false
            val firstCount = itemCountOf(first)
            if (flatIndex >= firstCount) return false
            if (first.pages.size <= SHORT_CHAPTER_PAGE_LIMIT) return true
            val pageIndex = (flatIndex - 1).coerceAtLeast(0)
            pageIndex <= thresholdPages
        }

    fun nextChapterIndexToAppend(totalChapters: Int): Int? = synchronized(lock) {
        nextChapterIndexToAppendLocked(totalChapters)
    }

    fun prevChapterIndexToPrepend(totalChapters: Int = this.totalChapters): Int? = synchronized(lock) {
        prevChapterIndexToPrependLocked(totalChapters)
    }

    private fun nextChapterIndexToAppendLocked(totalChapters: Int): Int? {
        val last = chapters.lastOrNull() ?: return null
        val next = last.chapterIndex + step()
        return if (next in 0 until totalChapters) next else null
    }

    private fun prevChapterIndexToPrependLocked(totalChapters: Int): Int? {
        val first = chapters.firstOrNull() ?: return null
        val prev = first.chapterIndex - step()
        val upper = if (totalChapters > 0) totalChapters else Int.MAX_VALUE
        return if (prev in 0 until upper) prev else null
    }

    private fun buildMutationLocked(scrollIndexDelta: Int): WebtoonWindowMutation = WebtoonWindowMutation(
        items = flattenLocked(),
        scrollIndexDelta = scrollIndexDelta,
        startChapterIndex = chapters.firstOrNull()?.chapterIndex ?: -1,
        endChapterIndex = chapters.lastOrNull()?.chapterIndex ?: -1,
    )

    private fun flattenLocked(): List<WebtoonStreamItem> {
        val total = chapters.sumOf(::itemCountOf)
        val result = ArrayList<WebtoonStreamItem>(total)
        val firstOverallIndex = if (isReversed && totalChapters > 0) totalChapters - 1 else 0
        for (chapter in chapters) {
            result.add(
                WebtoonStreamItem.ChapterDivider(
                    chapterIndex = chapter.chapterIndex,
                    chapterPath = chapter.chapterPath,
                    chapterTitle = chapter.chapterTitle,
                    isFirstChapter = chapter.chapterIndex == firstOverallIndex,
                ),
            )
            val pageCount = chapter.pages.size
            for (i in 0 until pageCount) {
                result.add(
                    WebtoonStreamItem.PageItem(
                        chapterIndex = chapter.chapterIndex,
                        chapterPath = chapter.chapterPath,
                        pageIndex = i,
                        totalPagesInChapter = pageCount,
                        page = chapter.pages[i],
                    ),
                )
            }
        }
        return result
    }

    companion object {
        const val MAX_WINDOW_CHAPTERS = 3
        const val APPEND_THRESHOLD_PAGES = 6
        const val PREPEND_THRESHOLD_PAGES = 6
        const val SHORT_CHAPTER_PAGE_LIMIT = 10

        fun itemCountOf(chapter: LoadedWebtoonChapter): Int = 1 + chapter.pages.size
    }
}

/**
 * Resolves the new index of the item currently visible at [currentFirstVisibleIndex]
 * using the live item key from [previousItems].
 *
 * Returns `null` when no scroll adjustment should happen:
 * - pure tail appends (`compensation.deltaItems == 0`),
 * - missing/stale key (never falls back to index `0` or chapter page 1),
 * - or when the index did not change.
 */
fun resolveWebtoonAnchorTarget(
    previousItems: List<WebtoonStreamItem>,
    newItems: List<WebtoonStreamItem>,
    currentFirstVisibleIndex: Int,
    compensation: WebtoonScrollCompensation?,
): Int? {
    if (compensation == null || compensation.deltaItems == 0) return null
    if (previousItems.isEmpty() || newItems.isEmpty()) return null
    val liveKey = previousItems.getOrNull(currentFirstVisibleIndex)?.key ?: return null
    val targetIdx = newItems.indexOfFirst { it.key == liveKey }
    if (targetIdx < 0 || targetIdx == currentFirstVisibleIndex) return null
    return targetIdx
}
