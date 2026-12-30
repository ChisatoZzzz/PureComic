package com.purecomic.core.ruleengine.zscomic.sandbox

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

/**
 * Global `zscomic` bridge object exposed inside Rhino scripts.
 * Method names MUST stay stable for ZSComic rule compatibility (and R8 `-keep` rules).
 */
class ZsComicBridge(
    private val sandbox: RhinoSandbox,
    private val deadlineNanos: Long,
) {
    fun match(regex: String?, text: String?): String = match(regex, text, 0)

    fun match(regex: String?, text: String?, group: Int): String {
        if (regex.isNullOrEmpty() || text.isNullOrEmpty()) return ""
        return runCatching {
            // Match standard Java Pattern.compile behavior (no implicit DOT_MATCHES_ALL)
            // so greedy `.*` does not swallow trailing script tags across lines.
            val found = Regex(regex).find(text) ?: return ""
            if (group in found.groupValues.indices) found.groupValues[group] else ""
        }.getOrDefault("")
    }

    fun matchList(regex: String?, input: Any?, group: Int, valueIndex: Int): String =
        ZsComicTextHelpers.matchList(regex, ZsComicTextHelpers.toSafeString(input), group, valueIndex)

    fun matchImgToJson(regex: String?, html: Any?): String =
        ZsComicTextHelpers.matchImgToJson(regex, ZsComicTextHelpers.toSafeString(html), 0, null)

    fun matchImgToJson(regex: String?, html: Any?, group: Int): String =
        ZsComicTextHelpers.matchImgToJson(regex, ZsComicTextHelpers.toSafeString(html), group, null)

    fun matchImgToJson(regex: String?, html: Any?, group: Int, filterOrPrefix: String?): String =
        ZsComicTextHelpers.matchImgToJson(regex, ZsComicTextHelpers.toSafeString(html), group, filterOrPrefix)

    /**
     * Extracts a path segment from an href or full URL:
     * 1. Strips scheme+host (`https://...`), query (`?...`), and fragment (`#...`).
     * 2. Trims leading/trailing slashes and splits by `/`, ignoring empty segments.
     * 3. Supports non-negative indices and negative indices (from the end).
     * 4. Strips trailing `.html` / `.htm` extension (case-insensitive) from the chosen segment.
     */
    fun splitHref(href: String?, index: Int): String {
        if (href.isNullOrBlank()) return ""
        val withoutOrigin = ORIGIN_REGEX.replace(href.trim(), "")
        val pathOnly = withoutOrigin.substringBefore('?').substringBefore('#').trim('/')
        if (pathOnly.isEmpty()) return ""
        val segments = pathOnly.split('/').filter { it.isNotEmpty() }
        if (segments.isEmpty()) return ""
        val resolvedIndex = if (index < 0) segments.size + index else index
        if (resolvedIndex !in segments.indices) return ""
        return HTML_EXT_REGEX.replace(segments[resolvedIndex], "")
    }

    fun split(str: Any?, sep: String?): Array<String> {
        val text = ZsComicTextHelpers.toSafeString(str)
        if (text.isEmpty() || sep.isNullOrEmpty()) return emptyArray()
        return text.split(sep).dropLastWhile { it.isEmpty() }.toTypedArray()
    }

    fun split(str: Any?, sep: String?, index: Int): String {
        val text = ZsComicTextHelpers.toSafeString(str)
        if (text.isEmpty() || sep.isNullOrEmpty()) return ""
        val parts = text.split(sep).dropLastWhile { it.isEmpty() }
        if (parts.isEmpty()) return ""
        val resolvedIndex = if (index < 0) parts.size + index else index
        return if (resolvedIndex in parts.indices) parts[resolvedIndex] else ""
    }

    fun splitToJson(str: String?, separator: String?): String {
        if (str.isNullOrBlank()) return "[]"
        val parts = if (separator.isNullOrEmpty()) {
            listOf(str.trim())
        } else {
            str.split(separator).map { it.trim() }.filter { it.isNotEmpty() }
        }
        return Json.encodeToString(JsonArray(parts.map { JsonPrimitive(it) }))
    }

    fun trim(data: Any?): String =
        ZsComicTextHelpers.trim(ZsComicTextHelpers.toSafeString(data), null)

    fun trim(data: Any?, chars: Any?): String =
        ZsComicTextHelpers.trim(
            ZsComicTextHelpers.toSafeString(data),
            ZsComicTextHelpers.toSafeString(chars).takeIf { it.isNotEmpty() },
        )

    fun substring(data: Any?, start: Int): String =
        ZsComicTextHelpers.substring(ZsComicTextHelpers.toSafeString(data), start, null)

    fun substring(data: Any?, start: Int, end: Int): String =
        ZsComicTextHelpers.substring(ZsComicTextHelpers.toSafeString(data), start, end)

    fun replace(data: Any?, target: Any?, replacement: Any?): String =
        ZsComicTextHelpers.replace(
            ZsComicTextHelpers.toSafeString(data),
            ZsComicTextHelpers.toSafeString(target),
            ZsComicTextHelpers.toSafeString(replacement),
        )

    fun replaceByRegex(data: Any?, regex: Any?, replacement: Any?): String =
        ZsComicTextHelpers.replaceByRegex(
            ZsComicTextHelpers.toSafeString(data),
            ZsComicTextHelpers.toSafeString(regex),
            ZsComicTextHelpers.toSafeString(replacement),
        )

    fun unicodeToCn(data: Any?): String =
        ZsComicTextHelpers.unicodeToCn(ZsComicTextHelpers.toSafeString(data))

    fun urlEncode(key: Any?): String =
        ZsComicTextHelpers.urlEncode(ZsComicTextHelpers.toSafeString(key), null)

    fun urlEncode(key: Any?, charset: Any?): String =
        ZsComicTextHelpers.urlEncode(
            ZsComicTextHelpers.toSafeString(key),
            ZsComicTextHelpers.toSafeString(charset).takeIf { it.isNotBlank() },
        )

    fun evalDecrypt(packedJs: String?, varName: String?): String {
        if (packedJs.isNullOrBlank() || varName.isNullOrBlank()) return ""
        val sanitizedScript = extractBalancedEvalCall(packedJs)
        val remainingMs = ((deadlineNanos - System.nanoTime()) / 1_000_000L).coerceAtLeast(1L)
        return sandbox.evalAndExtractVar(
            script = sanitizedScript,
            varName = varName,
            timeoutMs = remainingMs,
            deadlineNanos = deadlineNanos,
        )
    }

    internal fun extractBalancedEvalCall(raw: String): String =
        ZsComicTextHelpers.extractBalancedEvalCall(raw)

    fun hexToBytes(hex: String?): ByteArray = ZsComicCryptoHelpers.hexToBytes(hex)

    fun base64Decode(input: String?): String = ZsComicCryptoHelpers.base64Decode(input)

    fun hexStringToBase64String(hexStr: Any?): String =
        ZsComicCryptoHelpers.hexStringToBase64String(ZsComicTextHelpers.toSafeString(hexStr))

    fun aesDecryptCBCPKCS7IV(cipherText: String?, key: String?, iv: String?): String =
        ZsComicCryptoHelpers.aesDecryptCBCPKCS7IV(cipherText, key, iv)

    fun des3EncodeCBC(data: Any?, key: String?, iv: String?): String =
        ZsComicCryptoHelpers.des3EncodeCBC(ZsComicTextHelpers.toSafeString(data), key, iv)

    fun des3DecodeCBC(cipherText: String?, key: String?, iv: String?): String =
        ZsComicCryptoHelpers.des3DecodeCBC(cipherText, key, iv)

    fun md532Lower(plainText: Any?): String = md532Lower(plainText, "")

    fun md532Lower(plainText: Any?, salt: Any?): String =
        ZsComicCryptoHelpers.md5Hex(
            ZsComicTextHelpers.toSafeString(plainText),
            ZsComicTextHelpers.toSafeString(salt),
        )

    fun md532Upper(plainText: Any?): String = md532Upper(plainText, "")

    fun md532Upper(plainText: Any?, salt: Any?): String =
        md532Lower(plainText, salt).uppercase()

    fun md516Lower(plainText: Any?): String = md516Lower(plainText, "")

    fun md516Lower(plainText: Any?, salt: Any?): String =
        md532Lower(plainText, salt).substring(8, 24)

    fun md516Upper(plainText: Any?): String = md516Upper(plainText, "")

    fun md516Upper(plainText: Any?, salt: Any?): String =
        md516Lower(plainText, salt).uppercase()

    fun getCurrentDateTime(): String =
        ZsComicTextHelpers.getCurrentDateTime(ZsComicTextHelpers.DEFAULT_DATE_PATTERN)

    fun getCurrentDateTime(format: Any?): String =
        ZsComicTextHelpers.getCurrentDateTime(ZsComicTextHelpers.toSafeString(format))

    fun dateTimeFormat(timestamp: Any?): String =
        dateTimeFormat(timestamp, ZsComicTextHelpers.DEFAULT_DATE_PATTERN)

    fun dateTimeFormat(timestamp: Any?, pattern: String?): String {
        val rawNumber = ZsComicTextHelpers.parseTimestampLong(timestamp) ?: return ""
        val millis = if (rawNumber in -9_999_999_999L..9_999_999_999L) rawNumber * 1_000L else rawNumber
        return ZsComicTextHelpers.formatEpochMillis(millis, pattern, ZsComicTextHelpers.DEFAULT_DATE_PATTERN)
    }

    fun dateTimeFormat(dateTime: Any?, fromFormat: String?, toFormat: String?): String =
        ZsComicTextHelpers.formatDateTimeString(
            ZsComicTextHelpers.toSafeString(dateTime),
            fromFormat,
            toFormat,
        )

    fun stampToTimeBySecond(timestamp: Any?): String =
        stampToTimeBySecond(timestamp, ZsComicTextHelpers.SHORT_DATE_PATTERN)

    fun stampToTimeBySecond(timestamp: Any?, pattern: String?): String {
        val seconds = ZsComicTextHelpers.parseTimestampLong(timestamp) ?: return ""
        return ZsComicTextHelpers.formatEpochMillis(seconds * 1_000L, pattern, ZsComicTextHelpers.SHORT_DATE_PATTERN)
    }

    fun stampToTimeByMillisecond(timestamp: Any?): String =
        stampToTimeByMillisecond(timestamp, ZsComicTextHelpers.SHORT_DATE_PATTERN)

    fun stampToTimeByMillisecond(timestamp: Any?, pattern: String?): String {
        val millis = ZsComicTextHelpers.parseTimestampLong(timestamp) ?: return ""
        return ZsComicTextHelpers.formatEpochMillis(millis, pattern, ZsComicTextHelpers.SHORT_DATE_PATTERN)
    }

    private companion object {
        val ORIGIN_REGEX = Regex("^https?://[^/]+", RegexOption.IGNORE_CASE)
        val HTML_EXT_REGEX = Regex("\\.html?$", RegexOption.IGNORE_CASE)
    }
}
