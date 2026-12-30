package com.purecomic.core.ruleengine.zscomic.sandbox

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.mozilla.javascript.Scriptable
import org.mozilla.javascript.Undefined
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

internal object ZsComicTextHelpers {
    const val DEFAULT_DATE_PATTERN = "yyyy-MM-dd HH:mm:ss"
    const val SHORT_DATE_PATTERN = "yyyy-MM-dd"

    private val UNICODE_ESCAPE_REGEX = Regex("\\\\u([0-9a-fA-F]{4})")

    fun toSafeString(value: Any?): String = when {
        value == null || Undefined.isUndefined(value) || value === Scriptable.NOT_FOUND -> ""
        value is String && value == "undefined" -> ""
        value is Double && value % 1.0 == 0.0 -> value.toLong().toString()
        else -> value.toString()
    }

    fun trim(data: String, chars: String?): String {
        if (data.isEmpty()) return ""
        if (chars.isNullOrEmpty()) return data.trim()
        val charSet = chars.toSet()
        return data.trim { it in charSet }
    }

    fun substring(data: String, start: Int, end: Int?): String {
        if (data.isEmpty()) return ""
        val len = data.length
        val resolvedStart = (if (start < 0) len + start else start).coerceIn(0, len)
        val resolvedEnd = if (end == null) {
            len
        } else {
            (if (end < 0) len + end else end).coerceIn(0, len)
        }
        if (resolvedStart >= resolvedEnd) return ""
        return data.substring(resolvedStart, resolvedEnd)
    }

    fun replace(data: String, target: String, replacement: String): String {
        if (data.isEmpty() || target.isEmpty()) return data
        return data.replace(target, replacement)
    }

    fun replaceByRegex(data: String, regex: String, replacement: String): String {
        if (data.isEmpty() || regex.isEmpty()) return data
        return runCatching { Regex(regex).replace(data, replacement) }.getOrDefault(data)
    }

    fun unicodeToCn(data: String): String {
        if (data.isEmpty() || !data.contains("\\u")) return data
        return UNICODE_ESCAPE_REGEX.replace(data) { m ->
            m.groupValues[1].toInt(16).toChar().toString()
        }
    }

    fun urlEncode(key: String, charset: String?): String {
        if (key.isEmpty()) return ""
        val enc = charset?.takeIf { it.isNotBlank() } ?: StandardCharsets.UTF_8.name()
        return runCatching { URLEncoder.encode(key, enc) }.getOrDefault(
            runCatching { URLEncoder.encode(key, StandardCharsets.UTF_8.name()) }.getOrDefault(key),
        )
    }

    fun matchList(regex: String?, text: String, group: Int, valueIndex: Int): String {
        if (regex.isNullOrEmpty() || text.isEmpty()) return ""
        return runCatching {
            val all = Regex(regex).findAll(text).mapNotNull { m ->
                if (group in m.groupValues.indices) m.groupValues[group] else null
            }.toList()
            if (all.isEmpty()) return ""
            val resolved = if (valueIndex < 0) all.size + valueIndex else valueIndex
            if (resolved in all.indices) all[resolved] else ""
        }.getOrDefault("")
    }

    fun matchImgToJson(regex: String?, text: String, group: Int, filterOrPrefix: String?): String {
        if (regex.isNullOrEmpty() || text.isEmpty()) return "[]"
        val fp = filterOrPrefix?.trim().orEmpty()
        val matches = runCatching {
            Regex(regex).findAll(text).mapNotNull { m ->
                if (group !in m.groupValues.indices) return@mapNotNull null
                val raw = m.groupValues[group].trim()
                if (raw.isEmpty()) return@mapNotNull null
                when {
                    fp.isEmpty() -> raw
                    fp.contains("://") -> when {
                        raw.startsWith("http://", ignoreCase = true) ||
                            raw.startsWith("https://", ignoreCase = true) -> raw
                        raw.startsWith("//") -> "${fp.substringBefore("://")}:$raw"
                        else -> "${fp.trimEnd('/')}/${raw.trimStart('/')}"
                    }
                    else -> raw.takeIf { it.contains(fp, ignoreCase = true) }
                }
            }.toList()
        }.getOrDefault(emptyList())
        return Json.encodeToString(JsonArray(matches.map { JsonPrimitive(it) }))
    }

