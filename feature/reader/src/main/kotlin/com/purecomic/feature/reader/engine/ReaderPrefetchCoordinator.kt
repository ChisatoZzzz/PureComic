package com.purecomic.feature.reader.engine

import com.purecomic.core.domain.model.Chapter
import com.purecomic.core.domain.model.PageImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Thread-safe coordinator for the bounded chapter LRU cache, silent adjacent-chapter prefetch
 * (including previous-chapter tail-3 image warm-up), paged sliding-window (`-1..+3`), and
 * cross-chapter flat webtoon stream prefetch (`-2..+5`).
 *
 * Applies a short trailing debounce (`70ms` default) and caps active concurrent prefetches at `3`
 * to keep fast scrolling smooth while preventing OOM or request storms.
 */
internal class ReaderPrefetchCoordinator(
    private val scope: CoroutineScope,
    private val sourceId: String,
    private val comicId: String,
    private val sourceProvider: ReaderSourceProvider,
    private val prefetcher: ReaderImagePrefetcher,
    private val runWithCf: suspend (suspend () -> Any?) -> Any?,
    private val getPages: () -> List<ReaderPageItem>,
    private val updatePage: (Int, (ReaderPageItem) -> ReaderPageItem) -> Unit,
    private val prefetchDebounceMs: Long = DEFAULT_PREFETCH_DEBOUNCE_MS,
    maxConcurrentPrefetches: Int = DEFAULT_MAX_CONCURRENT_PREFETCHES,
) {
    private val lock = Any()
    private val prefetchSemaphore = Semaphore(permits = maxConcurrentPrefetches.coerceAtLeast(1))

    private val chapterCache = object : LinkedHashMap<String, List<PageImage>>(MAX_CACHED_CHAPTERS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<PageImage>>?): Boolean =
            size > MAX_CACHED_CHAPTERS
    }
    private val prefetchJobs = HashMap<String, Job>()
    private val prefetchedUrls = HashMap<String, String>()
    private val chapterPrefetching = HashSet<String>()
    private val warmedPrevChapters = HashSet<String>()
    private var windowDebounceJob: Job? = null
    @Volatile private var webtoonTargetWidthPx: Int? = null

    fun setWebtoonTargetWidthPx(widthPx: Int?) {
        webtoonTargetWidthPx = widthPx?.takeIf { it > 0 }
    }

    fun getCachedChapter(path: String): List<PageImage>? = synchronized(lock) { chapterCache[path] }

    fun putCachedChapter(path: String, images: List<PageImage>) {
        synchronized(lock) { chapterCache[path] = images }
    }

    fun removeCachedChapter(path: String) {
        synchronized(lock) {
            chapterCache.remove(path)
            warmedPrevChapters.remove(path)
        }
    }

    fun scheduleSlidingWindow(currentIndex: Int) {
        val total = getPages().size
        if (total == 0) return
        val clamped = currentIndex.coerceIn(0, total - 1)
        val keepKeys = ((clamped - 1).coerceAtLeast(0)..(clamped + 3).coerceAtMost(total - 1))
            .mapTo(HashSet()) { pagedKey(it) }

        pruneOutsideKeys(keepKeys)

        // Prioritize active page immediately without waiting for debounce.
        resolveAndPrefetchPage(clamped, forceRetry = false)

        val trailing = (1..3).map { clamped + it }.filter { it < total }
        if (trailing.isEmpty()) return
        val newDebounce = scope.launch {
            if (prefetchDebounceMs > 0L) delay(prefetchDebounceMs)
            trailing.forEach { idx -> resolveAndPrefetchPage(idx, forceRetry = false) }
        }
        synchronized(lock) {
            windowDebounceJob = newDebounce
        }
    }

    fun scheduleWebtoonStreamWindow(
        webtoonItems: List<WebtoonStreamItem>,
        activeFlatIndex: Int,
        updateStreamPage: (chapterPath: String, pageIndex: Int, (ReaderPageItem) -> ReaderPageItem) -> Unit,
    ) {
        if (webtoonItems.isEmpty()) return
        val pageEntries = ArrayList<Pair<Int, WebtoonStreamItem.PageItem>>(webtoonItems.size)
        for (idx in webtoonItems.indices) {
            val item = webtoonItems[idx]
            if (item is WebtoonStreamItem.PageItem) {
                pageEntries.add(idx to item)
            }
        }
        if (pageEntries.isEmpty()) return

        val clampedFlat = activeFlatIndex.coerceIn(0, webtoonItems.lastIndex)
        val activeOrdinal = pageEntries.indexOfFirst { it.first >= clampedFlat }
            .takeIf { it >= 0 }
            ?: pageEntries.lastIndex

        val minOrd = (activeOrdinal - WEBTOON_BACKWARD_PREFETCH_COUNT).coerceAtLeast(0)
        val maxOrd = (activeOrdinal + WEBTOON_FORWARD_PREFETCH_COUNT).coerceAtMost(pageEntries.lastIndex)
        val keepKeys = HashSet<String>(maxOrd - minOrd + 1)
        for (ord in minOrd..maxOrd) {
            val pageItem = pageEntries[ord].second
            keepKeys.add(streamKey(pageItem.chapterPath, pageItem.pageIndex))
        }

        pruneOutsideKeys(keepKeys)

        val activeItem = pageEntries[activeOrdinal].second
        resolveAndPrefetchStreamPage(activeItem, forceRetry = false, updateStreamPage = updateStreamPage)

        val trailing = ArrayList<WebtoonStreamItem.PageItem>(WEBTOON_FORWARD_PREFETCH_COUNT + WEBTOON_BACKWARD_PREFETCH_COUNT)
        for (step in 1..WEBTOON_FORWARD_PREFETCH_COUNT) {
            val ord = activeOrdinal + step
            if (ord <= maxOrd) trailing.add(pageEntries[ord].second)
        }
        for (step in 1..WEBTOON_BACKWARD_PREFETCH_COUNT) {
            val ord = activeOrdinal - step
            if (ord >= minOrd) trailing.add(pageEntries[ord].second)
        }
        if (trailing.isEmpty()) return

        val newDebounce = scope.launch {
            if (prefetchDebounceMs > 0L) delay(prefetchDebounceMs)
            trailing.forEach { target ->
                resolveAndPrefetchStreamPage(target, forceRetry = false, updateStreamPage = updateStreamPage)
            }
        }
        synchronized(lock) {
            windowDebounceJob = newDebounce
        }
    }

    private fun pruneOutsideKeys(keepKeys: Set<String>) {
        val toCancelJobs = mutableListOf<Job>()
        val toCancelUrls = mutableListOf<String>()
        val oldDebounce: Job?
        synchronized(lock) {
            oldDebounce = windowDebounceJob
            windowDebounceJob = null
            val iterator = prefetchJobs.entries.iterator()
            while (iterator.hasNext()) {
                val (key, job) = iterator.next()
                if (key !in keepKeys) {
                    toCancelJobs.add(job)
                    iterator.remove()
                    prefetchedUrls.remove(key)?.let(toCancelUrls::add)
                }
            }
        }
        oldDebounce?.cancel()
        toCancelJobs.forEach { it.cancel() }
        toCancelUrls.forEach(prefetcher::cancel)
    }

    fun resolveAndPrefetchPage(pageIndex: Int, forceRetry: Boolean) {
        val item = getPages().getOrNull(pageIndex) ?: return
        launchPagePrefetch(
            key = pagedKey(pageIndex),
            item = item,
            forceRetry = forceRetry,
            targetWidthPx = null,
            updateItem = { transform -> updatePage(pageIndex, transform) },
        )
    }

    private fun resolveAndPrefetchStreamPage(
        streamItem: WebtoonStreamItem.PageItem,
        forceRetry: Boolean,
        updateStreamPage: (chapterPath: String, pageIndex: Int, (ReaderPageItem) -> ReaderPageItem) -> Unit,
    ) {
        launchPagePrefetch(
            key = streamKey(streamItem.chapterPath, streamItem.pageIndex),
            item = streamItem.page,
            forceRetry = forceRetry,
            targetWidthPx = webtoonTargetWidthPx,
            updateItem = { transform -> updateStreamPage(streamItem.chapterPath, streamItem.pageIndex, transform) },
        )
    }

    private fun launchPagePrefetch(
        key: String,
        item: ReaderPageItem,
        forceRetry: Boolean,
        targetWidthPx: Int?,
        updateItem: ((ReaderPageItem) -> ReaderPageItem) -> Unit,
    ) {
        val previousJob: Job?
        synchronized(lock) {
            val active = prefetchJobs[key]
            if (!forceRetry && active?.isActive == true) return
            if (!forceRetry && item.resolvedUrl != null && prefetchedUrls[key] == item.resolvedUrl) return
            previousJob = prefetchJobs.remove(key)
        }
        previousJob?.cancel()

        val job = scope.launch {
            var resolvedUrl = item.resolvedUrl
            var headers = item.headers
            if (resolvedUrl == null || (forceRetry && item.isLazy)) {
                updateItem { it.copy(isResolving = true, errorMessage = null) }
                try {
                    val result = prefetchSemaphore.withPermit {
                        val source = sourceProvider.getSource(sourceId) ?: error("未找到图源")
                        val url = runWithCf { source.resolveLazyImage(item.rawUrl) } as String
                        val mergedHeaders = headers.ifEmpty { source.getImageHeaders(url) }
                        url to mergedHeaders
                    }
                    resolvedUrl = result.first
                    headers = result.second
                    updateItem {
                        it.copy(resolvedUrl = resolvedUrl, headers = headers, isResolving = false, errorMessage = null)
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    updateItem { it.copy(isResolving = false, errorMessage = e.message ?: "图片解析失败") }
                    return@launch
                }
            }
            val finalUrl = resolvedUrl ?: return@launch
            synchronized(lock) { prefetchedUrls[key] = finalUrl }
            prefetcher.prefetch(finalUrl, headers, targetWidthPx)
        }
        synchronized(lock) {
            prefetchJobs[key] = job
        }
    }

    fun maybePrefetchNextChapter(
        currentPageIndex: Int,
        totalPages: Int,
        nextChapter: Chapter?,
    ) {
        if (nextChapter == null || totalPages <= 0) return
        if (currentPageIndex < (totalPages - 3).coerceAtLeast(0)) return
        prefetchChapterSilently(nextChapter, warmTailCount = 0)
    }

    fun maybePrefetchPrevChapter(
        currentPageIndex: Int,
        prevChapter: Chapter?,
        warmTailImages: Boolean = false,
    ) {
        if (prevChapter == null) return
        if (!warmTailImages && currentPageIndex > 1) return
        val tailCount = if (warmTailImages) PREV_CHAPTER_TAIL_WARM_COUNT else 0
        prefetchChapterSilently(prevChapter, warmTailCount = tailCount)
    }

    private fun prefetchChapterSilently(chapter: Chapter, warmTailCount: Int) {
        val cachedImages: List<PageImage>?
        val needFetch: Boolean
        val needWarmTail: Boolean
        synchronized(lock) {
            cachedImages = chapterCache[chapter.path]
            needFetch = cachedImages == null && chapterPrefetching.add(chapter.path)
            needWarmTail = warmTailCount > 0 && warmedPrevChapters.add(chapter.path)
        }
        if (!needFetch && !needWarmTail) return

        scope.launch {
            try {
                val source = sourceProvider.getSource(sourceId) ?: return@launch
                val images = if (needFetch) {
                    val fetched = prefetchSemaphore.withPermit {
                        source.getChapterImages(comicId, chapter.path)
                    }
                    synchronized(lock) { chapterCache[chapter.path] = fetched }
                    fetched
                } else {
                    cachedImages ?: synchronized(lock) { chapterCache[chapter.path] }.orEmpty()
                }
                if (needWarmTail && images.isNotEmpty()) {
                    val widthPx = webtoonTargetWidthPx
                    images.takeLast(warmTailCount).forEach { img ->
                        if (!img.isLazy && img.url.isNotBlank()) {
                            prefetcher.prefetch(img.url, img.headers, widthPx)
                        } else if (img.isLazy && img.url.isNotBlank()) {
                            val resolved = prefetchSemaphore.withPermit {
                                val url = runWithCf { source.resolveLazyImage(img.url) } as String
                                val hdrs = img.headers.ifEmpty { source.getImageHeaders(url) }
                                url to hdrs
                            }
                            prefetcher.prefetch(resolved.first, resolved.second, widthPx)
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                if (needWarmTail) synchronized(lock) { warmedPrevChapters.remove(chapter.path) }
            } finally {
                if (needFetch) synchronized(lock) { chapterPrefetching.remove(chapter.path) }
            }
        }
    }

    fun cancelAllPagePrefetches() {
        val debounce: Job?
        val jobs: List<Job>
        synchronized(lock) {
            debounce = windowDebounceJob
            windowDebounceJob = null
            jobs = prefetchJobs.values.toList()
            prefetchJobs.clear()
            prefetchedUrls.clear()
        }
        debounce?.cancel()
        jobs.forEach { it.cancel() }
        prefetcher.cancelAll()
    }

    private fun pagedKey(pageIndex: Int): String = "page:$pageIndex"

    private fun streamKey(chapterPath: String, pageIndex: Int): String = "$chapterPath#$pageIndex"

    companion object {
        const val DEFAULT_PREFETCH_DEBOUNCE_MS = 70L
        const val DEFAULT_MAX_CONCURRENT_PREFETCHES = 3
        const val WEBTOON_FORWARD_PREFETCH_COUNT = 5
        const val WEBTOON_BACKWARD_PREFETCH_COUNT = 2
        const val PREV_CHAPTER_TAIL_WARM_COUNT = 3
        private const val MAX_CACHED_CHAPTERS = 8
    }
}
