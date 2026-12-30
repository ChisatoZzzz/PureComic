package com.purecomic.core.network.client

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore

/**
 * Limits concurrent in-flight HTTP requests per destination host to reduce rate-limit bans
 * during multi-source searches or batch image probes.
 */
class PerHostRateLimitInterceptor(
    private val maxConcurrentPerHost: Int = DEFAULT_MAX_CONCURRENT_PER_HOST,
) : Interceptor {

    private val semaphores = ConcurrentHashMap<String, Semaphore>()

    init {
        require(maxConcurrentPerHost >= 1) { "maxConcurrentPerHost must be >= 1" }
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val host = chain.request().url.host.lowercase()
        val semaphore = semaphores.computeIfAbsent(host) { Semaphore(maxConcurrentPerHost, true) }
        try {
            semaphore.acquire()
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw IOException("Interrupted while waiting for host slot ($host)", e)
        }
        return try {
            chain.proceed(chain.request())
        } finally {
            semaphore.release()
        }
    }

    companion object {
        const val DEFAULT_MAX_CONCURRENT_PER_HOST = 4
    }
}
