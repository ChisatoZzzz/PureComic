package com.purecomic.core.network

import com.purecomic.core.network.dns.CfDnsRule
import com.purecomic.core.network.dns.CustomDns
import com.purecomic.core.network.dns.DohResolver
import okhttp3.Dns
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class CustomDnsTest {

    @Test
    fun matchesExactAndSuffixDomainsRespectsTogglesTtlAndFailureCooldown() {
        val now = AtomicLong(1_000_000L)
        val probeCalls = AtomicInteger(0)
        var shouldProbeSucceed = true
        val systemIp = InetAddress.getByName("198.51.100.10")
        val preferredIp = "203.0.113.20"

        val dns = CustomDns(
            systemDns = object : Dns {
                override fun lookup(hostname: String): List<InetAddress> = listOf(systemIp)
            },
            successTtlMs = 10 * 60 * 1_000L,
            failureCooldownMs = 60 * 1_000L,
            prober = { _, _ ->
                probeCalls.incrementAndGet()
                shouldProbeSucceed
            },
            clockMillis = { now.get() },
        )

        dns.updateSourceRule(
            CfDnsRule(
                sourceId = "zscomic_89",
                enabled = true,
                domains = listOf("comic-b.example", "*.cdn-b.example"),
                ips = listOf(preferredIp),
            ),
        )

        // Suffix match probes once and caches for 10 minutes.
        assertEquals(listOf(preferredIp), dns.lookup("img.cdn-b.example").map { it.hostAddress })
        assertEquals(listOf(preferredIp), dns.lookup("img.cdn-b.example").map { it.hostAddress })
        assertEquals(1, probeCalls.get())

        // Exact match also resolves preferred IP.
        assertEquals(listOf(preferredIp), dns.lookup("comic-b.example").map { it.hostAddress })
        assertEquals(2, probeCalls.get())

        // Non-matching domain falls back to system DNS without probing.
        assertEquals(listOf("198.51.100.10"), dns.lookup("other.example").map { it.hostAddress })
        assertEquals(2, probeCalls.get())

        // Advance past 10-min TTL, make probe fail -> enters 60s cooldown & falls back to system DNS.
        now.addAndGet(10 * 60 * 1_000L + 1)
        shouldProbeSucceed = false
        assertEquals(listOf("198.51.100.10"), dns.lookup("img.cdn-b.example").map { it.hostAddress })
        assertEquals(3, probeCalls.get())

        // During 60s cooldown, probe is NOT called again.
        now.addAndGet(30_000L)
        assertEquals(listOf("198.51.100.10"), dns.lookup("img.cdn-b.example").map { it.hostAddress })
        assertEquals(3, probeCalls.get())

        // After cooldown expires and probe recovers, preferred IP returns.
        now.addAndGet(31_000L)
        shouldProbeSucceed = true
        assertEquals(listOf(preferredIp), dns.lookup("img.cdn-b.example").map { it.hostAddress })
        assertEquals(4, probeCalls.get())

        // Global toggle off bypasses preferred DNS immediately.
        dns.setGlobalEnabled(false)
        assertEquals(listOf("198.51.100.10"), dns.lookup("img.cdn-b.example").map { it.hostAddress })
    }

    @Test
    fun fallsBackToDohWhenSystemDnsFailsAndCachesResult() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"Status":0,"Answer":[{"name":"m.comic-c.example","type":1,"TTL":300,"data":"203.0.113.55"}]}"""),
            )
            val dohResolver = DohResolver(
                endpointTemplates = listOf(server.url("/resolve?name={host}&type=A").toString()),
            )
            val failingSystemDns = object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    throw UnknownHostException("ISP DNS failed for $hostname")
                }
            }
            val dns = CustomDns(systemDns = failingSystemDns, dohResolver = dohResolver)

            assertEquals(listOf("203.0.113.55"), dns.lookup("m.comic-c.example").map { it.hostAddress })
            assertEquals(listOf("203.0.113.55"), dns.lookup("m.comic-c.example").map { it.hostAddress })
            assertEquals(1, server.requestCount)

            // Turning off DoH immediately surfaces the original UnknownHostException.
            dns.setDohEnabled(false)
            try {
                dns.lookup("m.comic-c.example")
                fail("Expected UnknownHostException when DoH disabled")
            } catch (_: UnknownHostException) {
                // Expected
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun filtersPoisonedBlackholeAddressesAndFallsBackToDoh() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"Status":0,"Answer":[{"name":"blocked.comic.example","type":1,"TTL":300,"data":"198.51.100.88"}]}"""),
            )
            val dohResolver = DohResolver(
                endpointTemplates = listOf(server.url("/resolve?name={host}&type=A").toString()),
            )
            val poisonedSystemDns = object : Dns {
                override fun lookup(hostname: String): List<InetAddress> = listOf(
                    InetAddress.getByName("::"),
                    InetAddress.getByName("0.0.0.0"),
                    InetAddress.getByName("127.0.0.1"),
                )
            }
            val dns = CustomDns(systemDns = poisonedSystemDns, dohResolver = dohResolver)

            assertEquals(listOf("198.51.100.88"), dns.lookup("blocked.comic.example").map { it.hostAddress })
            assertEquals(1, server.requestCount)

            // With DoH disabled, poisoned-only results throw UnknownHostException.
            dns.setDohEnabled(false)
            try {
                dns.lookup("blocked.comic.example")
                fail("Expected UnknownHostException when only poisoned addresses returned and DoH disabled")
            } catch (_: UnknownHostException) {
                // Expected
            }
        } finally {
            server.shutdown()
        }
    }
}
