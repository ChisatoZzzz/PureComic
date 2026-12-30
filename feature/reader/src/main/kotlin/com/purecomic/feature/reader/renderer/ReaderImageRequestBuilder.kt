package com.purecomic.feature.reader.renderer

import android.content.Context
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.size.Precision
import com.purecomic.core.network.coil.CoilImageLoaderFactory

/**
 * Unified bounded Coil 3 request builder shared by paged renderer, webtoon renderer,
 * and background prefetcher so all three hit the exact same cache key and decode safely
 * using hardware bitmaps without blowing up the heap on ultra-large comic images.
 */
object ReaderImageRequestBuilder {
    private const val MIN_TARGET_WIDTH = 720
    private const val MAX_TARGET_WIDTH = 2048
    private const val MAX_TARGET_HEIGHT = 3600

    fun buildPageRequest(
        context: Context,
        url: String,
        headers: Map<String, String>,
        targetWidthPx: Int? = null,
    ): ImageRequest {
        val metrics = context.applicationContext.resources.displayMetrics
        val targetWidth = (targetWidthPx ?: metrics.widthPixels).coerceIn(MIN_TARGET_WIDTH, MAX_TARGET_WIDTH)
        return CoilImageLoaderFactory.createSourceImageRequest(context.applicationContext, url, headers)
            .newBuilder()
            .size(targetWidth, MAX_TARGET_HEIGHT)
            .precision(Precision.INEXACT)
            .allowHardware(true)
            .build()
    }
}
