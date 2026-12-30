package com.purecomic.reader.download

import com.purecomic.core.domain.model.PageImage
import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ChapterDownloadMeta(
    val taskId: String,
    val workId: String,
    val workTitle: String = "",
    val sourceId: String,
    val comicId: String,
    val chapterPath: String,
    val chapterTitle: String = "",
    val pageUrls: List<String> = emptyList(),
    val totalPages: Int = 0,
    val updatedAt: Long = 0L,
)

/**
 * Manages private offline chapter storage under `filesDir/downloads/<workId>/<chapterHash>/`.
 * Writes `.nomedia` and stores pages with hidden `.img` extension so system galleries never index them.
 */
class DownloadStorage(
    val rootDir: File,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun taskIdFor(workId: String, chapterPath: String): String =
        sha256Short("$workId|$chapterPath")

    fun workDir(workId: String): File = File(rootDir, safeSegment(workId))

    fun chapterDir(workId: String, chapterPath: String): File =
        File(workDir(workId), sha256Short(chapterPath))

    fun pageFile(dir: File, pageIndex: Int): File =
        File(dir, String.format("%04d.img", pageIndex))

    fun ensureNoMedia(dir: File) {
        if (!dir.exists()) dir.mkdirs()
        val noMedia = File(dir, ".nomedia")
        if (!noMedia.exists()) {
            runCatching { noMedia.createNewFile() }
        }
    }

    fun prepareChapterDir(workId: String, chapterPath: String): File {
        ensureNoMedia(rootDir)
        val dir = chapterDir(workId, chapterPath)
        ensureNoMedia(dir)
        return dir
    }

    fun writeManifest(dir: File, meta: ChapterDownloadMeta) {
        ensureNoMedia(dir)
        val file = File(dir, MANIFEST_NAME)
        val tmp = File(dir, "$MANIFEST_NAME.tmp")
        tmp.writeText(json.encodeToString(meta), Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(json.encodeToString(meta), Charsets.UTF_8)
            tmp.delete()
        }
    }

    fun readManifest(dir: File): ChapterDownloadMeta? {
        val file = File(dir, MANIFEST_NAME)
        if (!file.exists()) return null
        return runCatching {
            json.decodeFromString<ChapterDownloadMeta>(file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    fun getOfflineChapterPages(workId: String, chapterPath: String): List<PageImage>? {
        val dir = chapterDir(workId, chapterPath)
        if (!dir.isDirectory) return null
        val meta = readManifest(dir) ?: return null
        if (meta.totalPages <= 0) return null
        val pages = ArrayList<PageImage>(meta.totalPages)
        for (i in 0 until meta.totalPages) {
            val file = pageFile(dir, i)
            if (!file.exists() || file.length() <= 0L) return null
            pages.add(PageImage(index = i, url = file.toURI().toString()))
        }
        return pages
    }

    fun deleteChapterDir(path: String) {
        if (path.isBlank()) return
        val dir = File(path)
        if (dir.exists()) dir.deleteRecursively()
    }

    fun deleteWorkDir(workId: String) {
        val dir = workDir(workId)
        if (dir.exists()) dir.deleteRecursively()
    }

    fun deleteAll() {
        if (rootDir.exists()) rootDir.deleteRecursively()
        ensureNoMedia(rootDir)
    }

    fun calculateTotalSizeBytes(): Long {
        if (!rootDir.exists()) return 0L
        return rootDir.walkTopDown()
            .filter { it.isFile }
            .sumOf { it.length() }
    }

    private fun safeSegment(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(64).ifBlank { "work" }

    private fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val MANIFEST_NAME = "manifest.json"
    }
}
