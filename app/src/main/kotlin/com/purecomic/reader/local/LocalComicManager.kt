package com.purecomic.reader.local

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.purecomic.core.domain.model.SourceBinding
import com.purecomic.core.domain.model.Work
import com.purecomic.core.domain.repository.SourceBindingRepository
import com.purecomic.core.domain.repository.WorkRepository
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class LocalImportResult(
    val workId: String,
    val comicId: String,
    val title: String,
    val chapterCount: Int,
)

/**
 * Coordinates importing ZIP/CBZ archives and SAF directory trees into private local storage
 * and persisting corresponding Room `Work` + `SourceBinding` records.
 */
class LocalComicManager(
    private val context: Context,
    private val localComicSource: LocalComicSource,
    private val workRepository: WorkRepository,
    private val bindingRepository: SourceBindingRepository,
) {
    init {
        LocalArchiveExtractor.ensureNoMedia(localComicSource.rootDir)
    }

    suspend fun importArchiveFromUri(uri: Uri): LocalImportResult = withContext(Dispatchers.IO) {
        val displayName = queryDisplayName(uri) ?: "本地漫画.zip"
        val title = stripArchiveExtension(displayName)
        val inputStream = context.contentResolver.openInputStream(uri)
            ?: error("无法打开所选压缩包")
        importArchiveStream(inputStream, title)
    }

    suspend fun importArchiveFromFile(file: File, originalFileName: String): LocalImportResult =
        withContext(Dispatchers.IO) {
            val title = stripArchiveExtension(originalFileName.ifBlank { file.name })
            file.inputStream().use { input ->
                importArchiveStream(input, title)
            }
        }

    suspend fun importFolderFromTreeUri(treeUri: Uri): LocalImportResult = withContext(Dispatchers.IO) {
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val title = docId.substringAfterLast('/').substringAfterLast(':').ifBlank { "本地文件夹漫画" }
        val comicId = UUID.randomUUID().toString().replace("-", "").take(16)
        val targetDir = localComicSource.comicDir(comicId)
        try {
            LocalArchiveExtractor.ensureNoMedia(targetDir)
            copyDocumentTree(treeUri, docId, targetDir)
            finalizeImport(comicId, targetDir, title)
        } catch (e: Exception) {
            targetDir.deleteRecursively()
            throw e
        }
    }

    private suspend fun importArchiveStream(input: java.io.InputStream, title: String): LocalImportResult {
        val comicId = UUID.randomUUID().toString().replace("-", "").take(16)
        val targetDir = localComicSource.comicDir(comicId)
        return try {
            LocalArchiveExtractor.extractZipSafely(input, targetDir)
            finalizeImport(comicId, targetDir, title)
        } catch (e: Exception) {
            targetDir.deleteRecursively()
            throw e
        }
    }

    private suspend fun finalizeImport(comicId: String, targetDir: File, title: String): LocalImportResult {
        val extracted = LocalArchiveExtractor.scanComicDirectory(targetDir, title)
        val meta = LocalComicMeta(
            comicId = comicId,
            title = extracted.title,
            coverFile = extracted.coverFile,
            chapters = extracted.chapters,
            importedAt = System.currentTimeMillis(),
        )
        localComicSource.writeMeta(meta)

        val workId = "local_$comicId"
        val coverUri = meta.coverFile.takeIf { it.isNotBlank() }
            ?.let { File(targetDir, it).toURI().toString() }
            .orEmpty()
        workRepository.upsert(
            Work(
                workId = workId,
                title = meta.title,
                author = "本地导入",
                coverUrl = coverUri,
                isFavorite = true,
                createdAt = meta.importedAt,
            ),
        )
        bindingRepository.upsert(
            SourceBinding(
                bindingId = "binding_$workId",
                workId = workId,
                sourceId = LocalComicSource.SOURCE_ID,
                remoteComicId = comicId,
                isActive = true,
                lastChapterTitle = meta.chapters.lastOrNull()?.title.orEmpty(),
                updatedAt = meta.importedAt,
            ),
        )
        return LocalImportResult(
            workId = workId,
            comicId = comicId,
            title = meta.title,
            chapterCount = meta.chapters.size,
        )
    }

    private fun copyDocumentTree(treeUri: Uri, parentDocId: String, destDir: File) {
        if (!destDir.exists()) destDir.mkdirs()
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val childId = cursor.getString(0) ?: continue
                val childName = cursor.getString(1)?.replace(Regex("[/\\\\]"), "_") ?: continue
                val mime = cursor.getString(2).orEmpty()
                if (childName.startsWith(".") || childName == "__MACOSX") continue
                val childDest = File(destDir, childName)
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    copyDocumentTree(treeUri, childId, childDest)
                } else {
                    val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                    if (LocalArchiveExtractor.isSupportedImage(File(childName))) {
                        context.contentResolver.openInputStream(fileUri)?.use { input ->
                            childDest.outputStream().use { out -> input.copyTo(out) }
                        }
                    }
                }
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }

    private fun stripArchiveExtension(name: String): String =
        name.replace(Regex("\\.(zip|cbz)$", RegexOption.IGNORE_CASE), "").trim()
}
