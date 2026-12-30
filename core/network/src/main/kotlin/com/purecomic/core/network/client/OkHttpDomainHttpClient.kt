package com.purecomic.core.network.client

import com.purecomic.core.domain.error.CloudflareChallengeException
import com.purecomic.core.domain.error.NetworkException
import com.purecomic.core.domain.network.DomainHttpClient
import com.purecomic.core.domain.network.HttpMethod
import com.purecomic.core.domain.network.HttpRequest
import com.purecomic.core.domain.network.HttpResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.net.UnknownServiceException
import javax.net.ssl.SSLException

/**
 * OkHttp-backed [DomainHttpClient].
 * Attempts automatic `http://` -> `https://` upgrade first; if a site only serves cleartext HTTP
 * and is blocked by Android Network Security Policy, throws a clear diagnostic [NetworkException].
 */
class OkHttpDomainHttpClient(
    private val okHttpClient: OkHttpClient,
) : DomainHttpClient {

    override suspend fun execute(request: HttpRequest): HttpResponse = withContext(Dispatchers.IO) {
        if (request.url.startsWith("http://", ignoreCase = true)) {
            val upgradedUrl = "https://" + request.url.substring("http://".length)
            try {
                return@withContext executeOnce(request.copy(url = upgradedUrl))
            } catch (cf: CloudflareChallengeException) {
                throw cf
            } catch (_: NetworkException) {
                // executeOnce wraps SSLHandshakeException / IOException into NetworkException;
                // fall back once to original cleartext HTTP URL.
            } catch (_: SSLException) {
                // Target may genuinely only support cleartext HTTP; fall back once to original URL.
            } catch (_: IOException) {
                // Try original URL once before surfacing the diagnostic error.
            }
        }
        executeOnce(request)
    }

    private fun executeOnce(request: HttpRequest): HttpResponse {
        val builder = Request.Builder().url(request.url)
        request.headers.forEach { (key, value) ->
            if (key.isNotBlank()) builder.header(key, value)
        }
        if (!request.sourceId.isNullOrBlank()) {
            builder.tag(RequestSourceTag::class.java, RequestSourceTag(request.sourceId!!))
        }

        val headerContentType = request.headers.entries
            .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
            ?.value
        val mediaType = (request.contentType ?: headerContentType ?: "application/x-www-form-urlencoded; charset=utf-8").toMediaTypeOrNull()
        when (request.method) {
            HttpMethod.GET -> builder.get()
            HttpMethod.HEAD -> builder.head()
            HttpMethod.POST -> builder.post((request.body ?: "").toRequestBody(mediaType))
        }

        try {
            okHttpClient.newCall(builder.build()).execute().use { response ->
                val headersMap = response.headers.toMultimap()
                val bodyString = if (request.method == HttpMethod.HEAD) {
                    ""
                } else {
                    response.body?.string().orEmpty()
                }
                return HttpResponse(
                    url = response.request.url.toString(),
                    statusCode = response.code,
                    headers = headersMap,
                    body = bodyString,
                )
            }
        } catch (cf: CloudflareChallengeException) {
            throw cf
        } catch (e: UnknownServiceException) {
            val msg = e.message.orEmpty()
            if (msg.contains("CLEARTEXT", ignoreCase = true) || msg.contains("not permitted", ignoreCase = true)) {
                throw NetworkException(
                    url = request.url,
                    message = "该站点仅支持明文 HTTP 且无法升级为 HTTPS，已被系统网络安全策略拦截：${request.url}",
                    cause = e,
                )
            }
            throw NetworkException(url = request.url, message = "请求服务不受支持：${e.message}", cause = e)
        } catch (e: SocketTimeoutException) {
            throw NetworkException(
                url = request.url,
                message = "连接超时（直连网络可能无法访问或站点响应过慢）：${request.url}",
                cause = e,
            )
        } catch (e: UnknownHostException) {
            throw NetworkException(
                url = request.url,
                message = "域名解析失败（请检查网络或尝试开启 CF 优选 IP）：${request.url}",
                cause = e,
            )
        } catch (e: IOException) {
            throw NetworkException(
                url = request.url,
                message = "网络请求失败：${e.message ?: e::class.simpleName}",
                cause = e,
            )
        }
    }
}
