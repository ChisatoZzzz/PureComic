package com.purecomic.reader.local

import com.purecomic.core.domain.util.NaturalOrderComparator
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream
import kotlinx.serialization.Serializable

@Serializable
data class LocalChapterMeta(
    val path: String,
    val title: String,
    val pageFiles: List<String>,
)

@Serializable
data class LocalComicMeta(
    val comicId: String,
    val title: String,
    val coverFile: String = "",
    val chapters: List<LocalChapterMeta>,
    val importedAt: Long = 0L,
)

data class ExtractedLocalComic(
    val title: String,
    val coverFile: String,
    val chapters: List<LocalChapterMeta>,
)

/**
 * Extracts ZIP/CBZ archives with strict Zip Slip path traversal protection
 * and indexes flat or subfolder-grouped comic directories using natural sort order.
 */
object LocalArchiveExtractor {
    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "avif")

    fun extractZipSafely(inputStream: InputStream, targetDir: File) {
        if (!targetDir.exists()) targetDir.mkdirs()
        ensureNoMedia(targetDir)
        val canonicalRoot = targetDir.canonicalFile
        val rootPrefix = canonicalRoot.path + File.separator

        ZipInputStream(inputStream).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val rawName = entry.name
                if (shouldIgnoreEntry(rawName)) {
                    zis.closeEntry()
                    continue
                }
                val outFile = File(canonicalRoot, rawName).canonicalFile
                if (outFile.path != canonicalRoot.path && !outFile.path.startsWith(rootPrefix)) {
                    throw SecurityException("Zip Slip blocked: $rawName")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    outFile.outputStream().use { out ->
                        zis.copyTo(out)
                    }
                }
                zis.closeEntry()
            }
        }
    }

    fun scanComicDirectory(rootDir: File, defaultTitle: String): ExtractedLocalComic {
        ensureNoMedia(rootDir)
        val contentRoot = unwrapSingleTopDirectory(rootDir)
        val allImages = contentRoot.walkTopDown()
            .filter { it.isFile && isSupportedImage(it) && !isJunkPath(it, contentRoot) }
            .toList()

        if (allImages.isEmpty()) {
            throw IllegalArgumentException("未在导入内容中找到支持的图片文件")
        }

        val grouped = allImages.groupBy { file ->
            file.parentFile?.relativeToOrNull(contentRoot)?.path.orEmpty().replace('\\', '/')
        }

        val sortedGroupKeys = grouped.keys.sortedWith(NaturalOrderComparator)
        val chapters = sortedGroupKeys.mapIndexed { idx, relDir ->
            val files = grouped.getValue(relDir)
                .map { it.relativeTo(rootDir).path.replace('\\', '/') }
                .sortedWith(NaturalOrderComparator)
            val title = when {
                relDir.isNotBlank() -> relDir.substringAfterLast('/')
                sortedGroupKeys.size == 1 -> "第 1 话"
                else -> "第 ${idx + 1} 话"
            }
            val path = relDir.ifBlank { "__root__" }
            LocalChapterMeta(path = path, title = title, pageFiles = files)
        }

        val coverFile = chapters.firstOrNull()?.pageFiles?.firstOrNull().orEmpty()
        return ExtractedLocalComic(
            title = defaultTitle.ifBlank { contentRoot.name.ifBlank { "本地漫画" } },
            coverFile = coverFile,
            chapters = chapters,
        )
    }

    fun ensureNoMedia(dir: File) {
        if (!dir.exists()) dir.mkdirs()
        val noMedia = File(dir, ".nomedia")
        if (!noMedia.exists()) runCatching { noMedia.createNewFile() }
    }

    fun isSupportedImage(file: File): Boolean =
        file.extension.lowercase() in IMAGE_EXTENSIONS

    private fun unwrapSingleTopDirectory(rootDir: File): File {
        var current = rootDir
        while (true) {
            val children = current.listFiles().orEmpty()
                .filterNot { it.name == ".nomedia" || it.name == LocalComicSource.META_FILE_NAME || it.name.startsWith("._") || it.name == ".DS_Store" || it.name == "__MACOSX" }
            if (children.size == 1 && children[0].isDirectory) {
                current = children[0]
            } else {
                return current
            }
        }
    }

    private fun shouldIgnoreEntry(name: String): Boolean {
        val normalized = name.replace('\\', '/')
        if (normalized.contains("__MACOSX/")) return true
        val base = normalized.substringAfterLast('/')
        return base == ".DS_Store" || base.startsWith("._")
    }

    private fun isJunkPath(file: File, root: File): Boolean {
        val rel = file.relativeToOrNull(root)?.path?.replace('\\', '/') ?: return false
        return rel.startsWith("__MACOSX/") || rel.contains("/__MACOSX/") ||
            file.name == ".DS_Store" || file.name.startsWith("._")
    }
}
