package com.purecomic.core.network

import com.purecomic.core.network.client.PerHostRateLimitInterceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class PerHostRateLimitInterceptorTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun capsConcurrentInFlightRequestsPerHostAtConfiguredLimit() {
        val currentInFlight = AtomicInteger(0)
        val peakInFlight = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val active = currentInFlight.incrementAndGet()
                peakInFlight.accumulateAndGet(active, Math::max)
                Thread.sleep(150)
                currentInFlight.decrementAndGet()
                return MockResponse().setResponseCode(200).setBody("ok")
            }
        }

        val client = OkHttpClient.Builder()
            .addInterceptor(PerHostRateLimitInterceptor(maxConcurrentPerHost = 3))
            .build()

        val executor = Executors.newFixedThreadPool(8)
        val latch = CountDownLatch(8)
        val okCount = AtomicInteger(0)

        repeat(8) { idx ->
            executor.submit {
                try {
                    val req = Request.Builder().url(server.url("/item/$idx")).build()
                    client.newCall(req).execute().use { res ->
                        if (res.code == 200) okCount.incrementAndGet()
                    }
                } finally {
                    latch.countDown()
                }
            }
        }

        assertTrue(latch.await(10, TimeUnit.SECONDS))
        executor.shutdown()
        assertEquals(8, okCount.get())
        assertTrue("Expected peak <= 3, got ${peakInFlight.get()}", peakInFlight.get() <= 3)
        assertTrue("Expected peak >= 2 to confirm concurrency", peakInFlight.get() >= 2)
    }
}
