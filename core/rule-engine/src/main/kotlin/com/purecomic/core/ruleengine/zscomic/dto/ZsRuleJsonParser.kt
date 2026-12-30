package com.purecomic.core.ruleengine.zscomic.dto

import com.purecomic.core.domain.error.RuleParseException
import com.purecomic.core.domain.model.CategoryTab
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object ZsRuleJsonParser {
    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    fun parseRules(rawJson: String): List<ZsComicRuleDto> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return emptyList()
        return try {
            when (val element = json.parseToJsonElement(trimmed)) {
                is JsonArray -> element.mapNotNull { item ->
                    runCatching { json.decodeFromJsonElement<ZsComicRuleDto>(item) }.getOrNull()
                }
                is JsonObject -> listOf(json.decodeFromJsonElement<ZsComicRuleDto>(element))
                else -> throw RuleParseException(
                    sourceId = "subscription",
                    field = "root",
                    message = "Expected JSON array or object for custom rules",
                )
            }
        } catch (e: RuleParseException) {
            throw e
        } catch (e: Exception) {
            throw RuleParseException(
                sourceId = "subscription",
                field = "root",
                message = "Failed to parse rule JSON: ${e.message}",
                cause = e,
            )
        }
    }

    fun parseHeaders(rawHeaders: String): Map<String, String> {
        val trimmed = rawHeaders.trim()
        if (trimmed.isEmpty()) return emptyMap()
        return runCatching {
            val obj = json.parseToJsonElement(trimmed).jsonObject
            buildMap {
                obj.forEach { (key, value) ->
                    val strVal = when (value) {
                        is JsonNull -> ""
                        is JsonPrimitive -> value.content
                        else -> value.toString()
                    }
                    if (key.isNotBlank() && strVal.isNotBlank()) {
                        put(key.trim(), strVal)
                    }
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun parseCategoryList(rawCategoryList: String): List<CategoryTab> {
        val trimmed = rawCategoryList.trim()
        if (trimmed.isEmpty()) return emptyList()
        return runCatching {
            val array = json.parseToJsonElement(trimmed) as? JsonArray ?: return@runCatching emptyList()
            array.mapNotNull { element ->
                runCatching {
                    val obj = element.jsonObject
                    val name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
                    val url = obj["categoryUrl"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
                    if (name.isNotEmpty() && url.isNotEmpty()) {
                        CategoryTab(name = name, url = url)
                    } else {
                        null
                    }
                }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }
}
