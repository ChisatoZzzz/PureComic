package com.purecomic.core.network.cf

import com.purecomic.core.domain.error.CloudflareChallengeException
import com.purecomic.core.network.client.RequestSourceTag
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Intercepts HTTP 403/503 responses containing Cloudflare challenge markers and raises
 * [CloudflareChallengeException] so upper layers can trigger the global WebView challenge dialog.
 */
class CfChallengeInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)

        if (response.code != 403 && response.code != 503) {
            return response
        }

        val mitigatedHeader = response.header("cf-mitigated").orEmpty()
        val isHeaderChallenge = mitigatedHeader.contains("challenge", ignoreCase = true)

        val isBodyChallenge = if (!isHeaderChallenge) {
            val snippet = runCatching { response.peekBody(PEEK_BYTE_LIMIT).string() }.getOrDefault("")
            CF_BODY_MARKERS.any { marker -> snippet.contains(marker, ignoreCase = true) }
        } else {
            true
        }

        if (!isBodyChallenge) {
            return response
        }

        val sourceId = request.tag(RequestSourceTag::class.java)?.sourceId
        val url = request.url.toString()
        val host = request.url.host
        val ua = request.header("User-Agent")
        val code = response.code
        response.close()
        throw CloudflareChallengeException(
            url = url,
            statusCode = code,
            userAgent = ua,
            host = host,
            sourceId = sourceId,
        )
    }

    private companion object {
        const val PEEK_BYTE_LIMIT = 65_536L
        val CF_BODY_MARKERS = listOf(
            "Just a moment",
            "__cf_chl_",
            "challenge-platform",
            "cf-browser-verification",
            "Checking your browser",
        )
    }
}
