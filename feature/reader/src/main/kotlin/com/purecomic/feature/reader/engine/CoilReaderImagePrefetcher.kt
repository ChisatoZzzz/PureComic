package com.purecomic.feature.reader.engine

import android.content.Context
import coil3.ImageLoader
import coil3.request.Disposable
import com.purecomic.feature.reader.renderer.ReaderImageRequestBuilder
import java.util.concurrent.ConcurrentHashMap

class CoilReaderImagePrefetcher(
    private val context: Context,
    private val imageLoader: ImageLoader,
) : ReaderImagePrefetcher {

    private val activeDisposables = ConcurrentHashMap<String, Disposable>()

    override fun prefetch(url: String, headers: Map<String, String>) {
        prefetch(url, headers, targetWidthPx = null)
    }

    override fun prefetch(url: String, headers: Map<String, String>, targetWidthPx: Int?) {
        if (url.isBlank()) return
        activeDisposables.remove(url)?.dispose()
        val request = ReaderImageRequestBuilder.buildPageRequest(
            context = context.applicationContext,
            url = url,
            headers = headers,
            targetWidthPx = targetWidthPx,
        )
        activeDisposables[url] = imageLoader.enqueue(request)
    }

    override fun cancel(url: String) {
        activeDisposables.remove(url)?.dispose()
    }

    override fun cancelAll() {
        val snapshot = activeDisposables.values.toList()
        activeDisposables.clear()
        snapshot.forEach { it.dispose() }
    }
}
