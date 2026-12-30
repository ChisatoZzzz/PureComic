package com.purecomic.core.network

import com.purecomic.core.network.client.CfUserAgentAlignInterceptor
import com.purecomic.core.network.cookie.InMemoryCookiePersistenceStorage
import com.purecomic.core.network.cookie.PersistentCookieJar
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PersistentCookieJarTest {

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
    fun persistsCfClearanceAndForcesAlignedWebViewUserAgent() {
        val storage = InMemoryCookiePersistenceStorage()
        val jar = PersistentCookieJar(storage)
        val baseUrl = server.url("/").toString()
        val webViewUa = "Mozilla/5.0 (Linux; Android 14; PureComicTest) AppleWebKit/537.36 Chrome/136.0.0.0 Mobile Safari/537.36"

        val hasCf = jar.importFromWebViewCookieHeader(
            url = baseUrl,
            rawCookieHeader = "session=abc123; cf_clearance=token_xyz_999",
            userAgent = webViewUa,
        )
        assertTrue(hasCf)
        assertFalse(jar.importFromWebViewCookieHeader(baseUrl, "other=only", webViewUa))

        // Reload from storage to verify persistence.
        val reloadedJar = PersistentCookieJar(storage)
        assertEquals(webViewUa, reloadedJar.getHostUserAgent(server.hostName))

        server.enqueue(MockResponse().setResponseCode(200).setBody("ok"))
        val client = OkHttpClient.Builder()
            .cookieJar(reloadedJar)
            .addInterceptor(CfUserAgentAlignInterceptor(reloadedJar))
            .build()

        val req = Request.Builder()
            .url(server.url("/chapter/1"))
            .header("User-Agent", "WrongOkHttpDefaultUA/1.0")
            .build()
        client.newCall(req).execute().use { res ->
            assertEquals(200, res.code)
        }

        val recorded = server.takeRequest()
        assertEquals(webViewUa, recorded.getHeader("User-Agent"))
        val cookieHeader = recorded.getHeader("Cookie").orEmpty()
        assertTrue("Expected cf_clearance cookie, got: $cookieHeader", cookieHeader.contains("cf_clearance=token_xyz_999"))
        assertTrue(cookieHeader.contains("session=abc123"))
    }

    @Test
    fun normalLoginCookieDoesNotOverwriteDesktopUserAgent() {
        val storage = InMemoryCookiePersistenceStorage()
        val jar = PersistentCookieJar(storage)
        val baseUrl = server.url("/").toString()
        val mobileWebViewUa = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 Chrome/136.0.0.0 Mobile Safari/537.36"
        val desktopRuleUa = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        // Normal login cookie without cf_clearance must NOT bind mobile WebView UA.
        val hasCf = jar.importFromWebViewCookieHeader(
            url = baseUrl,
            rawCookieHeader = "session=login_ok; token=abc",
            userAgent = mobileWebViewUa,
        )
        assertFalse(hasCf)
        assertEquals(null, jar.getHostUserAgent(server.hostName))

        // Even if a stale UA existed from an older app version, without cf_clearance desktop UA is kept.
        jar.saveHostUserAgent(server.hostName, mobileWebViewUa)

        server.enqueue(MockResponse().setResponseCode(200).setBody("pc-page"))
        val client = OkHttpClient.Builder()
            .cookieJar(jar)
            .addInterceptor(CfUserAgentAlignInterceptor(jar))
            .build()

        val req1 = Request.Builder()
            .url(server.url("/comics?filter=all"))
            .header("User-Agent", desktopRuleUa)
            .build()
        client.newCall(req1).execute().use { res -> assertEquals(200, res.code) }

        val recorded1 = server.takeRequest()
        assertEquals(desktopRuleUa, recorded1.getHeader("User-Agent"))
        assertTrue(recorded1.getHeader("Cookie").orEmpty().contains("session=login_ok"))

        // Once cf_clearance is present, CfUserAgentAlignInterceptor aligns to the synced WebView UA.
        assertTrue(
            jar.importFromWebViewCookieHeader(
                url = baseUrl,
                rawCookieHeader = "cf_clearance=cf_token_123",
                userAgent = mobileWebViewUa,
            ),
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody("cf-ok"))
        client.newCall(req1).execute().use { res -> assertEquals(200, res.code) }
        val recorded2 = server.takeRequest()
        assertEquals(mobileWebViewUa, recorded2.getHeader("User-Agent"))
    }
}
