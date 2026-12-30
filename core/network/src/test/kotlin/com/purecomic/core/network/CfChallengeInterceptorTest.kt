package com.purecomic.core.network

import com.purecomic.core.domain.error.CloudflareChallengeException
import com.purecomic.core.network.cf.CfChallengeInterceptor
import com.purecomic.core.network.client.RequestSourceTag
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class CfChallengeInterceptorTest {

    private lateinit var server: MockWebServer
    private lateinit var client: OkHttpClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = OkHttpClient.Builder()
            .addInterceptor(CfChallengeInterceptor())
            .build()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun detects403CfMitigatedHeaderAndCarriesSourceMetadata() {
        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .addHeader("cf-mitigated", "challenge")
                .setBody("Forbidden"),
        )
        val req = Request.Builder()
            .url(server.url("/search"))
            .tag(RequestSourceTag::class.java, RequestSourceTag("zscomic_77"))
            .build()

        try {
            client.newCall(req).execute().close()
            fail("Expected CloudflareChallengeException")
        } catch (e: CloudflareChallengeException) {
            assertEquals(403, e.statusCode)
            assertEquals("zscomic_77", e.sourceId)
            assertEquals(server.hostName, e.host)
        }
    }

    @Test
    fun detects503BodyMarkers() {
        server.enqueue(
            MockResponse()
                .setResponseCode(503)
                .setBody("<html><title>Just a moment...</title><script src='/cdn-cgi/__cf_chl_js'></script></html>"),
        )
        val req = Request.Builder().url(server.url("/detail")).build()

        try {
            client.newCall(req).execute().close()
            fail("Expected CloudflareChallengeException")
        } catch (e: CloudflareChallengeException) {
            assertEquals(503, e.statusCode)
            assertEquals(server.hostName, e.host)
        }
    }

    @Test
    fun passesNormal403And200Responses() {
        server.enqueue(MockResponse().setResponseCode(403).setBody("Access denied by app auth"))
        server.enqueue(MockResponse().setResponseCode(200).setBody("ok"))

        client.newCall(Request.Builder().url(server.url("/a")).build()).execute().use { res ->
            assertEquals(403, res.code)
        }
        client.newCall(Request.Builder().url(server.url("/b")).build()).execute().use { res ->
            assertEquals(200, res.code)
        }
    }
}
