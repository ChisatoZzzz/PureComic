package com.purecomic.core.ruleengine

import com.purecomic.core.domain.network.DomainHttpClient
import com.purecomic.core.domain.network.HttpRequest
import com.purecomic.core.domain.network.HttpResponse
import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.security.Security
import javax.crypto.Cipher

object TestCryptoProvider {
    @Synchronized
    fun ensureBouncyCastleRegistered() {
        val hasPkcs7 = runCatching {
            Cipher.getInstance("AES/CBC/PKCS7Padding")
        }.isSuccess
        if (!hasPkcs7 && Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(BouncyCastleProvider())
        }
    }
}

fun loadSampleRedactedJson(): String {
    val stream = TestCryptoProvider::class.java.getResourceAsStream("/rule_sample_fixture.json")
        ?: error("Cannot locate test resource /rule_sample_fixture.json")
    return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
}

class MockHttpClient(
    private val handler: suspend (HttpRequest) -> HttpResponse,
) : DomainHttpClient {
    val recordedRequests = mutableListOf<HttpRequest>()

    override suspend fun execute(request: HttpRequest): HttpResponse {
        recordedRequests.add(request)
        return handler(request)
    }
}
