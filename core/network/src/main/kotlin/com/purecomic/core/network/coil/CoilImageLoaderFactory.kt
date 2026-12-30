package com.purecomic.core.network.coil

import android.content.Context
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ImageRequest
import coil3.request.crossfade
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath
import java.io.File

object CoilImageLoaderFactory {
    private const val DISK_CACHE_DIR = "purecomic_image_cache"
    private const val MAX_DISK_CACHE_BYTES = 256L * 1024L * 1024L

    fun create(
        context: Context,
        okHttpClient: OkHttpClient,
    ): ImageLoader = ImageLoader.Builder(context.applicationContext)
        .components {
            add(OkHttpNetworkFetcherFactory(callFactory = { okHttpClient }))
        }
        .memoryCache {
            MemoryCache.Builder()
                .maxSizePercent(context.applicationContext, 0.20)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(File(context.applicationContext.cacheDir, DISK_CACHE_DIR).toOkioPath())
                .maxSizeBytes(MAX_DISK_CACHE_BYTES)
                .build()
        }
        .crossfade(true)
        .build()

    fun createSourceImageRequest(
        context: Context,
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): ImageRequest {
        val networkHeaders = NetworkHeaders.Builder().apply {
            headers.forEach { (k, v) ->
                if (k.isNotBlank() && v.isNotBlank()) {
                    set(k, v)
                }
            }
        }.build()

        return ImageRequest.Builder(context)
            .data(url)
            .httpHeaders(networkHeaders)
            .build()
    }
}
