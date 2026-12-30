package com.purecomic.core.network.cookie

import android.webkit.CookieManager

/**
 * Bidirectional cookie bridge between OkHttp's [PersistentCookieJar] and Android WebView's
 * [CookieManager]. Persists the exact WebView User-Agent whenever importing `cf_clearance`.
 */
class WebViewCookieBridge(
    private val cookieJar: PersistentCookieJar,
) {
    private val cookieManager: CookieManager
        get() = CookieManager.getInstance()

    fun syncOkHttpToWebView(url: String) {
        val manager = cookieManager
        val cookies = cookieJar.exportCookiesForUrl(url)
        cookies.forEach { cookie ->
            val attr = buildString {
                append("${cookie.name}=${cookie.value}; Path=${cookie.path}")
                if (!cookie.hostOnly) append("; Domain=${cookie.domain}")
                if (cookie.secure) append("; Secure")
                if (cookie.httpOnly) append("; HttpOnly")
            }
            manager.setCookie(url, attr)
        }
        manager.flush()
    }

    /**
     * Flushes WebView cookies, imports them into [PersistentCookieJar], and binds [userAgent]
     * to the target host so subsequent OkHttp requests stay UA-aligned with `cf_clearance`.
     * Returns `true` if `cf_clearance` was found.
     */
    fun syncWebViewToOkHttp(url: String, userAgent: String): Boolean {
        val manager = cookieManager
        manager.flush()
        val rawCookies = manager.getCookie(url)
        return cookieJar.importFromWebViewCookieHeader(url, rawCookies, userAgent)
    }

    /**
     * Flushes WebView cookies and imports cookies + exact WebView User-Agent for each non-blank URL.
     * Returns `true` if at least one URL yielded cookies to persist.
     */
    fun syncWebViewLoginCookies(urls: List<String>, userAgent: String): Boolean {
        val manager = cookieManager
        manager.flush()
        var syncedAny = false
        urls.map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .forEach { url ->
                val rawCookies = manager.getCookie(url)
                if (!rawCookies.isNullOrBlank()) {
                    cookieJar.importFromWebViewCookieHeader(url, rawCookies, userAgent)
                    syncedAny = true
                }
            }
        return syncedAny
    }

    fun hasCfClearance(url: String): Boolean {
        val rawCookies = cookieManager.getCookie(url) ?: return false
        return rawCookies.split(';')
            .map { it.trim() }
            .any { it.startsWith("cf_clearance=", ignoreCase = true) && it.length > "cf_clearance=".length }
    }
}
