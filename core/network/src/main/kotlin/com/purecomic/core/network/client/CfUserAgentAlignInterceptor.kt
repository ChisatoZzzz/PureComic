package com.purecomic.core.network.client

import com.purecomic.core.network.cookie.PersistentCookieJar
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Forces outgoing OkHttp requests to reuse the exact WebView User-Agent recorded when a host
 * passed Cloudflare verification; otherwise `cf_clearance` is immediately rejected by CF.
 */
class CfUserAgentAlignInterceptor(
    private val cookieJar: PersistentCookieJar,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!cookieJar.hasCfClearanceForUrl(request.url)) return chain.proceed(request)
        val alignedUa = cookieJar.getHostUserAgent(request.url.host) ?: return chain.proceed(request)
        val updated = request.newBuilder()
            .header("User-Agent", alignedUa)
            .build()
        return chain.proceed(updated)
    }
}