    fun getCurrentDateTime(format: String?): String = runCatching {
        val pattern = format?.takeIf { it.isNotBlank() } ?: DEFAULT_DATE_PATTERN
        DateTimeFormatter.ofPattern(pattern).withZone(ZoneId.systemDefault()).format(Instant.now())
    }.getOrDefault("")

    fun formatDateTimeString(dateTime: String, fromFormat: String?, toFormat: String?): String {
        if (dateTime.isBlank()) return ""
        val targetPattern = toFormat?.takeIf { it.isNotBlank() } ?: DEFAULT_DATE_PATTERN
        val srcPattern = fromFormat?.takeIf { it.isNotBlank() } ?: DEFAULT_DATE_PATTERN
        val zone = ZoneId.systemDefault()
        return runCatching {
            val outFmt = DateTimeFormatter.ofPattern(targetPattern)
            val inFmt = DateTimeFormatter.ofPattern(srcPattern)
            runCatching { LocalDateTime.parse(dateTime.trim(), inFmt).format(outFmt) }
                .recoverCatching { ZonedDateTime.parse(dateTime.trim(), inFmt).withZoneSameInstant(zone).format(outFmt) }
                .recoverCatching { LocalDate.parse(dateTime.trim(), inFmt).atStartOfDay().format(outFmt) }
                .recoverCatching {
                    val epoch = parseTimestampLong(dateTime) ?: error("Not a timestamp")
                    val millis = if (epoch in -9_999_999_999L..9_999_999_999L) epoch * 1_000L else epoch
                    formatEpochMillis(millis, targetPattern, DEFAULT_DATE_PATTERN)
                }
                .getOrDefault("")
        }.getOrDefault("")
    }

    fun formatEpochMillis(millis: Long, pattern: String?, fallbackPattern: String): String =
        runCatching {
            DateTimeFormatter.ofPattern(
                pattern?.takeIf { it.isNotBlank() } ?: fallbackPattern,
            ).withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(millis))
        }.getOrDefault("")

    fun parseTimestampLong(timestamp: Any?): Long? = when (timestamp) {
        is Number -> timestamp.toLong()
        is String -> timestamp.trim().toLongOrNull() ?: timestamp.trim().toDoubleOrNull()?.toLong()
        else -> null
    }

    /**
     * JS-string-aware balanced parenthesis extractor for `eval(...)`.
     * Discards trailing HTML/JS accidentally captured by greedy regex rules like `eval\\(.*\\)`.
     */
    fun extractBalancedEvalCall(raw: String): String {
        val evalStart = raw.indexOf("eval(")
        if (evalStart < 0) return raw
        val openParen = evalStart + 4
        var depth = 0
        var i = openParen
        var inSingle = false
        var inDouble = false
        var inTemplate = false
        var inLineComment = false
        var inBlockComment = false

        while (i < raw.length) {
            val ch = raw[i]
            val next = if (i + 1 < raw.length) raw[i + 1] else '\u0000'
            when {
                inLineComment -> if (ch == '\n') inLineComment = false
                inBlockComment -> if (ch == '*' && next == '/') {
                    inBlockComment = false
                    i++
                }
                inSingle -> when (ch) {
                    '\\' -> i++
                    '\'' -> inSingle = false
                }
                inDouble -> when (ch) {
                    '\\' -> i++
                    '"' -> inDouble = false
                }
                inTemplate -> when (ch) {
                    '\\' -> i++
                    '`' -> inTemplate = false
                }
                else -> when {
                    ch == '/' && next == '/' -> {
                        inLineComment = true
                        i++
                    }
                    ch == '/' && next == '*' -> {
                        inBlockComment = true
                        i++
                    }
                    ch == '\'' -> inSingle = true
                    ch == '"' -> inDouble = true
                    ch == '`' -> inTemplate = true
                    ch == '(' -> depth++
                    ch == ')' -> {
                        depth--
                        if (depth == 0) {
                            return raw.substring(evalStart, i + 1)
                        }
                    }
                }
            }
            i++
        }
        return raw.substring(evalStart)
    }
}
