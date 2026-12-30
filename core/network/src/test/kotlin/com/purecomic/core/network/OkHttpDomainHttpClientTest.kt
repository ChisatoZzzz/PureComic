package com.purecomic.core.network

import com.purecomic.core.domain.network.HttpMethod
import com.purecomic.core.domain.network.HttpRequest
import com.purecomic.core.network.client.OkHttpDomainHttpClient
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.net.ssl.SSLHandshakeException

class OkHttpDomainHttpClientTest {

    @Test
    fun fallsBackToOriginalHttpWhenHttpsUpgradeThrowsSslHandshakeException() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(200).setBody("http-fallback-ok"))
            val attemptedSchemes = mutableListOf<String>()
            val okHttp = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val req = chain.request()
                    attemptedSchemes.add(req.url.scheme)
                    if (req.url.isHttps) {
                        throw SSLHandshakeException("Chain validation failed")
                    }
                    chain.proceed(req)
                }
                .build()

            val client = OkHttpDomainHttpClient(okHttp)
            val originalUrl = server.url("/comic/1").toString()
            val response = client.execute(HttpRequest(url = originalUrl))

            assertEquals(200, response.statusCode)
            assertEquals("http-fallback-ok", response.body)
            assertTrue("Expected final URL to stay http://, got ${response.url}", response.url.startsWith("http://"))
            assertEquals(listOf("https", "http"), attemptedSchemes)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun executesPostWithFormAndJsonBodyAndPreservesContentType() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(200).setBody("form-ok"))
            server.enqueue(MockResponse().setResponseCode(200).setBody("json-ok"))
            // Reject https upgrade locally so MockWebServer only receives clean plaintext HTTP POSTs.
            val okHttp = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    if (chain.request().url.isHttps) {
                        throw SSLHandshakeException("Local mock server is HTTP-only")
                    }
                    chain.proceed(chain.request())
                }
                .build()
            val client = OkHttpDomainHttpClient(okHttp)
            val formResp = client.execute(
                HttpRequest(
                    url = server.url("/pager.ashx").toString(),
                    method = HttpMethod.POST,
                    body = "t=3&pageindex=1&title=abc",
                    contentType = "application/x-www-form-urlencoded; charset=utf-8",
                ),
            )
            val jsonResp = client.execute(
                HttpRequest(
                    url = server.url("/search").toString(),
                    method = HttpMethod.POST,
                    headers = mapOf("Content-Type" to "application/json; charset=utf-8"),
                    body = """{"keyword":"abc"}""",
                ),
            )
            assertEquals("form-ok", formResp.body)
            assertEquals("json-ok", jsonResp.body)

            val recordedForm = server.takeRequest()
            assertEquals("POST", recordedForm.method)
            assertEquals("t=3&pageindex=1&title=abc", recordedForm.body.readUtf8())
            assertTrue(recordedForm.getHeader("Content-Type").orEmpty().contains("application/x-www-form-urlencoded"))

            val recordedJson = server.takeRequest()
            assertEquals("POST", recordedJson.method)
            assertEquals("""{"keyword":"abc"}""", recordedJson.body.readUtf8())
            assertTrue(recordedJson.getHeader("Content-Type").orEmpty().contains("application/json"))
        } finally {
            server.shutdown()
        }
    }
}
