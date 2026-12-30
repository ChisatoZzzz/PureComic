package com.purecomic.core.ruleengine.diagnostics

import com.purecomic.core.domain.error.CloudflareChallengeException
import com.purecomic.core.domain.error.NetworkException
import com.purecomic.core.domain.model.ComicSource
import com.purecomic.core.domain.model.DiagnosticReport
import com.purecomic.core.domain.model.DiagnosticStepResult
import com.purecomic.core.domain.model.DiagnosticStepType
import com.purecomic.core.domain.network.DomainHttpClient
import com.purecomic.core.domain.network.HttpMethod
import com.purecomic.core.domain.network.HttpRequest

data class RequestTrace(
    val url: String,
    val statusCode: Int? = null,
    val bodyPreview: String = "",
)

interface TraceableComicSource {
    val lastRequestTrace: RequestTrace?
    val lastChapterDiagnostic: String? get() = null
    fun clearLastRequestTrace()
}

/**
 * Runs the unified 5-step health check contract against any [ComicSource]:
 * 1. Categories + first category listing
 * 2. Keyword search
 * 3. Comic detail fetch
 * 4. Chapter list validation
 * 5. First chapter image list + HEAD/Range image probe
 */
class SourceHealthChecker(
    private val httpClient: DomainHttpClient,
) {
    suspend fun diagnose(
        source: ComicSource,
        searchKeyword: String = DEFAULT_KEYWORD,
    ): DiagnosticReport {
        val steps = mutableListOf<DiagnosticStepResult>()
        val traceable = source as? TraceableComicSource

        // Step 1: Categories
        val step1 = runStep(DiagnosticStepType.CATEGORIES, traceable) {
            val tabs = source.getCategories()
            check(tabs.isNotEmpty()) { "Category list is empty" }
            val firstTab = tabs.first()
            val list = source.getCategoryComics(firstTab.url, page = 1)
            check(list.items.isNotEmpty()) { "First category '${firstTab.name}' returned 0 items" }
            StepOutput(
                requestUrl = traceable?.lastRequestTrace?.url.orEmpty(),
                httpStatusCode = traceable?.lastRequestTrace?.statusCode,
                snippet = sanitize("tabs=${tabs.size}, first='${firstTab.name}', items=${list.items.size}"),
            )
        }
        steps.add(step1)

        // Step 2: Search
        var firstComicId = ""
        val step2 = runStep(DiagnosticStepType.SEARCH, traceable) {
            val result = source.search(searchKeyword, page = 1)
            check(result.items.isNotEmpty()) { "Search '$searchKeyword' returned 0 items" }
            val first = result.items.first()
            firstComicId = first.id
            StepOutput(
                requestUrl = traceable?.lastRequestTrace?.url.orEmpty(),
                httpStatusCode = traceable?.lastRequestTrace?.statusCode,
                snippet = sanitize("query='$searchKeyword', items=${result.items.size}, first='${first.title}'"),
            )
        }
        steps.add(step2)
        if (!step2.passed || firstComicId.isBlank()) {
            return DiagnosticReport(source.id, source.name, steps, System.currentTimeMillis())
        }

        // Step 3: Detail
        var chaptersCount = 0
        var firstChapterPath = ""
        val step3 = runStep(DiagnosticStepType.DETAIL, traceable) {
            val detail = source.getDetail(firstComicId)
            check(detail.title.isNotBlank()) { "Detail title is blank for comicId=$firstComicId" }
            chaptersCount = detail.chapters.size
            firstChapterPath = detail.chapters.firstOrNull()?.path.orEmpty()
            StepOutput(
                requestUrl = traceable?.lastRequestTrace?.url.orEmpty(),
                httpStatusCode = traceable?.lastRequestTrace?.statusCode,
                snippet = sanitize("title='${detail.title}', cover=${detail.coverUrl.isNotBlank()}, introLen=${detail.intro.length}"),
            )
        }
        val detailTrace = traceable?.lastRequestTrace
        val chapterDiag = traceable?.lastChapterDiagnostic.orEmpty()
        steps.add(step3)
        if (!step3.passed) {
            return DiagnosticReport(source.id, source.name, steps, System.currentTimeMillis())
        }

        // Step 4: Chapters
        val step4Start = System.nanoTime()
        val step4 = if (chaptersCount > 0 && firstChapterPath.isNotBlank()) {
            DiagnosticStepResult(
                step = DiagnosticStepType.CHAPTERS,
                passed = true,
                durationMs = (System.nanoTime() - step4Start) / 1_000_000L,
                requestUrl = sanitize(detailTrace?.url.orEmpty(), maxLen = 300),
                httpStatusCode = detailTrace?.statusCode,
                responseSnippet = sanitize("chapters=$chaptersCount, firstPath='$firstChapterPath'"),
            )
        } else {
            val reason = if (chaptersCount <= 0) "Chapter list is empty" else "First chapter path is blank"
            val preview = if (chapterDiag.isNotEmpty()) {
                sanitize(chapterDiag, maxLen = 300)
            } else {
                sanitize(detailTrace?.bodyPreview?.replace("\\s+".toRegex(), " ")?.trim().orEmpty(), maxLen = 240)
            }
            DiagnosticStepResult(
                step = DiagnosticStepType.CHAPTERS,
                passed = false,
                durationMs = (System.nanoTime() - step4Start) / 1_000_000L,
                requestUrl = sanitize(detailTrace?.url.orEmpty(), maxLen = 300),
                httpStatusCode = detailTrace?.statusCode,
                responseSnippet = preview,
                errorMessage = reason,
            )
        }
        steps.add(step4)
        if (!step4.passed) {
            return DiagnosticReport(source.id, source.name, steps, System.currentTimeMillis())
        }

        // Step 5: First chapter image probe
        val step5 = runStep(DiagnosticStepType.FIRST_IMAGE, traceable) {
            val images = source.getChapterImages(firstComicId, firstChapterPath)
            check(images.isNotEmpty()) { "Chapter '$firstChapterPath' returned 0 images" }
            val rawFirst = images.first()
            val resolvedUrl = if (rawFirst.isLazy) source.resolveLazyImage(rawFirst.url) else rawFirst.url
            val headers = source.getImageHeaders(resolvedUrl)

            var probe = httpClient.execute(
                HttpRequest(url = resolvedUrl, method = HttpMethod.HEAD, headers = headers, sourceId = source.id),
            )
            if (probe.statusCode == 405) {
                val rangeHeaders = headers + ("Range" to "bytes=0-0")
                probe = httpClient.execute(
                    HttpRequest(url = resolvedUrl, method = HttpMethod.GET, headers = rangeHeaders, sourceId = source.id),
                )
            }

            val contentType = probe.header("Content-Type").orEmpty()
            check(probe.statusCode in listOf(200, 206)) {
                "Image probe failed with HTTP ${probe.statusCode} for ${sanitize(resolvedUrl)}"
            }
            check(contentType.lowercase().startsWith("image/")) {
                "Unexpected Content-Type '$contentType' for ${sanitize(resolvedUrl)}"
            }
            StepOutput(
                requestUrl = resolvedUrl,
                httpStatusCode = probe.statusCode,
                snippet = sanitize("images=${images.size}, contentType='$contentType'"),
            )
        }
        steps.add(step5)

        return DiagnosticReport(source.id, source.name, steps, System.currentTimeMillis())
    }

    private data class StepOutput(
        val requestUrl: String = "",
        val httpStatusCode: Int? = null,
        val snippet: String = "",
    )

    private suspend fun runStep(
        step: DiagnosticStepType,
        traceable: TraceableComicSource?,
        block: suspend () -> StepOutput,
    ): DiagnosticStepResult {
        traceable?.clearLastRequestTrace()
        val startNanos = System.nanoTime()
        return try {
            val output = block()
            val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L
            DiagnosticStepResult(
                step = step,
                passed = true,
                durationMs = elapsedMs,
                requestUrl = sanitize(output.requestUrl, maxLen = 300),
                httpStatusCode = output.httpStatusCode,
                responseSnippet = output.snippet,
            )
        } catch (e: Exception) {
            val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L
            val trace = traceable?.lastRequestTrace
            val cfChallenge = e as? CloudflareChallengeException
            val statusCode = (e as? NetworkException)?.statusCode ?: cfChallenge?.statusCode ?: trace?.statusCode
            val reqUrl = (e as? NetworkException)?.url ?: cfChallenge?.url ?: trace?.url.orEmpty()
            val bodyPreview = trace?.bodyPreview?.replace("\\s+".toRegex(), " ")?.trim().orEmpty()
            DiagnosticStepResult(
                step = step,
                passed = false,
                durationMs = elapsedMs,
                requestUrl = sanitize(reqUrl, maxLen = 300),
                httpStatusCode = statusCode,
                responseSnippet = if (bodyPreview.isNotEmpty()) sanitize(bodyPreview) else "",
                errorMessage = sanitize(e.message ?: e::class.simpleName.orEmpty()),
                stackTrace = sanitize(e.stackTraceToString(), maxLen = 600),
                cfChallenge = cfChallenge,
            )
        }
    }

    internal fun sanitize(text: String, maxLen: Int = 200): String {
        val masked = SENSITIVE_REGEX.replace(text) { match -> "${match.groupValues[1]}=<REDACTED>" }
        return if (masked.length > maxLen) masked.take(maxLen) + "..." else masked
    }

    private companion object {
        const val DEFAULT_KEYWORD = "海贼"
        val SENSITIVE_REGEX = Regex(
            "(?i)(cookie|authorization|token|cf_clearance|set-cookie)\\s*[:=]\\s*[^;,\\s&]+",
        )
    }
}
