package com.purecomic.core.network.dns

import okhttp3.Dns
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

data class CfDnsRule(
    val sourceId: String,
    val enabled: Boolean,
    val domains: List<String>,
    val ips: List<String>,
)

/**
 * Custom DNS resolver supporting per-source Cloudflare preferred IPs (`cfDomains` / `cfIps`).
 * Performs 3-second TCP probing, caches working IPs for 10 minutes, and applies a 60-second
 * cooldown after probe failures before retrying preferred IPs.
 */
class CustomDns(
    private val systemDns: Dns = Dns.SYSTEM,
    private val dohResolver: DohResolver? = null,
    private val probeTimeoutMs: Int = DEFAULT_PROBE_TIMEOUT_MS,
    private val successTtlMs: Long = DEFAULT_SUCCESS_TTL_MS,
    private val failureCooldownMs: Long = DEFAULT_FAILURE_COOLDOWN_MS,
    private val prober: (ip: String, timeoutMs: Int) -> Boolean = ::tcpConnectPort443,
    private val clockMillis: () -> Long = System::currentTimeMillis,
) : Dns {

    private data class CacheEntry(
        val addresses: List<InetAddress>,
        val expiresAtMs: Long,
        val isFailureCooldown: Boolean,
    )

    private val globalEnabled = AtomicBoolean(true)
    private val dohEnabled = AtomicBoolean(true)
    private val rulesBySource = ConcurrentHashMap<String, CfDnsRule>()
    private val cache = ConcurrentHashMap<String, CacheEntry>()

    fun setGlobalEnabled(enabled: Boolean) {
        globalEnabled.set(enabled)
        if (!enabled) cache.clear()
    }

    fun isGlobalEnabled(): Boolean = globalEnabled.get()

    fun setDohEnabled(enabled: Boolean) {
        dohEnabled.set(enabled)
        if (!enabled) dohResolver?.clearCache()
    }

    fun isDohEnabled(): Boolean = dohEnabled.get()

    fun updateSourceRule(rule: CfDnsRule) {
        rulesBySource[rule.sourceId] = rule
        cache.clear()
    }

    fun replaceAllRules(rules: Collection<CfDnsRule>) {
        rulesBySource.clear()
        rules.forEach { rulesBySource[it.sourceId] = it }
        cache.clear()
    }

    fun removeSourceRule(sourceId: String) {
        rulesBySource.remove(sourceId)
        cache.clear()
    }

    fun clearRules() {
        rulesBySource.clear()
        cache.clear()
    }

    override fun lookup(hostname: String): List<InetAddress> {
        val normalizedHost = hostname.trim().lowercase()
        if (!globalEnabled.get() || normalizedHost.isEmpty()) {
            return lookupSystemWithDohFallback(hostname)
        }

        val matchingIps = findMatchingPreferredIps(normalizedHost)
        if (matchingIps.isEmpty()) {
            return lookupSystemWithDohFallback(hostname)
        }

        val now = clockMillis()
        val cached = cache[normalizedHost]
        if (cached != null && now < cached.expiresAtMs) {
            return if (cached.isFailureCooldown) lookupSystemWithDohFallback(hostname) else cached.addresses
        }

        val healthyAddresses = matchingIps.mapNotNull { ip ->
            if (prober(ip, probeTimeoutMs)) {
                runCatching { InetAddress.getByName(ip) }.getOrNull()
            } else {
                null
            }
        }

        return if (healthyAddresses.isNotEmpty()) {
            cache[normalizedHost] = CacheEntry(
                addresses = healthyAddresses,
                expiresAtMs = now + successTtlMs,
                isFailureCooldown = false,
            )
            healthyAddresses
        } else {
            cache[normalizedHost] = CacheEntry(
                addresses = emptyList(),
                expiresAtMs = now + failureCooldownMs,
                isFailureCooldown = true,
            )
            lookupSystemWithDohFallback(hostname)
        }
    }

    private fun lookupSystemWithDohFallback(hostname: String): List<InetAddress> {
        val isLiteralLocal = hostname.equals("localhost", ignoreCase = true) ||
            hostname == "127.0.0.1" ||
            hostname == "::1"
        val systemError: UnknownHostException? = try {
            val resolved = systemDns.lookup(hostname)
            val filtered = filterPoisonedAddresses(resolved, isLiteralLocal)
            if (filtered.isNotEmpty()) return filtered
            UnknownHostException("System DNS returned only poisoned/blackhole addresses for $hostname")
        } catch (uhe: UnknownHostException) {
            uhe
        }

        val fallbackError = systemError ?: UnknownHostException("Unable to resolve $hostname")
        if (!dohEnabled.get() || dohResolver == null) throw fallbackError
        val dohAddresses = filterPoisonedAddresses(dohResolver.resolve(hostname), isLiteralLocal)
        if (dohAddresses.isNotEmpty()) return dohAddresses
        throw fallbackError
    }

    private fun filterPoisonedAddresses(
        addresses: List<InetAddress>,
        allowLocal: Boolean,
    ): List<InetAddress> = if (allowLocal) {
        addresses
    } else {
        addresses.filterNot { it.isAnyLocalAddress || it.isLoopbackAddress }
    }

    private fun findMatchingPreferredIps(host: String): List<String> {
        val ips = LinkedHashSet<String>()
        rulesBySource.values.forEach { rule ->
            if (!rule.enabled || rule.ips.isEmpty()) return@forEach
            val matched = rule.domains.any { rawPattern -> matchesDomain(host, rawPattern) }
            if (matched) {
                rule.ips.map { it.trim() }.filter { it.isNotEmpty() }.forEach(ips::add)
            }
        }
        return ips.toList()
    }

    private fun matchesDomain(host: String, rawPattern: String): Boolean {
        val pattern = rawPattern.trim().lowercase()
        if (pattern.isEmpty()) return false
        return when {
            pattern.startsWith("*.") -> {
                val suffix = pattern.removePrefix("*.")
                host == suffix || host.endsWith(".$suffix")
            }
            pattern.startsWith(".") -> {
                val suffix = pattern.removePrefix(".")
                host == suffix || host.endsWith(".$suffix")
            }
            else -> host == pattern || host.endsWith(".$pattern")
        }
    }

    companion object {
        const val DEFAULT_PROBE_TIMEOUT_MS = 3_000
        const val DEFAULT_SUCCESS_TTL_MS = 10 * 60 * 1_000L
        const val DEFAULT_FAILURE_COOLDOWN_MS = 60 * 1_000L

        private fun tcpConnectPort443(ip: String, timeoutMs: Int): Boolean =
            runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(ip, 443), timeoutMs)
                }
                true
            }.getOrDefault(false)
    }
}
