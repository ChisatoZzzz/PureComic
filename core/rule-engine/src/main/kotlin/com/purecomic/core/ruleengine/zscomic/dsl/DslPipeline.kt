package com.purecomic.core.ruleengine.zscomic.dsl

import com.purecomic.core.ruleengine.zscomic.sandbox.RhinoSandbox
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/**
 * Implements the strict ZSComic DSL evaluation pipeline:
 * 1. Strip trailing `<zsjs>...</zsjs>` post-processing script.
 * 2. Split by `@or:` and pick the first non-empty branch.
 * 3. Apply optional `@reverse:` prefix per branch or `@and:` segment.
 * 4. Split branch by `@and:` to concatenate lists/values across segments.
 * 5. Run `@css:<selector>@<attr>`, `@css:<sel>@<attr>@json:<path>`, or `@json:<path>`.
 * 6. Execute `<zsjs>` with `zsdata.<field>` and top-level `<field>` injected.
 */
class DslPipeline(
    private val sandbox: RhinoSandbox = RhinoSandbox(),
) {
    data class ParsedRule(
        val expression: String,
        val postScript: String?,
    )

    data class ParsedSegment(
        val reverse: Boolean,
        val mode: BranchMode,
        val query: String,
        val jsonQuery: String? = null,
    )

    data class ParsedBranch(
        val reverse: Boolean,
        val segments: List<ParsedSegment>,
    )

    enum class BranchMode { CSS, JSON, CSS_JSON, LITERAL }

    fun splitPostScript(rule: String): ParsedRule {
        val trimmed = rule.trim()
        val match = TRAILING_ZSJS_REGEX.find(trimmed) ?: return ParsedRule(trimmed, null)
        val expr = trimmed.substring(0, match.range.first).trim()
        val script = match.groupValues[1].trim()
        return ParsedRule(expr, script.ifEmpty { null })
    }

    fun splitBranches(expression: String): List<ParsedBranch> {
        if (expression.isBlank()) return emptyList()
        var lastMode: BranchMode? = null
        return expression.split(OR_SEPARATOR)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { rawBranch ->
                var branch = rawBranch
                var branchReverse = false
                if (branch.startsWith(REVERSE_PREFIX, ignoreCase = true)) {
                    branchReverse = true
                    branch = branch.substring(REVERSE_PREFIX.length).trim()
                }
                val segments = branch.split(AND_SEPARATOR)
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .map { rawSeg ->
                        val parsed = parseSegment(rawSeg, defaultMode = lastMode)
                        when (parsed.mode) {
                            BranchMode.CSS -> lastMode = BranchMode.CSS
                            BranchMode.JSON -> lastMode = BranchMode.JSON
                            BranchMode.CSS_JSON -> lastMode = BranchMode.CSS
                            BranchMode.LITERAL -> Unit
                        }
                        parsed
                    }
                ParsedBranch(reverse = branchReverse, segments = segments)
            }
    }

    private fun parseSegment(rawSegment: String, defaultMode: BranchMode?): ParsedSegment {
        var seg = rawSegment
        var reverse = false
        if (seg.startsWith(REVERSE_PREFIX, ignoreCase = true)) {
            reverse = true
            seg = seg.substring(REVERSE_PREFIX.length).trim()
        }
        return when {
            seg.startsWith(CSS_PREFIX, ignoreCase = true) -> {
                val rest = seg.substring(CSS_PREFIX.length).trim()
                val jsonIdx = rest.indexOf(JSON_PREFIX, ignoreCase = true)
                if (jsonIdx >= 0) {
                    ParsedSegment(
                        reverse = reverse,
                        mode = BranchMode.CSS_JSON,
                        query = rest.substring(0, jsonIdx).trim(),
                        jsonQuery = rest.substring(jsonIdx + JSON_PREFIX.length).trim(),
                    )
                } else {
                    ParsedSegment(
                        reverse = reverse,
                        mode = BranchMode.CSS,
                        query = rest,
                    )
                }
            }
            seg.startsWith(JSON_PREFIX, ignoreCase = true) -> ParsedSegment(
                reverse = reverse,
                mode = BranchMode.JSON,
                query = seg.substring(JSON_PREFIX.length).trim(),
            )
            defaultMode == BranchMode.CSS || defaultMode == BranchMode.JSON -> ParsedSegment(
                reverse = reverse,
                mode = defaultMode,
                query = seg,
            )
            else -> ParsedSegment(
                reverse = reverse,
                mode = BranchMode.LITERAL,
                query = seg,
            )
        }
    }

    fun usesJsonPipeline(rule: String): Boolean {
        if (rule.isBlank()) return false
        val parsed = splitPostScript(rule)
        return splitBranches(parsed.expression).any { branch ->
            branch.segments.any { it.mode == BranchMode.JSON }
        }
    }

    fun hasCssJsonBranch(rule: String): Boolean {
        if (rule.isBlank()) return false
        val parsed = splitPostScript(rule)
        return splitBranches(parsed.expression).any { branch ->
            branch.segments.any { it.mode == BranchMode.CSS_JSON }
        }
    }

    fun extractCssJsonList(root: Element, rule: String): List<String> {
        if (rule.isBlank()) return emptyList()
        val parsed = splitPostScript(rule)
        val branches = splitBranches(parsed.expression)
        for (branch in branches) {
            val combined = mutableListOf<String>()
            for (seg in branch.segments) {
                if (seg.mode != BranchMode.CSS_JSON) continue
                val rawAttr = CssExtractor.extractValue(root, seg.query)
                if (rawAttr.isEmpty()) continue
                val items = JsonExtractor.extractList(rawAttr, seg.jsonQuery.orEmpty())
                combined.addAll(if (seg.reverse) items.reversed() else items)
            }
            if (combined.isNotEmpty()) {
                return if (branch.reverse) combined.reversed() else combined
            }
        }
        return emptyList()
    }

    fun extractHtmlElements(root: Element, rule: String): List<Element> {
        if (rule.isBlank()) return emptyList()
        val parsed = splitPostScript(rule)
        val branches = splitBranches(parsed.expression)
        for (branch in branches) {
            val combined = mutableListOf<Element>()
            for (seg in branch.segments) {
                if (seg.mode != BranchMode.CSS) continue
                val elements = CssExtractor.selectElements(root, seg.query)
                combined.addAll(if (seg.reverse) elements.reversed() else elements)
            }
            if (combined.isNotEmpty()) {
                return if (branch.reverse) combined.reversed() else combined
            }
        }
        return emptyList()
    }

    fun extractHtmlField(
        root: Element,
        rule: String,
        fieldName: String,
        extraVars: Map<String, Any?> = emptyMap(),
    ): String {
        if (rule.isBlank()) return ""
        val parsed = splitPostScript(rule)
        val branches = splitBranches(parsed.expression)
        var extracted = ""
        for (branch in branches) {
            val candidate = branch.segments.mapNotNull { seg ->
                when (seg.mode) {
                    BranchMode.CSS -> CssExtractor.extractValue(root, seg.query)
                    BranchMode.CSS_JSON -> {
                        val rawAttr = CssExtractor.extractValue(root, seg.query)
                        if (rawAttr.isEmpty()) "" else JsonExtractor.extractValue(rawAttr, seg.jsonQuery.orEmpty())
                    }
                    BranchMode.JSON -> ""
                    BranchMode.LITERAL -> seg.query
                }.takeIf { it.isNotEmpty() }
            }.joinToString("")
            if (candidate.isNotEmpty()) {
                extracted = candidate
                break
            }
        }
        return applyPostScript(extracted, parsed.postScript, fieldName, extraVars)
    }

    fun extractJsonList(
        jsonText: String,
        rule: String,
        extraVars: Map<String, Any?> = emptyMap(),
    ): List<String> {
        if (rule.isBlank()) return emptyList()
        val parsed = splitPostScript(rule)
        val branches = splitBranches(parsed.expression)
        if (parsed.postScript != null) {
            if (!JsonExtractor.looksLikeJson(jsonText)) {
                val vars = HashMap<String, Any?>(extraVars.size + 1).apply {
                    putAll(extraVars)
                    put("zshtml", jsonText)
                }
                val scriptOut = sandbox.eval(script = parsed.postScript, variables = vars, zsData = vars)
                return extractJsonListFromBranches(scriptOut, branches)
            }
            val firstJsonSeg = branches.asSequence()
                .flatMap { it.segments.asSequence() }
                .firstOrNull { it.mode == BranchMode.JSON }
            val extracted = if (firstJsonSeg != null) {
                JsonExtractor.extractValue(jsonText, firstJsonSeg.query)
            } else {
                jsonText
            }
            val vars = HashMap<String, Any?>(extraVars.size + 4).apply {
                putAll(extraVars)
                put("zshtml", jsonText)
                put("data", extracted)
                put("result", extracted)
                put("list", extracted)
            }
            val scriptOut = sandbox.eval(script = parsed.postScript, variables = vars, zsData = vars)
            val result = JsonExtractor.extractList(scriptOut, "$")
            return if (branches.any { it.reverse }) result.reversed() else result
        }
        return extractJsonListFromBranches(jsonText, branches)
    }

    private fun extractJsonListFromBranches(jsonText: String, branches: List<ParsedBranch>): List<String> {
        for (branch in branches) {
            val combined = mutableListOf<String>()
            for (seg in branch.segments) {
                if (seg.mode != BranchMode.JSON) continue
                val items = JsonExtractor.extractList(jsonText, seg.query)
                combined.addAll(if (seg.reverse) items.reversed() else items)
            }
            if (combined.isNotEmpty()) {
                return if (branch.reverse) combined.reversed() else combined
            }
        }
        return emptyList()
    }

    fun extractJsonField(
        jsonText: String,
        rule: String,
        fieldName: String,
        extraVars: Map<String, Any?> = emptyMap(),
    ): String {
        if (rule.isBlank()) return ""
        val parsed = splitPostScript(rule)
        val branches = splitBranches(parsed.expression)
        if (parsed.postScript != null && !JsonExtractor.looksLikeJson(jsonText)) {
            val vars = HashMap<String, Any?>(extraVars.size + 2).apply {
                putAll(extraVars)
                put("zshtml", jsonText)
                put(fieldName, jsonText)
            }
            val scriptOut = sandbox.eval(script = parsed.postScript, variables = vars, zsData = vars)
            val hasNonRootJsonPath = branches.any { b ->
                b.segments.any { it.mode == BranchMode.JSON && it.query.isNotBlank() && it.query != "$" }
            }
            return if (hasNonRootJsonPath && JsonExtractor.looksLikeJson(scriptOut)) {
                extractJsonScalarFromBranches(scriptOut, branches)
            } else {
                scriptOut
            }
        }
        val extracted = extractJsonScalarFromBranches(jsonText, branches)
        return applyPostScript(extracted, parsed.postScript, fieldName, extraVars)
    }

    private fun extractJsonScalarFromBranches(jsonText: String, branches: List<ParsedBranch>): String {
        for (branch in branches) {
            val candidate = branch.segments.mapNotNull { seg ->
                when (seg.mode) {
                    BranchMode.JSON -> JsonExtractor.extractValue(jsonText, seg.query)
                    BranchMode.CSS, BranchMode.CSS_JSON -> ""
                    BranchMode.LITERAL -> seg.query
                }.takeIf { it.isNotEmpty() }
            }.joinToString("")
            if (candidate.isNotEmpty()) return candidate
        }
        return ""
    }

    /**
     * Special image pipeline supporting HTML -> JSON (`@json:$<zsjs>...</zsjs>`),
     * JSON -> script transform, and CSS -> JSON (`@css:<sel>@<attr>@json:<path>`).
     */
    fun extractImageList(
        responseBody: String,
        parseImageListRule: String,
        parseImageUrlRule: String,
        extraVars: Map<String, Any?> = emptyMap(),
    ): List<String> {
        if (parseImageListRule.isBlank()) return emptyList()
        val parsed = splitPostScript(parseImageListRule)
        val branches = splitBranches(parsed.expression)

        val rawItems: List<String> = when {
            hasCssJsonBranch(parseImageListRule) -> {
                val doc = Jsoup.parse(responseBody)
                extractCssJsonList(doc, parseImageListRule)
            }
            branches.isNotEmpty() && branches.first().segments.firstOrNull()?.mode == BranchMode.JSON -> {
                val jsonSource = if (parsed.postScript != null) {
                    if (!JsonExtractor.looksLikeJson(responseBody)) {
                        val vars = HashMap<String, Any?>(extraVars.size + 1).apply {
                            putAll(extraVars)
                            put("zshtml", responseBody)
                        }
                        sandbox.eval(script = parsed.postScript, variables = vars, zsData = vars)
                    } else {
                        val firstJsonSeg = branches.first().segments.first { it.mode == BranchMode.JSON }
                        val extracted = JsonExtractor.extractValue(responseBody, firstJsonSeg.query)
                        val vars = HashMap<String, Any?>(extraVars.size + 4).apply {
                            putAll(extraVars)
                            put("zshtml", responseBody)
                            put("imglist", extracted)
                            put("data", extracted)
                            put("result", extracted)
                        }
                        val scriptResult = sandbox.eval(script = parsed.postScript, variables = vars, zsData = vars)
                        val extractedList = JsonExtractor.extractList(scriptResult, "$")
                        val ordered = if (branches.first().reverse) extractedList.reversed() else extractedList
                        return mapImageUrls(ordered, parseImageUrlRule, extraVars)
                    }
                } else {
                    responseBody
                }
                extractJsonList(jsonSource, parsed.expression)
            }
            else -> {
                val doc = Jsoup.parse(responseBody)
                val elements = extractHtmlElements(doc, parseImageListRule)
                if (parseImageUrlRule.isBlank()) {
                    return elements.mapNotNull { el ->
                        el.attr("src").ifBlank { el.attr("data-src") }.takeIf { it.isNotBlank() }
                    }
                } else {
                    return elements.mapNotNull { el ->
                        extractHtmlField(el, parseImageUrlRule, "imgurl", extraVars).takeIf { it.isNotBlank() }
                    }
                }
            }
        }

        return mapImageUrls(rawItems, parseImageUrlRule, extraVars)
    }

    private fun mapImageUrls(
        rawItems: List<String>,
        parseImageUrlRule: String,
        extraVars: Map<String, Any?>,
    ): List<String> {
        if (parseImageUrlRule.isBlank()) return rawItems.filter { it.isNotBlank() }
        return rawItems.mapNotNull { item ->
            val vars = HashMap<String, Any?>(extraVars.size + 2).apply {
                putAll(extraVars)
                put("imgurl", item)
                put("url", item)
            }
            extractJsonField(
                jsonText = item,
                rule = parseImageUrlRule,
                fieldName = "imgurl",
                extraVars = vars,
            ).takeIf { it.isNotBlank() }
        }
    }

    private fun applyPostScript(
        value: String,
        postScript: String?,
        fieldName: String,
        extraVars: Map<String, Any?>,
    ): String {
        if (postScript == null) return value
        val zsData = HashMap<String, Any?>(extraVars.size + 1)
        zsData.putAll(extraVars)
        zsData[fieldName] = value

        val topVars = HashMap<String, Any?>(extraVars.size + 1)
        topVars.putAll(extraVars)
        topVars[fieldName] = value

        return sandbox.eval(
            script = postScript,
            variables = topVars,
            zsData = zsData,
        )
    }

    private companion object {
        const val OR_SEPARATOR = "@or:"
        const val AND_SEPARATOR = "@and:"
        const val REVERSE_PREFIX = "@reverse:"
        const val CSS_PREFIX = "@css:"
        const val JSON_PREFIX = "@json:"
        val TRAILING_ZSJS_REGEX = Regex("<zsjs>([\\s\\S]*?)</zsjs>\\s*$", RegexOption.IGNORE_CASE)
    }
}