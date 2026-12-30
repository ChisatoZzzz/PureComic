package com.purecomic.core.network.cookie

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class PersistedCookie(
    val name: String,
    val value: String,
    val domain: String,
    val path: String = "/",
    val expiresAt: Long = Long.MAX_VALUE,
    val secure: Boolean = false,
    val httpOnly: Boolean = false,
    val hostOnly: Boolean = false,
) {
    fun toOkHttpCookie(): Cookie = Cookie.Builder()
        .name(name)
        .value(value)
        .apply {
            if (hostOnly) hostOnlyDomain(domain) else domain(domain)
            path(path)
            expiresAt(expiresAt)
            if (secure) secure()
            if (httpOnly) httpOnly()
        }
        .build()

    companion object {
        fun fromOkHttpCookie(cookie: Cookie): PersistedCookie = PersistedCookie(
            name = cookie.name,
            value = cookie.value,
            domain = cookie.domain,
            path = cookie.path,
            expiresAt = cookie.expiresAt,
            secure = cookie.secure,
            httpOnly = cookie.httpOnly,
            hostOnly = cookie.hostOnly,
        )
    }
}

@Serializable
data class PersistedCookieState(
    val cookies: List<PersistedCookie> = emptyList(),
    val hostUserAgents: Map<String, String> = emptyMap(),
)

interface CookiePersistenceStorage {
    fun load(): PersistedCookieState
    fun save(state: PersistedCookieState)
}

class InMemoryCookiePersistenceStorage : CookiePersistenceStorage {
    @Volatile
    private var state: PersistedCookieState = PersistedCookieState()

    override fun load(): PersistedCookieState = state
    override fun save(state: PersistedCookieState) {
        this.state = state
    }
}

class FileCookiePersistenceStorage(
    private val file: File,
) : CookiePersistenceStorage {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Synchronized
    override fun load(): PersistedCookieState {
        if (!file.isFile) return PersistedCookieState()
        return runCatching {
            json.decodeFromString<PersistedCookieState>(file.readText(Charsets.UTF_8))
        }.getOrDefault(PersistedCookieState())
    }

    @Synchronized
    override fun save(state: PersistedCookieState) {
        runCatching {
            file.parentFile?.mkdirs()
            val temp = File(file.parentFile, "${file.name}.tmp")
            temp.writeText(json.encodeToString(state), Charsets.UTF_8)
            if (!temp.renameTo(file)) {
                file.writeText(json.encodeToString(state), Charsets.UTF_8)
                temp.delete()
            }
        }
    }
}

/**
 * Persistent OkHttp [CookieJar] storing both cookies and exact per-host User-Agent strings
 * captured from Cloudflare WebView verification so `cf_clearance` remains strictly aligned.
 */
