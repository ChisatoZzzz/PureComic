package com.purecomic.reader.download

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

class AndroidDownloadPageFetcher(
    private val okHttpClient: OkHttpClient,
) {
    suspend fun download(url: String, headers: Map<String, String>, destFile: File) =
        withContext(Dispatchers.IO) {
            destFile.parentFile?.mkdirs()
            val reqBuilder = Request.Builder().url(url).get()
            headers.forEach { (k, v) ->
                if (k.isNotBlank() && v.isNotBlank()) reqBuilder.header(k, v)
            }
            val tmpFile = File(destFile.parentFile, "${destFile.name}.tmp")
            okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                val body = resp.body ?: throw IOException("Empty response body")
                tmpFile.outputStream().use { out ->
                    body.byteStream().copyTo(out)
                }
            }
            if (!tmpFile.renameTo(destFile)) {
                tmpFile.copyTo(destFile, overwrite = true)
                tmpFile.delete()
            }
        }
}

class NetworkConnectivityChecker(
    private val context: Context,
) {
    fun isOnWifi(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }
}

class DownloadNotifier(
    private val context: Context,
) {
    init {
        ensureChannel()
    }

    fun notify(event: DownloadNotifyEvent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(event.title)
            .setContentText(event.content)
            .setOnlyAlertOnce(true)
            .setAutoCancel(event.finished)
            .setOngoing(!event.finished)
            .setPriority(NotificationCompat.PRIORITY_LOW)
        if (!event.finished && event.max > 0) {
            builder.setProgress(event.max, event.current, false)
        } else {
            builder.setProgress(0, 0, false)
        }
        runCatching {
            NotificationManagerCompat.from(context).notify(event.taskId.hashCode(), builder.build())
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "离线下载",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "漫画章节离线下载进度与完成通知"
            }
            mgr.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID = "purecomic_downloads"
    }
}
