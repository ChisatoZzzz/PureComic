package com.purecomic.core.ruleengine.zscomic.crypto

import com.purecomic.core.domain.error.NetworkException
import com.purecomic.core.domain.network.DomainHttpClient
import com.purecomic.core.domain.network.HttpRequest
import com.purecomic.core.ruleengine.zscomic.dto.ZsComicRuleDto
import com.purecomic.core.ruleengine.zscomic.dto.ZsRuleJsonParser

data class MirrorAttemptFailure(
    val url: String,
    val reason: String,
)

data class SubscriptionFetchResult(
    val resolvedUrl: String,
    val rawJson: String,
    val rules: List<ZsComicRuleDto>,
    val failedAttempts: List<MirrorAttemptFailure>,
)

class SubscriptionFetcher(
    private val httpClient: DomainHttpClient,
    private val decryptor: SubscriptionDecryptor = SubscriptionDecryptor(),
) {
    fun buildCandidateUrls(
        primaryUrl: String,
        mirrorUrls: List<String> = emptyList(),
        enableBuiltInGithubMirrors: Boolean = true,
    ): List<String> {
        val candidates = LinkedHashSet<String>()
        val trimmedPrimary = primaryUrl.trim()
        if (trimmedPrimary.isNotEmpty()) {
            candidates.add(trimmedPrimary)
        }

        mirrorUrls.forEach { rawMirror ->
            val mirror = rawMirror.trim()
            if (mirror.isEmpty()) return@forEach
            val resolved = when {
                mirror.contains("{url}") -> mirror.replace("{url}", trimmedPrimary)
                mirror.endsWith("/") && trimmedPrimary.startsWith("http", ignoreCase = true) -> {
                    "$mirror$trimmedPrimary"
                }
                else -> mirror
            }
            candidates.add(resolved)
        }

        if (enableBuiltInGithubMirrors) {
            toJsDelivrMirror(trimmedPrimary)?.let { candidates.add(it) }
        }

        return candidates.toList()
    }

    suspend fun fetch(
        primaryUrl: String,
        mirrorUrls: List<String> = emptyList(),
        enableBuiltInGithubMirrors: Boolean = true,
        key: String? = null,
        iv: String? = null,
    ): SubscriptionFetchResult {
        val candidates = buildCandidateUrls(
            primaryUrl = primaryUrl,
            mirrorUrls = mirrorUrls,
            enableBuiltInGithubMirrors = enableBuiltInGithubMirrors,
        )
        if (candidates.isEmpty()) {
            throw NetworkException(
                url = primaryUrl,
                message = "No candidate subscription URLs available",
            )
        }

        // Phase A: HTTP fetch across primary + mirrors (retry ONLY on network / HTTP failures).
        val failures = mutableListOf<MirrorAttemptFailure>()
        var fetchedUrl: String? = null
        var fetchedBody: String? = null
        for (candidateUrl in candidates) {
            try {
                val response = httpClient.execute(HttpRequest(url = candidateUrl))
                if (!response.isSuccessful) {
                    failures.add(MirrorAttemptFailure(candidateUrl, "HTTP ${response.statusCode}"))
                    continue
                }
                if (response.body.isBlank()) {
                    failures.add(MirrorAttemptFailure(candidateUrl, "Empty response body"))
                    continue
                }
                fetchedUrl = candidateUrl
                fetchedBody = response.body
                break
            } catch (e: Exception) {
                failures.add(MirrorAttemptFailure(candidateUrl, e.message ?: e::class.simpleName.orEmpty()))
            }
        }

        if (fetchedUrl == null || fetchedBody == null) {
            val summary = failures.joinToString("; ") { "${it.url} -> ${it.reason}" }
            throw NetworkException(
                url = primaryUrl,
                message = "All ${candidates.size} subscription endpoints failed: $summary",
            )
        }

        // Phase B: Local decryption & JSON parsing — never retry mirrors on bad Key/IV or malformed payload.
        val plainJson = decryptor.decryptToJson(fetchedBody, key = key, iv = iv)
        val rules = ZsRuleJsonParser.parseRules(plainJson)
        return SubscriptionFetchResult(
            resolvedUrl = fetchedUrl,
            rawJson = plainJson,
            rules = rules,
            failedAttempts = failures.toList(),
        )
    }

    private fun toJsDelivrMirror(url: String): String? {
        val match = GITHUB_RAW_REGEX.matchEntire(url) ?: return null
        val (owner, repo, branch, path) = match.destructured
        return "https://cdn.jsdelivr.net/gh/$owner/$repo@$branch/$path"
    }

    private companion object {
        val GITHUB_RAW_REGEX = Regex(
            "^https://raw\\.githubusercontent\\.com/([^/]+)/([^/]+)/(?:refs/heads/)?([^/]+)/(.+)$",
        )
    }
}
