package com.purecomic.feature.reader.ui

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import coil3.ImageLoader
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.purecomic.core.network.coil.CoilImageLoaderFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Saves the current comic page to `Pictures/PureComic` via [MediaStore]
 * without requesting legacy storage permissions.
 */
object ReaderImageSaver {
    suspend fun saveToGallery(
        context: Context,
        imageLoader: ImageLoader,
        url: String,
        headers: Map<String, String>,
        fileName: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val request = CoilImageLoaderFactory.createSourceImageRequest(context.applicationContext, url, headers)
                .newBuilder()
                .allowHardware(false)
                .build()
            val result = imageLoader.execute(request)
            val success = result as? SuccessResult ?: throw IOException("下载原图失败")
            val bitmap = success.image.toBitmap()

            val resolver = context.applicationContext.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/PureComic")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("无法创建相册条目")
            try {
                resolver.openOutputStream(uri)?.use { stream ->
                    if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 95, stream)) {
                        throw IOException("图片编码写入失败")
                    }
                } ?: throw IOException("无法打开相册输出流")

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                    resolver.update(uri, done, null, null)
                }
                "已保存至相册 Pictures/PureComic/$fileName"
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
        }
    }
}
