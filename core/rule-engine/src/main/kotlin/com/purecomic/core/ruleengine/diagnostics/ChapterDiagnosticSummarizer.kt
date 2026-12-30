package com.purecomic.core.ruleengine.diagnostics

import com.purecomic.core.ruleengine.zscomic.dsl.JsonExtractor
import com.purecomic.core.ruleengine.zscomic.dto.ZsRuleJsonParser
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Generates compact, redacted structural summaries when Step 4 parses 0 chapters
 * so device diagnostics distinguish parser mismatches from empty server payloads.
 */
object ChapterDiagnosticSummarizer {

    fun summarizeEmptyChapters(
        chapterUrlRule: String,
        chapterListRule: String,
        body: String,
    ): String {
        val urlLabel = if (chapterUrlRule.isBlank()) "<复用详情体>" else chapterUrlRule.trim()
        val ruleLabel = chapterListRule.trim().ifBlank { "<空>" }
        val header = "chapterUrl=$urlLabel | rule=$ruleLabel"
        val cleaned = body.trimStart('\uFEFF').trim()
        if (cleaned.isEmpty()) {
            return "$header | body=<空>"
        }
        return if (JsonExtractor.looksLikeJson(cleaned)) {
            summarizeJson(header, cleaned)
        } else {
            val preview = cleaned.replace(WHITESPACE_REGEX, " ").take(240)
            "$header | bodyPreview=$preview"
        }
    }

    private fun summarizeJson(header: String, jsonText: String): String {
        val parsed: JsonElement = runCatching {
            ZsRuleJsonParser.json.parseToJsonElement(jsonText)
        }.getOrNull() ?: return "$header | bodyPreview=${jsonText.replace(WHITESPACE_REGEX, " ").take(200)}"

        val parts = mutableListOf(header)
        val rootObj = parsed as? JsonObject
        val dataObj = rootObj?.get("data") as? JsonObject
        val nestedDataObj = dataObj?.get("data") as? JsonObject

        rootObj?.let { parts.add("rootKeys=${it.keys.take(8).joinToString(",")}") }
        dataObj?.let { parts.add("dataKeys=${it.keys.take(8).joinToString(",")}") }
        nestedDataObj?.let { parts.add("data.dataKeys=${it.keys.take(10).joinToString(",")}") }

        val chapterSnippets = mutableListOf<String>()
        listOf(
            "" to rootObj,
            "data." to dataObj,
            "data.data." to nestedDataObj,
        ).forEach { (prefix, obj) ->
            obj?.entries?.forEach { (key, value) ->
                if (key.contains("chapter", ignoreCase = true)) {
                    val compact = value.toString().replace(WHITESPACE_REGEX, " ").take(160)
                    chapterSnippets.add("$prefix$key=$compact")
                }
            }
        }

        if (chapterSnippets.isNotEmpty()) {
            parts.add(chapterSnippets.joinToString("; "))
        } else {
            val fallbackObj = nestedDataObj ?: dataObj ?: parsed
            parts.add("snippet=${fallbackObj.toString().replace(WHITESPACE_REGEX, " ").take(180)}")
        }

        val combined = parts.joinToString(" | ")
        return if (combined.length > MAX_SUMMARY_LEN) combined.take(MAX_SUMMARY_LEN) + "..." else combined
    }

    private const val MAX_SUMMARY_LEN = 320
    private val WHITESPACE_REGEX = Regex("\\s+")
}
