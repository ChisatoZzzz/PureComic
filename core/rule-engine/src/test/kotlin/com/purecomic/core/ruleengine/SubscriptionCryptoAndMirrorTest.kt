package com.purecomic.core.ruleengine

import com.purecomic.core.domain.error.NetworkException
import com.purecomic.core.domain.error.RuleParseException
import com.purecomic.core.domain.network.HttpResponse
import com.purecomic.core.ruleengine.zscomic.crypto.SubscriptionDecryptor
import com.purecomic.core.ruleengine.zscomic.crypto.SubscriptionFetcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.net.SocketTimeoutException

class SubscriptionCryptoAndMirrorTest {

    companion object {
        private const val DEFAULT_KEY = "test_key_16bytes"
        private const val DEFAULT_IV = "test_iv_16_bytes"
        private const val CUSTOM_KEY = "custom_key_16chr"
        private const val CUSTOM_IV = "custom_iv_16_chr"

        @JvmStatic
        @BeforeClass
        fun setUpCrypto() {
            TestCryptoProvider.ensureBouncyCastleRegistered()
        }
    }

    @Test
    fun decryptsPlaintextAndAesEncryptedPayloadsWithDefaultAndCustomKeys() {
        val sampleJson = loadSampleRedactedJson()
        val decryptor = SubscriptionDecryptor(defaultKey = DEFAULT_KEY, defaultIv = DEFAULT_IV)

        // Plaintext JSON array passthrough
        val plainRules = decryptor.decryptRules(sampleJson)
        assertEquals(2, plainRules.size)

        // Default key/IV encrypted payload
        val defaultCipher = decryptor.encryptPayload(sampleJson)
        val decryptedDefault = decryptor.decryptRules(defaultCipher)
        assertEquals(2, decryptedDefault.size)
        assertEquals("示例图源A", decryptedDefault[0].sourceName)

        // Custom key/IV override
        val customCipher = decryptor.encryptPayload(sampleJson, key = CUSTOM_KEY, iv = CUSTOM_IV)
        val decryptedCustom = decryptor.decryptRules(customCipher, key = CUSTOM_KEY, iv = CUSTOM_IV)
        assertEquals(2, decryptedCustom.size)
        assertEquals("示例图源B", decryptedCustom[1].sourceName)
    }

    @Test
    fun fallsBackToJsDelivrMirrorWhenGitHubRawTimesOut() = runTest {
        val primaryUrl = "https://raw.githubusercontent.com/example-org/comic-rules/main/rules.enc"
        val expectedMirror = "https://cdn.jsdelivr.net/gh/example-org/comic-rules@main/rules.enc"
        val decryptor = SubscriptionDecryptor(defaultKey = DEFAULT_KEY, defaultIv = DEFAULT_IV)
        val encryptedBody = decryptor.encryptPayload(loadSampleRedactedJson())

        val mockHttp = MockHttpClient { req ->
            when (req.url) {
                primaryUrl -> throw SocketTimeoutException("Connect timed out")
                expectedMirror -> HttpResponse(req.url, 200, body = encryptedBody)
                else -> HttpResponse(req.url, 404)
            }
        }
        val fetcher = SubscriptionFetcher(mockHttp, decryptor)
        val result = fetcher.fetch(primaryUrl)

        assertEquals(expectedMirror, result.resolvedUrl)
        assertEquals(2, result.rules.size)
        assertEquals(1, result.failedAttempts.size)
        assertEquals(primaryUrl, result.failedAttempts.first().url)
        assertTrue(result.failedAttempts.first().reason.contains("timed out"))
        assertEquals(listOf(primaryUrl, expectedMirror), mockHttp.recordedRequests.map { it.url })
    }

    @Test
    fun supportsCustomProxyMirrorPrefixAndAggregatesAllFailures() = runTest {
        val primaryUrl = "https://raw.githubusercontent.com/example-org/comic-rules/main/rules.json"
        val proxyPrefix = "https://mirror.example/"
        val expectedProxyUrl = "$proxyPrefix$primaryUrl"
        val expectedJsDelivr = "https://cdn.jsdelivr.net/gh/example-org/comic-rules@main/rules.json"

        val sampleJson = loadSampleRedactedJson()
        val mockSuccess = MockHttpClient { req ->
            if (req.url == expectedProxyUrl) {
                HttpResponse(req.url, 200, body = sampleJson)
            } else {
                HttpResponse(req.url, 502, body = "Bad Gateway")
            }
        }
        val fetcherSuccess = SubscriptionFetcher(mockSuccess)
        val result = fetcherSuccess.fetch(primaryUrl, mirrorUrls = listOf(proxyPrefix))
        assertEquals(expectedProxyUrl, result.resolvedUrl)
        assertEquals(2, result.rules.size)

        val mockAllFail = MockHttpClient { req -> HttpResponse(req.url, 503, body = "Unavailable") }
        val fetcherFail = SubscriptionFetcher(mockAllFail)
        val thrown = runCatching {
            fetcherFail.fetch(primaryUrl, mirrorUrls = listOf(proxyPrefix))
        }.exceptionOrNull()
        assertTrue(thrown is NetworkException)
        assertTrue(thrown!!.message.orEmpty().contains(primaryUrl))
        assertTrue(thrown.message.orEmpty().contains(expectedProxyUrl))
        assertTrue(thrown.message.orEmpty().contains(expectedJsDelivr))
    }

    @Test
    fun doesNotRetryMirrorsWhenPrimaryReturns200ButDecryptionFails() = runTest {
        val primaryUrl = "https://raw.githubusercontent.com/example-org/comic-rules/main/rules.enc"
        val decryptor = SubscriptionDecryptor(defaultKey = DEFAULT_KEY, defaultIv = DEFAULT_IV)
        val encryptedBody = decryptor.encryptPayload(loadSampleRedactedJson())

        val mockHttp = MockHttpClient { req ->
            HttpResponse(req.url, 200, body = encryptedBody)
        }
        val fetcherWithoutKey = SubscriptionFetcher(mockHttp, SubscriptionDecryptor())
        val thrown = runCatching {
            fetcherWithoutKey.fetch(primaryUrl)
        }.exceptionOrNull()

        assertTrue("Expected RuleParseException, got $thrown", thrown is RuleParseException)
        assertEquals(1, mockHttp.recordedRequests.size)
        assertEquals(primaryUrl, mockHttp.recordedRequests.first().url)
    }
}
