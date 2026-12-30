package com.purecomic.core.ruleengine.zscomic.dsl

import com.purecomic.core.domain.network.HttpMethod
import com.purecomic.core.domain.network.HttpRequest
import com.purecomic.core.ruleengine.zscomic.dto.ZsRuleJsonParser
import com.purecomic.core.ruleengine.zscomic.sandbox.RhinoSandbox
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

class UrlTemplateEvaluator(
    private val sandbox: RhinoSandbox = RhinoSandbox(),
) {
    fun evaluate(
        ruleExpression: String,
        baseUrl: String,
        ruleHeaders: Map<String, String> = emptyMap(),
        variables: Map<String, String> = emptyMap(),
        extraScriptVars: Map<String, Any?> = emptyMap(),
    ): HttpRequest {
        var remaining = ruleExpression.trim()

        // 1. Strip trailing @header:{...} and merge (local overrides rule-level headers).
        val headerMatch = HEADER_SUFFIX_REGEX.find(remaining)
        val localHeaders = if (headerMatch != null) {
            remaining = remaining.substring(0, headerMatch.range.first).trim()
            ZsRuleJsonParser.parseHeaders(headerMatch.groupValues[1])
        } else {
            emptyMap()
        }
        var hasLocalUserAgent = localHeaders.keys.any { it.equals("User-Agent", ignoreCase = true) }
        val mergedHeaders = LinkedHashMap<String, String>(ruleHeaders.size + localHeaders.size)
        mergedHeaders.putAll(ruleHeaders)
        mergedHeaders.putAll(localHeaders)

        // 2. Parse HTTP method prefix (@get: / @post:).
        var method: HttpMethod? = null
        when {
            remaining.startsWith("@post:", ignoreCase = true) -> {
                method = HttpMethod.POST
                remaining = remaining.substring("@post:".length).trim()
            }
            remaining.startsWith("@get:", ignoreCase = true) -> {
                method = HttpMethod.GET
                remaining = remaining.substring("@get:".length).trim()
            }
        }

        // Expand composite {{categoryUrl}} first in case it introduces @post:/@get:, @body:, or @header:{...}.
        if (variables.containsKey("categoryUrl") && remaining.contains("{{categoryUrl}}")) {
            remaining = remaining.replace("{{categoryUrl}}", variables["categoryUrl"].orEmpty()).trim()
            HEADER_SUFFIX_REGEX.find(remaining)?.let { nestedHeader ->
                remaining = remaining.substring(0, nestedHeader.range.first).trim()
                val nestedHeaders = ZsRuleJsonParser.parseHeaders(nestedHeader.groupValues[1])
                if (nestedHeaders.keys.any { it.equals("User-Agent", ignoreCase = true) }) {
                    hasLocalUserAgent = true
                }
                mergedHeaders.putAll(nestedHeaders)
            }
            when {
                remaining.startsWith("@post:", ignoreCase = true) -> {
                    method = HttpMethod.POST
                    remaining = remaining.substring("@post:".length).trim()
                }
                remaining.startsWith("@get:", ignoreCase = true) -> {
                    method = HttpMethod.GET
                    remaining = remaining.substring("@get:".length).trim()
                }
            }
        }

        // 3. Split optional @body:<payload> from URL part.
        val bodyIdx = remaining.indexOf("@body:", ignoreCase = true)
        val urlTemplate: String
        val rawBodyTemplate: String?
        if (bodyIdx >= 0) {
            urlTemplate = remaining.substring(0, bodyIdx).trim()
            rawBodyTemplate = remaining.substring(bodyIdx + "@body:".length)
        } else {
            urlTemplate = remaining
            rawBodyTemplate = null
        }

        val scriptVars = HashMap<String, Any?>(variables.size + extraScriptVars.size)
        scriptVars.putAll(extraScriptVars)
        variables.forEach { (key, value) ->
            scriptVars[key] = if (key == "page") value.toIntOrNull() ?: value else value
        }
        val urlEncodedKey = variables["key"]?.let { rawKey ->
            URLEncoder.encode(rawKey, StandardCharsets.UTF_8.name()).replace("+", "%20")
        }

        // 4. Iteratively expand URL template variables and inline {{<zsjs>...</zsjs>}} blocks.
        val templateHadSingleLeadingSlash = urlTemplate.startsWith("/") && !urlTemplate.startsWith("//")
        var expandedUrl = expandTemplate(
            input = urlTemplate,
            variables = variables,
            encodedKey = urlEncodedKey,
            scriptVars = scriptVars,
        )
        // Avoid turning `/{{path}}` + `/chapter/1` into protocol-relative `//chapter/1`.
        if (templateHadSingleLeadingSlash && expandedUrl.startsWith("//")) {
            expandedUrl = "/" + expandedUrl.trimStart('/')
        }
        expandedUrl = DOUBLE_PERCENT_REGEX.replace(expandedUrl, "%$1")
        val qIdx = expandedUrl.indexOf('?')
        if (qIdx >= 0) {
            val basePart = expandedUrl.substring(0, qIdx)
            val queryPart = expandedUrl.substring(qIdx).replace(" ", "%20")
            expandedUrl = basePart + queryPart
        }

        // 5. Expand optional POST body and infer Content-Type.
        val finalBody: String?
        val inferredContentType: String?
        if (rawBodyTemplate != null) {
            val isJsonBody = rawBodyTemplate.trimStart().let { it.startsWith("{") || it.startsWith("[") }
            val bodyKey = if (isJsonBody) {
                variables["key"]?.let(::escapeJsonString)
            } else {
                urlEncodedKey
            }
            val expandedBody = expandTemplate(
                input = rawBodyTemplate,
                variables = variables,
                encodedKey = bodyKey,
                scriptVars = scriptVars,
            )
            finalBody = if (isJsonBody) expandedBody else DOUBLE_PERCENT_REGEX.replace(expandedBody, "%$1")
            val explicitContentType = mergedHeaders.entries
                .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
                ?.value
            inferredContentType = explicitContentType ?: if (isJsonBody) {
                "application/json; charset=utf-8"
            } else {
                "application/x-www-form-urlencoded; charset=utf-8"
            }
        } else {
            finalBody = null
            inferredContentType = mergedHeaders.entries
                .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
                ?.value
        }

        val finalMethod = when {
            method != null -> method
            finalBody != null -> HttpMethod.POST
            else -> HttpMethod.GET
        }

        // 6. Resolve relative paths against baseUrl.
        val resolvedUrl = resolveUrl(baseUrl, expandedUrl)

        // 7. Switch mobile rule-level UA to desktop UA when jumping from m.* baseUrl to www.* target.
        val resolvedHost = extractHost(resolvedUrl)
        val baseHost = extractHost(baseUrl)
        if (!hasLocalUserAgent && resolvedHost.startsWith("www.") && baseHost.startsWith("m.")) {
            val uaEntry = mergedHeaders.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
            if (uaEntry != null && (uaEntry.value.contains("Mobile", ignoreCase = true) ||
                    uaEntry.value.contains("Android", ignoreCase = true))
            ) {
                mergedHeaders.remove(uaEntry.key)
                mergedHeaders["User-Agent"] = DESKTOP_USER_AGENT
            }
        }

        return HttpRequest(
            url = resolvedUrl,
            method = finalMethod,
            headers = mergedHeaders,
            body = finalBody,
            contentType = inferredContentType,
        )
    }

    private fun expandTemplate(
        input: String,
        variables: Map<String, String>,
        encodedKey: String?,
        scriptVars: Map<String, Any?>,
    ): String {
        var current = input
        for (pass in 0 until MAX_TEMPLATE_PASSES) {
            val previous = current
            if (variables.containsKey("categoryUrl")) {
                current = current.replace("{{categoryUrl}}", variables["categoryUrl"].orEmpty())
            }
            variables.forEach { (varName, varValue) ->
                if (varName == "categoryUrl" || varName == "key") return@forEach
                current = current.replace("{{$varName}}", varValue)
            }
            if (encodedKey != null) {
                current = current.replace("{{key}}", encodedKey)
            }
            current = INLINE_ZSJS_REGEX.replace(current) { matchResult ->
                sandbox.eval(
                    script = matchResult.groupValues[1],
                    variables = scriptVars,
                    zsData = scriptVars,
                )
            }
            if (current == previous || !current.contains("{{")) break
        }
        return current
    }

    private fun escapeJsonString(raw: String): String = buildString(raw.length) {
        for (ch in raw) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
    }

    private fun extractHost(url: String): String =
        runCatching { URI(url).host?.lowercase().orEmpty() }.getOrDefault("")

    fun resolveUrl(baseUrl: String, targetUrl: String): String {
        val trimmed = targetUrl.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed
        }
        if (trimmed.startsWith("//")) {
            val scheme = baseUrl.substringBefore("://", missingDelimiterValue = "https")
            return "$scheme:$trimmed"
        }
        val cleanBase = baseUrl.trim().trimEnd('/')
        if (cleanBase.isEmpty()) return trimmed
        return if (trimmed.startsWith("/")) {
            "$cleanBase$trimmed"
        } else {
            "$cleanBase/$trimmed"
        }
    }

    private companion object {
        const val MAX_TEMPLATE_PASSES = 3
        const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        val DOUBLE_PERCENT_REGEX = Regex("%%([0-9a-fA-F]{2})")
        val HEADER_SUFFIX_REGEX = Regex("@header:(\\{[\\s\\S]*\\})\\s*$", RegexOption.IGNORE_CASE)
        val INLINE_ZSJS_REGEX = Regex("\\{\\{\\s*<zsjs>([\\s\\S]*?)</zsjs>\\s*\\}\\}", RegexOption.IGNORE_CASE)
    }
}
