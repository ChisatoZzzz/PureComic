package com.purecomic.reader.local

import com.purecomic.core.domain.model.CategoryTab
import com.purecomic.core.domain.model.Chapter
import com.purecomic.core.domain.model.ComicDetail
import com.purecomic.core.domain.model.ComicSource
import com.purecomic.core.domain.model.ComicSummary
import com.purecomic.core.domain.model.EngineType
import com.purecomic.core.domain.model.PageImage
import com.purecomic.core.domain.model.PagedResult
import com.purecomic.core.domain.model.SourceCapabilities
import java.io.File
import kotlinx.serialization.json.Json

/**
 * Unified `ComicSource` adapter (`EngineType.LOCAL`) backed by `filesDir/local_comics/<comicId>/`.
 * Opens seamlessly inside the Phase 4 reader with zero changes to reader UI.
 */
class LocalComicSource(
    val rootDir: File,
) : ComicSource {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override val id: String = SOURCE_ID
    override val name: String = "本地漫画"
    override val engineType: EngineType = EngineType.LOCAL
    override val capabilities: SourceCapabilities = SourceCapabilities()

    override suspend fun getCategories(): List<CategoryTab> = emptyList()

    override suspend fun getCategoryComics(categoryUrl: String, page: Int): PagedResult<ComicSummary> =
        PagedResult(items = emptyList(), page = page, hasNextPage = false)

    override suspend fun search(query: String, page: Int): PagedResult<ComicSummary> {
        if (page > 1 || !rootDir.isDirectory) return PagedResult(emptyList(), page, false)
        val q = query.trim().lowercase()
        val items = rootDir.listFiles().orEmpty()
            .filter { it.isDirectory }
            .mapNotNull { dir -> readMeta(dir) }
            .filter { meta -> q.isEmpty() || meta.title.lowercase().contains(q) }
            .map { meta ->
                val comicDir = File(rootDir, meta.comicId)
                val coverUri = meta.coverFile.takeIf { it.isNotBlank() }?.let { File(comicDir, it).toURI().toString() }.orEmpty()
                ComicSummary(
                    id = meta.comicId,
                    sourceId = id,
                    title = meta.title,
                    coverUrl = coverUri,
                    author = "本地导入",
                    latestUpdate = "${meta.chapters.size} 章",
                )
            }
        return PagedResult(items = items, page = page, hasNextPage = false)
    }

    override suspend fun getDetail(comicId: String): ComicDetail {
        val dir = comicDir(comicId)
        val meta = readMeta(dir) ?: error("本地漫画不存在：$comicId")
        val coverUri = meta.coverFile.takeIf { it.isNotBlank() }?.let { File(dir, it).toURI().toString() }.orEmpty()
        return ComicDetail(
            id = meta.comicId,
            sourceId = id,
            title = meta.title,
            coverUrl = coverUri,
            author = "本地导入",
            status = "本地",
            intro = "已安全导入到本地私有存储（共 ${meta.chapters.size} 章）",
            chapters = meta.chapters.mapIndexed { idx, ch ->
                Chapter(
                    id = ch.path,
                    title = ch.title,
                    path = ch.path,
                    orderIndex = idx,
                )
            },
        )
    }

    override suspend fun getChapterImages(comicId: String, chapterPath: String): List<PageImage> {
        val dir = comicDir(comicId)
        val meta = readMeta(dir) ?: error("本地漫画不存在：$comicId")
        val chapter = meta.chapters.firstOrNull { it.path == chapterPath }
            ?: error("本地章节不存在：$chapterPath")
        return chapter.pageFiles.mapIndexed { idx, rel ->
            PageImage(
                index = idx,
                url = File(dir, rel).toURI().toString(),
            )
        }
    }

    override suspend fun getImageHeaders(imageUrl: String): Map<String, String> = emptyMap()

    fun comicDir(comicId: String): File = File(rootDir, comicId)

    fun writeMeta(meta: LocalComicMeta) {
        val dir = comicDir(meta.comicId)
        LocalArchiveExtractor.ensureNoMedia(dir)
        File(dir, META_FILE_NAME).writeText(json.encodeToString(meta), Charsets.UTF_8)
    }

    fun readMeta(dir: File): LocalComicMeta? {
        val metaFile = File(dir, META_FILE_NAME)
        if (metaFile.exists()) {
            val parsed = runCatching {
                json.decodeFromString<LocalComicMeta>(metaFile.readText(Charsets.UTF_8))
            }.getOrNull()
            if (parsed != null) return parsed
        }
        if (!dir.isDirectory) return null
        return runCatching {
            val extracted = LocalArchiveExtractor.scanComicDirectory(dir, dir.name)
            LocalComicMeta(
                comicId = dir.name,
                title = extracted.title,
                coverFile = extracted.coverFile,
                chapters = extracted.chapters,
                importedAt = dir.lastModified(),
            )
        }.getOrNull()
    }

    companion object {
        const val SOURCE_ID = "local_comics"
        const val META_FILE_NAME = "comic_meta.json"
    }
}
