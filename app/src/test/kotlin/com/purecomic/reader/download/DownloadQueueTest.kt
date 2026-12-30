package com.purecomic.reader.download

import com.purecomic.core.domain.model.CategoryTab
import com.purecomic.core.domain.model.Chapter
import com.purecomic.core.domain.model.ComicDetail
import com.purecomic.core.domain.model.ComicSource
import com.purecomic.core.domain.model.ComicSummary
import com.purecomic.core.domain.model.DownloadStatus
import com.purecomic.core.domain.model.DownloadTask
import com.purecomic.core.domain.model.EngineType
import com.purecomic.core.domain.model.PageImage
import com.purecomic.core.domain.model.PagedResult
import com.purecomic.core.domain.model.SourceCapabilities
import com.purecomic.core.domain.repository.DownloadRepository
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DownloadQueueTest {
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("purecomic_dl_test").toFile()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun singlePageFailureSkipsAndRecordsFailedPagesThenRetryOnlyDownloadsFailedPage() = runTest {
        val repo = FakeDownloadRepo()
        val storage = DownloadStorage(tempDir)
        val failMiddlePage = AtomicBoolean(true)
        val downloadedUrls = mutableListOf<String>()

        val source = object : ComicSource {
            override val id = "s1"
            override val name = "Mock"
            override val engineType = EngineType.ZSCOMIC
            override val capabilities = SourceCapabilities()
            override suspend fun getCategories() = emptyList<CategoryTab>()
            override suspend fun getCategoryComics(categoryUrl: String, page: Int) = PagedResult<ComicSummary>(emptyList(), page, false)
            override suspend fun search(query: String, page: Int) = PagedResult<ComicSummary>(emptyList(), page, false)
            override suspend fun getDetail(comicId: String) = ComicDetail(comicId, id, "Title", "")
            override suspend fun getChapterImages(comicId: String, chapterPath: String) = listOf(
                PageImage(0, "https://img/0.jpg"),
                PageImage(1, "https://img/1.jpg"),
                PageImage(2, "https://img/2.jpg"),
            )
            override suspend fun getImageHeaders(imageUrl: String) = emptyMap<String, String>()
        }

        val engine = DownloadQueueEngine(
            scope = backgroundScope,
            downloadRepository = repo,
            sourceProvider = { source },
            pageDownloader = { url, _, dest ->
                downloadedUrls.add(url)
                if (url.endsWith("/1.jpg") && failMiddlePage.get()) {
                    throw IOException("simulated timeout")
                }
                dest.writeBytes(byteArrayOf(1, 2, 3, 4))
            },
            storage = storage,
            isWifiAllowed = { true },
            getConcurrency = { 2 },
        )

        val ids = engine.enqueueChapters("w1", "Comic", "s1", "c1", listOf(Chapter("ch1", "第1话", "/ch1", 0)))
        runCurrent()

        val taskId = ids.single()
        val afterFirst = repo.getById(taskId)
        assertNotNull(afterFirst)
        assertEquals(DownloadStatus.PARTIAL_FAILED, afterFirst!!.status)
        assertEquals(2, afterFirst.downloadedPages)
        assertEquals(3, afterFirst.totalPages)
        assertEquals(listOf(1), afterFirst.failedPages)
        assertEquals(listOf("https://img/0.jpg", "https://img/1.jpg", "https://img/2.jpg"), downloadedUrls)
        assertTrue(File(tempDir, ".nomedia").exists())

        // Retry failed pages only: page 1 succeeds, pages 0 and 2 must NOT be downloaded again.
        downloadedUrls.clear()
        failMiddlePage.set(false)
        engine.retryFailedPages(taskId)
        runCurrent()

        val afterRetry = repo.getById(taskId)
        assertNotNull(afterRetry)
        assertEquals(DownloadStatus.COMPLETED, afterRetry!!.status)
        assertEquals(3, afterRetry.downloadedPages)
        assertEquals(emptyList<Int>(), afterRetry.failedPages)
        assertEquals(listOf("https://img/1.jpg"), downloadedUrls)
        assertEquals(3, storage.getOfflineChapterPages("w1", "/ch1")?.size)
    }

    private class FakeDownloadRepo : DownloadRepository {
        private val flow = MutableStateFlow<Map<String, DownloadTask>>(emptyMap())

        override fun observeAll(): Flow<List<DownloadTask>> = flow.map { it.values.toList() }
        override fun observeByWorkId(workId: String): Flow<List<DownloadTask>> =
            flow.map { map -> map.values.filter { it.workId == workId } }
        override suspend fun getById(taskId: String): DownloadTask? = flow.value[taskId]
        override suspend fun upsert(task: DownloadTask) {
            flow.value = flow.value + (task.taskId to task)
        }
        override suspend fun updateStatus(taskId: String, status: DownloadStatus) {
            val cur = flow.value[taskId] ?: return
            flow.value = flow.value + (taskId to cur.copy(status = status))
        }
        override suspend fun delete(taskId: String) {
            flow.value = flow.value - taskId
        }
        override suspend fun deleteByWorkId(workId: String) {
            flow.value = flow.value.filterValues { it.workId != workId }
        }
    }
}
