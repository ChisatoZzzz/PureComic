package com.purecomic.reader.download

import android.content.Context
import com.purecomic.core.domain.model.Chapter
import com.purecomic.core.domain.model.ComicSource
import com.purecomic.core.domain.model.PageImage
import com.purecomic.core.domain.repository.DownloadRepository
import com.purecomic.core.domain.repository.PreferencesRepository
import com.purecomic.feature.reader.engine.ReaderOfflineChapterProvider
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

/**
 * Application-scoped download coordinator backed by Room `download_task`,
 * without requiring any `FOREGROUND_SERVICE` permission.
 */
class DownloadManager(
    context: Context,
    private val downloadRepository: DownloadRepository,
    private val preferencesRepository: PreferencesRepository,
    private val sourceProvider: (String) -> ComicSource?,
    okHttpClient: OkHttpClient,
) : ReaderOfflineChapterProvider {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val storage = DownloadStorage(File(context.applicationContext.filesDir, "downloads"))
    private val connectivity = NetworkConnectivityChecker(context.applicationContext)
    private val notifier = DownloadNotifier(context.applicationContext)
    private val pageFetcher = AndroidDownloadPageFetcher(okHttpClient)

    private val engine = DownloadQueueEngine(
        scope = appScope,
        downloadRepository = downloadRepository,
        sourceProvider = sourceProvider,
        pageDownloader = { url, headers, dest -> pageFetcher.download(url, headers, dest) },
        storage = storage,
        isWifiAllowed = {
            val prefs = preferencesRepository.preferences.first()
            !prefs.wifiOnlyDownload || connectivity.isOnWifi()
        },
        getConcurrency = {
            preferencesRepository.preferences.first().downloadConcurrency
        },
        onNotify = notifier::notify,
    )

    init {
        storage.ensureNoMedia(storage.rootDir)
        appScope.launch { engine.pumpQueue() }
    }

    override suspend fun getOfflineChapterImages(workId: String, chapterPath: String): List<PageImage>? =
        storage.getOfflineChapterPages(workId, chapterPath)

    suspend fun enqueueChapters(
        workId: String,
        workTitle: String,
        sourceId: String,
        comicId: String,
        chapters: List<Chapter>,
    ): List<String> = engine.enqueueChapters(workId, workTitle, sourceId, comicId, chapters)

    suspend fun pauseTask(taskId: String) = engine.pauseTask(taskId)

    suspend fun resumeTask(taskId: String) = engine.resumeTask(taskId)

    suspend fun retryFailedPages(taskId: String) = engine.retryFailedPages(taskId)

    suspend fun cancelAndDeleteTask(taskId: String) = engine.cancelAndDeleteTask(taskId)

    suspend fun deleteWorkDownloads(workId: String) = engine.deleteWorkDownloads(workId)

    suspend fun deleteAllDownloads() {
        engine.deleteAllDownloads()
        val all = downloadRepository.observeAll().first()
        all.forEach { downloadRepository.delete(it.taskId) }
    }

    fun calculateTotalSizeBytes(): Long = storage.calculateTotalSizeBytes()

    fun readManifest(localDirPath: String): ChapterDownloadMeta? {
        if (localDirPath.isBlank()) return null
        return storage.readManifest(File(localDirPath))
    }
}
