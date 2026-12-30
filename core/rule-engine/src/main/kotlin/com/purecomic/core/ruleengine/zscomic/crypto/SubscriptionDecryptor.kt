package com.purecomic.core.ruleengine.zscomic.crypto

import com.purecomic.core.domain.error.RuleParseException
import com.purecomic.core.ruleengine.zscomic.dto.ZsComicRuleDto
import com.purecomic.core.ruleengine.zscomic.dto.ZsRuleJsonParser
import java.nio.charset.StandardCharsets
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class SubscriptionDecryptor(
    private val defaultKey: String = "",
    private val defaultIv: String = "",
) {
    fun decryptToJson(
        rawPayload: String,
        key: String? = null,
        iv: String? = null,
    ): String {
        val trimmed = rawPayload.trim()
        if (trimmed.isEmpty()) {
            throw RuleParseException("subscription", "payload", "Subscription payload is empty")
        }
        if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
            return trimmed
        }

        val effectiveKey = key?.takeIf { it.isNotEmpty() } ?: defaultKey
        val effectiveIv = iv?.takeIf { it.isNotEmpty() } ?: defaultIv
        if (effectiveKey.isEmpty() || effectiveIv.isEmpty()) {
            throw RuleParseException(
                sourceId = "subscription",
                field = "key/iv",
                message = "Encrypted subscription requires AES key and IV",
            )
        }

        return try {
            val cipherBytes = decodeFlexibleBase64(trimmed)
            val keyBytes = normalizeAes128Bytes(effectiveKey, "key")
            val ivBytes = normalizeAes128Bytes(effectiveIv, "iv")
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(keyBytes, "AES"),
                IvParameterSpec(ivBytes),
            )
            String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8).trim()
        } catch (e: RuleParseException) {
            throw e
        } catch (e: Exception) {
            throw RuleParseException(
                sourceId = "subscription",
                field = "payload",
                message = "Failed to decrypt subscription payload: ${e.message}",
                cause = e,
            )
        }
    }

    fun decryptRules(
        rawPayload: String,
        key: String? = null,
        iv: String? = null,
    ): List<ZsComicRuleDto> {
        val plainJson = decryptToJson(rawPayload, key, iv)
        return ZsRuleJsonParser.parseRules(plainJson)
    }

    fun encryptPayload(
        plainJson: String,
        key: String? = null,
        iv: String? = null,
    ): String {
        val effectiveKey = key?.takeIf { it.isNotEmpty() } ?: defaultKey
        val effectiveIv = iv?.takeIf { it.isNotEmpty() } ?: defaultIv
        val keyBytes = normalizeAes128Bytes(effectiveKey, "key")
        val ivBytes = normalizeAes128Bytes(effectiveIv, "iv")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(keyBytes, "AES"),
            IvParameterSpec(ivBytes),
        )
        val encrypted = cipher.doFinal(plainJson.toByteArray(StandardCharsets.UTF_8))
        return Base64.getEncoder().encodeToString(encrypted)
    }

    private fun normalizeAes128Bytes(value: String, label: String): ByteArray {
        val bytes = value.toByteArray(StandardCharsets.UTF_8)
        if (bytes.size != 16 && bytes.size != 24 && bytes.size != 32) {
            throw RuleParseException(
                sourceId = "subscription",
                field = label,
                message = "Invalid AES $label length: expected 16/24/32 bytes, got ${bytes.size}",
            )
        }
        return if (label == "iv" && bytes.size != 16) {
            throw RuleParseException(
                sourceId = "subscription",
                field = label,
                message = "Invalid AES IV length: expected 16 bytes, got ${bytes.size}",
            )
        } else {
            bytes
        }
    }

    internal companion object {
        const val TRANSFORMATION = "AES/CBC/PKCS7Padding"

        fun decodeFlexibleBase64(input: String): ByteArray {
            val cleaned = input
                .replace("\\s+".toRegex(), "")
                .replace('-', '+')
                .replace('_', '/')
            val padded = when (cleaned.length % 4) {
                2 -> "$cleaned=="
                3 -> "$cleaned="
                else -> cleaned
            }
            return Base64.getDecoder().decode(padded)
        }
    }
}
