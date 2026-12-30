package com.purecomic.core.ruleengine.zscomic.dsl

import com.jayway.jsonpath.Configuration
import com.jayway.jsonpath.JsonPath
import com.jayway.jsonpath.Option
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

object JsonExtractor {
    private val jsonPathConfig: Configuration = Configuration.defaultConfiguration()
        .addOptions(Option.SUPPRESS_EXCEPTIONS)

    private val serializer = Json { encodeDefaults = true }

    private fun cleanJson(text: String): String = text.trimStart('\uFEFF').trim()

    fun looksLikeJson(text: String): Boolean {
        val trimmed = cleanJson(text)
        return trimmed.startsWith("{") || trimmed.startsWith("[")
    }

    fun normalizePath(rawPath: String): String {
        val trimmed = rawPath.trim()
        if (trimmed.isEmpty()) return "$"
        val withRoot = when {
            trimmed.startsWith("$") -> trimmed
            trimmed.startsWith("[") -> "$$trimmed"
            trimmed.startsWith(".") -> "$$trimmed"
            else -> "$.$trimmed"
        }
        return withRoot.replace("$.[", "$[")
    }

    fun extractList(jsonText: String, rawPath: String): List<String> {
        val trimmed = cleanJson(jsonText)
        if (trimmed.isEmpty()) return emptyList()
        val path = normalizePath(rawPath)
        val primary = readList(trimmed, path)
        if (primary.isNotEmpty()) return primary
        if (path.contains("[0]")) {
            return readList(trimmed, path.replace("[0]", "[*]"))
        }
        return emptyList()
    }

    private fun readList(trimmedJson: String, path: String): List<String> {
        val result: Any? = runCatching {
            JsonPath.using(jsonPathConfig).parse(trimmedJson).read<Any?>(path)
        }.getOrNull() ?: return emptyList()

        return when (result) {
            is List<*> -> {
                val nonNull = result.filterNotNull()
                val flattened = if (nonNull.isNotEmpty() && nonNull.all { it is List<*> }) {
                    nonNull.flatMap { item -> (item as? List<*>).orEmpty() }
                } else {
                    result
                }
                flattened.mapNotNull { item -> item?.let(::valueToString)?.takeIf { it.isNotEmpty() } }
            }
            is Map<*, *> -> listOf(valueToString(result))
            else -> listOf(valueToString(result)).filter { it.isNotEmpty() }
        }
    }

    fun extractValue(jsonText: String, rawPath: String): String {
        val trimmed = cleanJson(jsonText)
        if (trimmed.isEmpty()) return ""
        val path = normalizePath(rawPath)

        // Raw scalar shortcut (e.g., parseImageUrl = "@json:$" receives a plain URL string).
        if (path == "$" && !looksLikeJson(trimmed) && !trimmed.startsWith("\"")) {
            return trimmed
        }

        val result: Any? = runCatching {
            JsonPath.using(jsonPathConfig).parse(trimmed).read<Any?>(path)
        }.getOrNull() ?: return ""

        return valueToString(result)
    }

    private fun valueToString(value: Any?): String = when (value) {
        null -> ""
        is String -> value
        is Double -> if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
        is Number, is Boolean -> value.toString()
        is Map<*, *>, is List<*> -> serializer.encodeToString(toJsonElement(value))
        else -> value.toString()
    }

    private fun toJsonElement(value: Any?): JsonElement = when (value) {
        null -> JsonNull
        is String -> JsonPrimitive(value)
        is Boolean -> JsonPrimitive(value)
        is Number -> JsonPrimitive(value)
        is Map<*, *> -> JsonObject(
            value.entries.associate { (k, v) -> k.toString() to toJsonElement(v) },
        )
        is List<*> -> JsonArray(value.map(::toJsonElement))
        else -> JsonPrimitive(value.toString())
    }
}
