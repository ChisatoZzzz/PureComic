package com.purecomic.core.network.dns

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Lightweight DoH JSON resolver using directly reachable mainland China public endpoints.
 * Falls back cleanly with TTL caching and a 60-second failure cooldown.
 */
class DohResolver(
    private val endpointTemplates: List<String> = DEFAULT_CHINA_ENDPOINTS,
    private val httpClient: OkHttpClient = defaultBootstrapClient(),
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val minTtlMs: Long = 60_000L,
    private val maxTtlMs: Long = 10 * 60 * 1_000L,
    private val failureCooldownMs: Long = 60_000L,
) {
    private data class DohCacheEntry(
        val addresses: List<InetAddress>,
        val expiresAtMs: Long,
        val isMiss: Boolean,
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val cache = ConcurrentHashMap<String, DohCacheEntry>()

    fun resolve(hostname: String): List<InetAddress> {
        val cleanHost = hostname.trim().lowercase()
        if (cleanHost.isEmpty()) return emptyList()

        val now = clockMillis()
        cache[cleanHost]?.let { entry ->
            if (now < entry.expiresAtMs) {
                return if (entry.isMiss) emptyList() else entry.addresses
            }
        }

        val encodedHost = URLEncoder.encode(cleanHost, StandardCharsets.UTF_8.name())
        for (template in endpointTemplates) {
            val url = template.replace("{host}", encodedHost)
            val resolved = queryEndpoint(url)
            if (resolved != null && resolved.first.isNotEmpty()) {
                val ttlMs = (resolved.second * 1_000L).coerceIn(minTtlMs, maxTtlMs)
                cache[cleanHost] = DohCacheEntry(
                    addresses = resolved.first,
                    expiresAtMs = now + ttlMs,
                    isMiss = false,
                )
                return resolved.first
            }
        }

        cache[cleanHost] = DohCacheEntry(
            addresses = emptyList(),
            expiresAtMs = now + failureCooldownMs,
            isMiss = true,
        )
        return emptyList()
    }

    fun clearCache() {
        cache.clear()
    }

    private fun queryEndpoint(url: String): Pair<List<InetAddress>, Long>? = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/dns-json")
            .get()
            .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@runCatching null
            val body = response.body?.string().orEmpty()
            if (body.isBlank()) return@runCatching null
            parseDnsJson(body)
        }
    }.getOrNull()

    private fun parseDnsJson(body: String): Pair<List<InetAddress>, Long> {
        val root = json.parseToJsonElement(body).jsonObject
        val answers = root["Answer"] as? JsonArray ?: return emptyList<InetAddress>() to 60L
        val addresses = mutableListOf<InetAddress>()
        var minTtl = Long.MAX_VALUE

        answers.forEach { elem ->
            val obj = elem.jsonObject
            val type = obj["type"]?.jsonPrimitive?.intOrNull ?: return@forEach
            if (type != TYPE_A && type != TYPE_AAAA) return@forEach
            val data = obj["data"]?.jsonPrimitive?.content.orEmpty().trim()
            if (data.isEmpty()) return@forEach
            runCatching { InetAddress.getByName(data) }.getOrNull()?.let { addr ->
                addresses.add(addr)
                val ttl = obj["TTL"]?.jsonPrimitive?.intOrNull?.toLong() ?: 60L
                if (ttl < minTtl) minTtl = ttl
            }
        }
        return addresses to (if (minTtl == Long.MAX_VALUE) 60L else minTtl)
    }

    companion object {
        private const val TYPE_A = 1
        private const val TYPE_AAAA = 28

        val DEFAULT_CHINA_ENDPOINTS = listOf(
            // Alibaba Public DoH IP literal (works even when ISP DNS fails outright)
            "https://223.5.5.5/resolve?name={host}&type=A",
            // Tencent DNSPod Public DoH
            "https://doh.pub/dns-query?name={host}&type=A",
        )

        fun defaultBootstrapClient(): OkHttpClient = OkHttpClient.Builder()
            .dns(Dns.SYSTEM)
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .writeTimeout(3, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }
}
