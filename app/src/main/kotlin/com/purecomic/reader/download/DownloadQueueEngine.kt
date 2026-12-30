package com.purecomic.reader.download

import com.purecomic.core.domain.model.Chapter
import com.purecomic.core.domain.model.ComicSource
import com.purecomic.core.domain.model.DownloadStatus
import com.purecomic.core.domain.model.DownloadTask
import com.purecomic.core.domain.repository.DownloadRepository
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class DownloadNotifyEvent(
    val taskId: String,
    val title: String,
    val content: String,
    val current: Int = 0,
    val max: Int = 0,
    val finished: Boolean = false,
)

/**
 * Pure Kotlin coroutine queue for offline chapter downloads.
 * Supports configurable concurrency, Wi-Fi-only gating, single-page failure skip & continue,
 * retry-failed-pages only, pause/resume, cancel, and directory cleanup.
 */
class DownloadQueueEngine(
    private val scope: CoroutineScope,
    private val downloadRepository: DownloadRepository,
    private val sourceProvider: (String) -> ComicSource?,
    private val pageDownloader: suspend (url: String, headers: Map<String, String>, destFile: File) -> Unit,
    private val storage: DownloadStorage,
    private val isWifiAllowed: suspend () -> Boolean,
    private val getConcurrency: suspend () -> Int,
    private val onNotify: (DownloadNotifyEvent) -> Unit = {},
) {
    private val schedulerMutex = Mutex()
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val pendingQueue = ArrayDeque<String>()

    suspend fun enqueueChapters(
        workId: String,
        workTitle: String,
        sourceId: String,
        comicId: String,
        chapters: List<Chapter>,
    ): List<String> {
        val enqueuedIds = mutableListOf<String>()
        schedulerMutex.withLock {
            chapters.forEach { ch ->
                val taskId = storage.taskIdFor(workId, ch.path)
                val existing = downloadRepository.getById(taskId)
                if (existing?.status == DownloadStatus.COMPLETED) return@forEach
                val dir = storage.prepareChapterDir(workId, ch.path)
                val existingMeta = storage.readManifest(dir)
                storage.writeManifest(
                    dir,
                    ChapterDownloadMeta(
                        taskId = taskId,
                        workId = workId,
                        workTitle = workTitle,
                        sourceId = sourceId,
                        comicId = comicId,
                        chapterPath = ch.path,
                        chapterTitle = ch.title,
                        pageUrls = existingMeta?.pageUrls.orEmpty(),
                        totalPages = existingMeta?.totalPages ?: existing?.totalPages ?: 0,
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
                downloadRepository.upsert(
                    DownloadTask(
                        taskId = taskId,
                        workId = workId,
                        chapterId = ch.path,
                        status = DownloadStatus.PENDING,
                        downloadedPages = existing?.downloadedPages ?: 0,
                        totalPages = existing?.totalPages ?: 0,
                        failedPages = existing?.failedPages.orEmpty(),
                        localDirPath = dir.absolutePath,
                    ),
                )
                if (taskId !in pendingQueue && !activeJobs.containsKey(taskId)) {
                    pendingQueue.addLast(taskId)
                }
                enqueuedIds.add(taskId)
            }
        }
        pumpQueue()
        return enqueuedIds
    }

    suspend fun pauseTask(taskId: String) {
        val jobToCancel = schedulerMutex.withLock {
            pendingQueue.remove(taskId)
            activeJobs.remove(taskId)
        }
        jobToCancel?.cancel()
        downloadRepository.getById(taskId)?.let {
            if (it.status == DownloadStatus.PENDING || it.status == DownloadStatus.DOWNLOADING) {
                downloadRepository.updateStatus(taskId, DownloadStatus.PAUSED)
            }
        }
    }

    suspend fun resumeTask(taskId: String) {
        val task = downloadRepository.getById(taskId) ?: return
        if (task.status == DownloadStatus.COMPLETED) return
        schedulerMutex.withLock {
            downloadRepository.updateStatus(taskId, DownloadStatus.PENDING)
            if (taskId !in pendingQueue && !activeJobs.containsKey(taskId)) {
                pendingQueue.addLast(taskId)
            }
        }
        pumpQueue()
    }

    suspend fun retryFailedPages(taskId: String) {
        resumeTask(taskId)
    }

    suspend fun cancelAndDeleteTask(taskId: String) {
        val jobToCancel = schedulerMutex.withLock {
            pendingQueue.remove(taskId)
            activeJobs.remove(taskId)
        }
        jobToCancel?.cancel()
        val task = downloadRepository.getById(taskId)
        if (task != null) {
            storage.deleteChapterDir(task.localDirPath)
            downloadRepository.delete(taskId)
        }
        pumpQueue()
    }

    suspend fun deleteWorkDownloads(workId: String) {
        val jobsToCancel = schedulerMutex.withLock {
            val allToCancel = mutableListOf<Job>()
            activeJobs.entries.toList().forEach { (id, job) ->
                if (downloadRepository.getById(id)?.workId == workId) {
                    activeJobs.remove(id)
                    allToCancel.add(job)
                }
            }
            val toRemove = pendingQueue.filter { id -> downloadRepository.getById(id)?.workId == workId }
            toRemove.forEach { pendingQueue.remove(it) }
            allToCancel
        }
        jobsToCancel.forEach { it.cancel() }
        storage.deleteWorkDir(workId)
        downloadRepository.deleteByWorkId(workId)
        pumpQueue()
    }

    suspend fun deleteAllDownloads() {
        val jobsToCancel = schedulerMutex.withLock {
            pendingQueue.clear()
            val list = activeJobs.values.toList()
            activeJobs.clear()
            list
        }
        jobsToCancel.forEach { it.cancel() }
        storage.deleteAll()
    }

    suspend fun pumpQueue() {
        val limit = getConcurrency().coerceIn(1, 4)
        schedulerMutex.withLock {
            while (activeJobs.size < limit && pendingQueue.isNotEmpty()) {
                val nextId = pendingQueue.removeFirst()
                if (activeJobs.containsKey(nextId)) continue
                lateinit var job: Job
                job = scope.launch {
                    try {
                        runTask(nextId)
                    } finally {
                        schedulerMutex.withLock {
                            if (activeJobs[nextId] === job) {
                                activeJobs.remove(nextId)
                            }
                        }
                        pumpQueue()
                    }
                }
                activeJobs[nextId] = job
            }
        }
    }

    private suspend fun runTask(taskId: String) {
        val initialTask = downloadRepository.getById(taskId) ?: return
        val dir = initialTask.localDirPath.takeIf { it.isNotBlank() }?.let(::File)
            ?: storage.prepareChapterDir(initialTask.workId, initialTask.chapterId)
        val meta = storage.readManifest(dir)
        val title = meta?.let { "${it.workTitle} · ${it.chapterTitle}" } ?: initialTask.chapterId

        if (!isWifiAllowed()) {
            downloadRepository.updateStatus(taskId, DownloadStatus.PAUSED)
            onNotify(DownloadNotifyEvent(taskId, "下载已暂停（仅 Wi-Fi）", title, finished = true))
            return
        }

        if (meta == null) {
            downloadRepository.updateStatus(taskId, DownloadStatus.FAILED)
            return
        }
        val source = sourceProvider(meta.sourceId)
        if (source == null) {
            downloadRepository.updateStatus(taskId, DownloadStatus.FAILED)
            onNotify(DownloadNotifyEvent(taskId, "下载失败：图源未启用", title, finished = true))
            return
        }

        downloadRepository.upsert(initialTask.copy(status = DownloadStatus.DOWNLOADING))
        try {
            val urls: List<String> = if (meta.pageUrls.isNotEmpty()) {
                meta.pageUrls
            } else {
                val images = source.getChapterImages(meta.comicId, meta.chapterPath)
                images.map { img ->
                    if (img.isLazy) source.resolveLazyImage(img.url) else img.url
                }.also { resolved ->
                    storage.writeManifest(
                        dir,
                        meta.copy(
                            pageUrls = resolved,
                            totalPages = resolved.size,
                            updatedAt = System.currentTimeMillis(),
                        ),
                    )
                }
            }

            if (urls.isEmpty()) {
                downloadRepository.upsert(
                    initialTask.copy(status = DownloadStatus.FAILED, downloadedPages = 0, totalPages = 0),
                )
                return
            }

            val total = urls.size
            val failed = mutableListOf<Int>()
            var completedCount = 0

            val candidateIndices: List<Int> = if (
                initialTask.failedPages.isNotEmpty() &&
                initialTask.totalPages == total
            ) {
                // Retry mode: keep existing valid pages and only re-download failed indices.
                val retrySet = initialTask.failedPages.filter { it in 0 until total }.toSet()
                for (i in 0 until total) {
                    if (i !in retrySet && storage.pageFile(dir, i).let { it.exists() && it.length() > 0L }) {
                        completedCount++
                    }
                }
                retrySet.sorted()
            } else {
                (0 until total).toList()
            }

            for (index in candidateIndices) {
                val dest = storage.pageFile(dir, index)
                if (dest.exists() && dest.length() > 0L) {
                    completedCount++
                    continue
                }
                val url = urls[index]
                try {
                    val headers = runCatching { source.getImageHeaders(url) }.getOrDefault(emptyMap())
                    pageDownloader(url, headers, dest)
                    if (!dest.exists() || dest.length() <= 0L) {
                        error("Empty downloaded file")
                    }
                    completedCount++
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Exception) {
                    dest.delete()
                    failed.add(index)
                }
                downloadRepository.upsert(
                    DownloadTask(
                        taskId = taskId,
                        workId = meta.workId,
                        chapterId = meta.chapterPath,
                        status = DownloadStatus.DOWNLOADING,
                        downloadedPages = completedCount,
                        totalPages = total,
                        failedPages = failed.toList(),
                        localDirPath = dir.absolutePath,
                    ),
                )
                onNotify(DownloadNotifyEvent(taskId, "正在下载 $title", "$completedCount / $total", completedCount, total))
            }

            // Re-verify any pages skipped in retry mode that were missing on disk.
            val finalFailed = (0 until total).filter { i ->
                storage.pageFile(dir, i).let { !it.exists() || it.length() <= 0L }
            }
            val finalDownloaded = total - finalFailed.size
            val finalStatus = when {
                finalFailed.isEmpty() -> DownloadStatus.COMPLETED
                finalDownloaded > 0 -> DownloadStatus.PARTIAL_FAILED
                else -> DownloadStatus.FAILED
            }
            downloadRepository.upsert(
                DownloadTask(
                    taskId = taskId,
                    workId = meta.workId,
                    chapterId = meta.chapterPath,
                    status = finalStatus,
                    downloadedPages = finalDownloaded,
                    totalPages = total,
                    failedPages = finalFailed,
                    localDirPath = dir.absolutePath,
                ),
            )
            val statusLabel = when (finalStatus) {
                DownloadStatus.COMPLETED -> "下载完成：$title"
                DownloadStatus.PARTIAL_FAILED -> "部分失败（${finalFailed.size} 页）：$title"
                else -> "下载失败：$title"
            }
            onNotify(DownloadNotifyEvent(taskId, statusLabel, "$finalDownloaded / $total", finalDownloaded, total, finished = true))
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            downloadRepository.upsert(
                initialTask.copy(status = DownloadStatus.FAILED),
            )
            onNotify(DownloadNotifyEvent(taskId, "下载失败：$title", e.message ?: "未知错误", finished = true))
        }
    }
}
