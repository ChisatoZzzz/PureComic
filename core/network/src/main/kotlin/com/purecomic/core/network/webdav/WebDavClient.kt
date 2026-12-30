package com.purecomic.core.network.webdav

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

data class WebDavConfig(
    val baseUrl: String,
    val username: String,
    val password: String,
    val backupFileName: String = DEFAULT_BACKUP_FILE_NAME,
) {
    companion object {
        const val DEFAULT_BACKUP_FILE_NAME = "purecomic_backup.json"
    }
}

/**
 * Minimal standard WebDAV client using PROPFIND / MKCOL / PUT / GET over OkHttp with Basic Auth.
 */
class WebDavClient(
    private val okHttpClient: OkHttpClient,
) {
    suspend fun testConnection(config: WebDavConfig): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val dirUrl = normalizeBaseUrl(config.baseUrl)
            val auth = buildAuthHeader(config)
            val propRequest = Request.Builder()
                .url(dirUrl)
                .header("Authorization", auth)
                .header("Depth", "0")
                .method("PROPFIND", PROPFIND_BODY.toRequestBody(XML_MEDIA_TYPE))
                .build()

            okHttpClient.newCall(propRequest).execute().use { resp ->
                if (resp.code == 404) {
                    val created = createDirectoryIfNeeded(dirUrl, auth)
                    if (!created) {
                        throw IOException("远端目录不存在且创建失败（HTTP 404）")
                    }
                    return@runCatching "连接成功，已自动创建目录"
                }
                if (resp.code !in 200..299 && resp.code != 207) {
                    throw IOException("WebDAV 连接失败（HTTP ${resp.code}）")
                }
                "连接成功（HTTP ${resp.code}）"
            }
        }
    }

    suspend fun uploadBackup(config: WebDavConfig, payloadJson: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val dirUrl = normalizeBaseUrl(config.baseUrl)
                val fileUrl = buildFileUrl(dirUrl, config.backupFileName)
                val auth = buildAuthHeader(config)
                createDirectoryIfNeeded(dirUrl, auth)

                val request = Request.Builder()
                    .url(fileUrl)
                    .header("Authorization", auth)
                    .put(payloadJson.toRequestBody(JSON_MEDIA_TYPE))
                    .build()

                okHttpClient.newCall(request).execute().use { resp ->
                    if (resp.code !in listOf(200, 201, 204)) {
                        throw IOException("上传备份失败（HTTP ${resp.code}）")
                    }
                }
            }
        }

    suspend fun downloadBackup(config: WebDavConfig): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val dirUrl = normalizeBaseUrl(config.baseUrl)
                val fileUrl = buildFileUrl(dirUrl, config.backupFileName)
                val auth = buildAuthHeader(config)

                val request = Request.Builder()
                    .url(fileUrl)
                    .header("Authorization", auth)
                    .get()
                    .build()

                okHttpClient.newCall(request).execute().use { resp ->
                    if (resp.code !in 200..299) {
                        throw IOException("拉取备份失败（HTTP ${resp.code}）")
                    }
                    val body = resp.body?.string().orEmpty()
                    if (body.isBlank()) throw IOException("远端备份文件为空")
                    body
                }
            }
        }

    private fun createDirectoryIfNeeded(dirUrl: String, auth: String): Boolean {
        val mkcolRequest = Request.Builder()
            .url(dirUrl)
            .header("Authorization", auth)
            .method("MKCOL", null)
            .build()
        return runCatching {
            okHttpClient.newCall(mkcolRequest).execute().use { resp ->
                resp.code in 200..299 || resp.code == 405
            }
        }.getOrDefault(false)
    }

    private fun normalizeBaseUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        require(trimmed.startsWith("https://") || trimmed.startsWith("http://")) {
            "WebDAV 地址必须以 http:// 或 https:// 开头"
        }
        return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
    }

    private fun buildFileUrl(normalizedBaseUrl: String, fileName: String): String {
        val cleanName = fileName.trim().trimStart('/').ifBlank { WebDavConfig.DEFAULT_BACKUP_FILE_NAME }
        return normalizedBaseUrl + cleanName
    }

    private fun buildAuthHeader(config: WebDavConfig): String =
        Credentials.basic(config.username, config.password, Charsets.UTF_8)

    private companion object {
        val XML_MEDIA_TYPE = "application/xml; charset=utf-8".toMediaType()
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        const val PROPFIND_BODY = """<?xml version="1.0" encoding="utf-8"?><propfind xmlns="DAV:"><prop><displayname/></prop></propfind>"""
    }
}