class PersistentCookieJar(
    private val storage: CookiePersistenceStorage,
    private val clockMillis: () -> Long = System::currentTimeMillis,
) : CookieJar {

    private val cookiesByKey = ConcurrentHashMap<String, PersistedCookie>()
    private val userAgentsByHost = ConcurrentHashMap<String, String>()

    init {
        val loaded = storage.load()
        val now = clockMillis()
        loaded.cookies
            .filter { it.expiresAt > now }
            .forEach { cookie -> cookiesByKey[cookieKey(cookie)] = cookie }
        loaded.hostUserAgents.forEach { (host, ua) ->
            if (host.isNotBlank() && ua.isNotBlank()) {
                userAgentsByHost[host.lowercase()] = ua
            }
        }
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val now = clockMillis()
        cookies.forEach { cookie ->
            val persisted = PersistedCookie.fromOkHttpCookie(cookie)
            val key = cookieKey(persisted)
            if (cookie.expiresAt <= now) {
                cookiesByKey.remove(key)
            } else {
                cookiesByKey[key] = persisted
            }
        }
        persist()
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = clockMillis()
        var removedExpired = false
        val matched = mutableListOf<Cookie>()
        val iterator = cookiesByKey.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.value.expiresAt <= now) {
                iterator.remove()
                removedExpired = true
                continue
            }
            val cookie = entry.value.toOkHttpCookie()
            if (cookie.matches(url)) {
                matched.add(cookie)
            }
        }
        if (removedExpired) persist()
        return matched
    }

    fun saveHostUserAgent(host: String, userAgent: String) {
        val cleanHost = host.trim().lowercase()
        val cleanUa = userAgent.trim()
        if (cleanHost.isEmpty() || cleanUa.isEmpty()) return
        userAgentsByHost[cleanHost] = cleanUa
        persist()
    }

    fun getHostUserAgent(host: String): String? {
        val cleanHost = host.trim().lowercase()
        if (cleanHost.isEmpty()) return null
        userAgentsByHost[cleanHost]?.let { return it }
        // Match parent domain (e.g. m.example.com inherits UA saved for example.com).
        return userAgentsByHost.entries
            .filter { (savedHost, _) -> cleanHost.endsWith(".$savedHost") }
            .maxByOrNull { it.key.length }
            ?.value
    }

    fun hasCfClearanceForUrl(url: HttpUrl): Boolean =
        loadForRequest(url).any { it.name.equals("cf_clearance", ignoreCase = true) && it.value.isNotBlank() }

    /**
     * Imports a raw WebView `CookieManager.getCookie(url)` header string and binds the exact
     * WebView User-Agent ONLY when `cf_clearance` is present, preventing normal login cookies
     * from overriding rule-level desktop User-Agents. Returns `true` if `cf_clearance` is present.
     */
    fun importFromWebViewCookieHeader(
        url: String,
        rawCookieHeader: String?,
        userAgent: String,
    ): Boolean {
        val httpUrl = url.toHttpUrlOrNull() ?: return false
        if (rawCookieHeader.isNullOrBlank()) return false
        var hasCfClearance = false
        val parsed = rawCookieHeader.split(';')
            .map { it.trim() }
            .filter { it.contains('=') }
            .mapNotNull { pair ->
                val eq = pair.indexOf('=')
                val name = pair.substring(0, eq).trim()
                val value = pair.substring(eq + 1).trim()
                if (name.isEmpty()) return@mapNotNull null
                if (name.equals("cf_clearance", ignoreCase = true) && value.isNotEmpty()) {
                    hasCfClearance = true
                }
                Cookie.Builder()
                    .name(name)
                    .value(value)
                    .domain(httpUrl.host)
                    .path("/")
                    .expiresAt(clockMillis() + CF_FALLBACK_COOKIE_TTL_MS)
                    .apply { if (httpUrl.isHttps) secure() }
                    .build()
            }

        if (parsed.isNotEmpty()) {
            saveFromResponse(httpUrl, parsed)
            if (hasCfClearance && userAgent.isNotBlank()) {
                saveHostUserAgent(httpUrl.host, userAgent)
            }
        }
        return hasCfClearance
    }

    fun exportCookiesForUrl(url: String): List<Cookie> {
        val httpUrl = url.toHttpUrlOrNull() ?: return emptyList()
        return loadForRequest(httpUrl)
    }

    fun clearHost(host: String) {
        val cleanHost = host.trim().lowercase()
        cookiesByKey.entries.removeIf { (_, c) ->
            c.domain.equals(cleanHost, ignoreCase = true) ||
                c.domain.endsWith(".$cleanHost", ignoreCase = true)
        }
        userAgentsByHost.remove(cleanHost)
        persist()
    }

    private fun cookieKey(cookie: PersistedCookie): String =
        "${cookie.domain.lowercase()}|${cookie.path}|${cookie.name}"

    private fun persist() {
        storage.save(
            PersistedCookieState(
                cookies = cookiesByKey.values.toList(),
                hostUserAgents = userAgentsByHost.toMap(),
            ),
        )
    }

    private companion object {
        // Fallback TTL for imported WebView cookies (WebView CookieManager does not expose expiry).
        const val CF_FALLBACK_COOKIE_TTL_MS = 24 * 60 * 60 * 1_000L
    }
}
