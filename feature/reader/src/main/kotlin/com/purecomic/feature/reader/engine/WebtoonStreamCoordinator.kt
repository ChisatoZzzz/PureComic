package com.purecomic.feature.reader.engine

import com.purecomic.core.domain.model.Chapter
import com.purecomic.core.domain.model.PageImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/**
 * Coordinates asynchronous appending/prepending of adjacent chapters into [WebtoonChapterWindow]
 * and single-page retry inside adjacent streamed chapters, with generation guards so stale
 * results after a manual jump never corrupt the active stream.
 */
internal class WebtoonStreamCoordinator(
    private val scope: CoroutineScope,
    private val sourceId: String,
    private val sourceProvider: ReaderSourceProvider,
    private val runWithCf: suspend (suspend () -> Any?) -> Any?,
    private val fetchChapterPages: suspend (Chapter) -> List<PageImage>,
    private val onWindowMutated: (WebtoonWindowMutation, WebtoonScrollCompensation?) -> Unit,
    private val onItemsUpdated: (List<WebtoonStreamItem>) -> Unit,
    private val onLoadingFlagsChanged: (isLoadingPrev: Boolean, isLoadingNext: Boolean) -> Unit,
    maxChapters: Int = WebtoonChapterWindow.MAX_WINDOW_CHAPTERS,
) {
    private val window = WebtoonChapterWindow(maxChapters)
    private val windowGeneration = AtomicLong(0L)
    private val compensationNonce = AtomicLong(0L)

    @Volatile private var isLoadingPrev = false
    @Volatile private var isLoadingNext = false
    private var prevLoadJob: Job? = null
    private var nextLoadJob: Job? = null

    fun resetTo(
        chapter: LoadedWebtoonChapter,
        isReversed: Boolean = false,
        totalChapters: Int = 0,
    ): WebtoonWindowMutation {
        windowGeneration.incrementAndGet()
        cancelAll()
        return window.resetTo(chapter, isReversed, totalChapters)
    }

    fun maybeExpandAround(flatIndex: Int, chapters: List<Chapter>, allowPrepend: Boolean) {
        if (chapters.isEmpty()) return
        if (window.shouldAppendNext(flatIndex, chapters.size) && !isLoadingNext) {
            val nextIdx = window.nextChapterIndexToAppend(chapters.size)
            nextIdx?.let(chapters::getOrNull)?.let { launchLoad(nextIdx, it, isAppend = true) }
        }
        if (allowPrepend && window.shouldPrependPrevious(flatIndex, chapters.size) && !isLoadingPrev) {
            val prevIdx = window.prevChapterIndexToPrepend(chapters.size)
            prevIdx?.let(chapters::getOrNull)?.let { launchLoad(prevIdx, it, isAppend = false) }
        }
    }

    private fun launchLoad(chapterIndex: Int, chapter: Chapter, isAppend: Boolean) {
        val gen = windowGeneration.get()
        if (isAppend) isLoadingNext = true else isLoadingPrev = true
        onLoadingFlagsChanged(isLoadingPrev, isLoadingNext)
        val job = scope.launch {
            try {
                val rawImages = fetchChapterPages(chapter)
                if (windowGeneration.get() != gen) return@launch
                val items = rawImages.mapIndexed { idx, img ->
                    ReaderPageItem(idx, img.url, if (img.isLazy) null else img.url, img.isLazy, img.headers)
                }
                val loaded = LoadedWebtoonChapter(chapterIndex, chapter.path, chapter.title, items)
                val mutation = if (isAppend) window.appendNext(loaded) else window.prependPrevious(loaded)
                if (mutation != null) {
                    val compensation = if (mutation.scrollIndexDelta != 0) {
                        WebtoonScrollCompensation(compensationNonce.incrementAndGet(), mutation.scrollIndexDelta)
                    } else null
                    onWindowMutated(mutation, compensation)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // Silent failure; user can keep reading current chapter.
            } finally {
                if (windowGeneration.get() == gen) {
                    if (isAppend) isLoadingNext = false else isLoadingPrev = false
                    onLoadingFlagsChanged(isLoadingPrev, isLoadingNext)
                }
            }
        }
        if (isAppend) nextLoadJob = job else prevLoadJob = job
    }

    fun retryAdjacentPage(currentItems: List<WebtoonStreamItem>, chapterPath: String, pageIndex: Int) {
        val item = (currentItems.firstOrNull {
            it is WebtoonStreamItem.PageItem && it.chapterPath == chapterPath && it.pageIndex == pageIndex
        } as? WebtoonStreamItem.PageItem)?.page ?: return
        scope.launch {
            if (!item.isLazy && !item.resolvedUrl.isNullOrBlank()) {
                window.updatePage(chapterPath, pageIndex) { it.copy(errorMessage = null) }?.let(onItemsUpdated)
                return@launch
            }
            window.updatePage(chapterPath, pageIndex) { it.copy(isResolving = true, errorMessage = null) }?.let(onItemsUpdated)
            try {
                val source = sourceProvider.getSource(sourceId) ?: error("未找到图源")
                val url = runWithCf { source.resolveLazyImage(item.rawUrl) } as String
                val headers = item.headers.ifEmpty { source.getImageHeaders(url) }
                window.updatePage(chapterPath, pageIndex) {
                    it.copy(resolvedUrl = url, headers = headers, isResolving = false, errorMessage = null)
                }?.let(onItemsUpdated)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                window.updatePage(chapterPath, pageIndex) {
                    it.copy(isResolving = false, errorMessage = e.message ?: "图片解析失败")
                }?.let(onItemsUpdated)
            }
        }
    }

    fun updatePage(
        chapterPath: String,
        pageIndex: Int,
        transform: (ReaderPageItem) -> ReaderPageItem,
    ): List<WebtoonStreamItem>? = window.updatePage(chapterPath, pageIndex, transform)

    fun resolvePosition(flatIndex: Int): WebtoonPosition? = window.resolvePosition(flatIndex)

    fun findFlatIndex(chapterIndex: Int, pageIndex: Int): Int = window.findFlatIndex(chapterIndex, pageIndex)

    fun pagesForChapter(chapterIndex: Int): List<ReaderPageItem> = window.pagesForChapter(chapterIndex)

    fun cancelAll() {
        prevLoadJob?.cancel()
        nextLoadJob?.cancel()
        prevLoadJob = null
        nextLoadJob = null
        isLoadingPrev = false
        isLoadingNext = false
        onLoadingFlagsChanged(false, false)
    }
}
