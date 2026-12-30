package com.purecomic.feature.reader.engine

import com.purecomic.core.domain.error.CloudflareChallengeException
import com.purecomic.core.domain.model.ComicSource
import com.purecomic.core.domain.model.PageImage

/**
 * Decouples `:feature:reader` from `:app`'s runtime source registry.
 */
interface ReaderSourceProvider {
    fun getSource(sourceId: String): ComicSource?
}

/**
 * Decouples `:feature:reader` from offline download storage so completed chapters open without network.
 */
interface ReaderOfflineChapterProvider {
    suspend fun getOfflineChapterImages(workId: String, chapterPath: String): List<PageImage>?
}

/**
 * Decouples `:feature:reader` from `:app`'s global Cloudflare WebView dialog coordinator.
 */
interface ReaderCfHandler {
    suspend fun <T> runWithCfRetry(block: suspend () -> T): T
    suspend fun requestVerification(challenge: CloudflareChallengeException): Boolean
}

/**
 * Decouples `:feature:reader`'s sliding window prefetch logic from Android Coil `ImageLoader`.
 */
interface ReaderImagePrefetcher {
    fun prefetch(url: String, headers: Map<String, String>)
    fun prefetch(url: String, headers: Map<String, String>, targetWidthPx: Int?) {
        prefetch(url, headers)
    }
    fun cancel(url: String)
    fun cancelAll()
}

data class ReaderLaunchArgs(
    val workId: String,
    val sourceId: String,
    val comicId: String,
    val chapterPath: String,
    val chapterTitle: String,
)

object ChapterTitleNormalizer {
    private val WHITESPACE_REGEX = Regex("\\s+")
    fun normalize(raw: String): String = raw.trim().lowercase().replace(WHITESPACE_REGEX, " ")
}
