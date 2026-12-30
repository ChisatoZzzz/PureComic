package com.purecomic.core.ruleengine.zscomic.sandbox

import com.purecomic.core.ruleengine.zscomic.crypto.SubscriptionDecryptor
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.DESedeKeySpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

internal object ZsComicCryptoHelpers {
    private val HEX_REGEX = Regex("^[0-9a-fA-F]+$")

    fun hexToBytes(hex: String?): ByteArray {
        if (hex.isNullOrBlank()) return ByteArray(0)
        val clean = hex.replace("\\s+".toRegex(), "")
        if (clean.length % 2 != 0) {
            throw IllegalArgumentException("Hex string must have even length, got ${clean.length}")
        }
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    fun base64Decode(input: String?): String {
        if (input.isNullOrBlank()) return ""
        return String(SubscriptionDecryptor.decodeFlexibleBase64(input), StandardCharsets.UTF_8)
    }

    fun hexStringToBase64String(hexStr: String): String {
        val clean = hexStr.replace("\\s+".toRegex(), "")
        if (clean.isEmpty()) return ""
        return runCatching {
            Base64.getEncoder().encodeToString(hexToBytes(clean))
        }.getOrDefault("")
    }

    fun aesDecryptCBCPKCS7IV(cipherText: String?, key: String?, iv: String?): String {
        if (cipherText.isNullOrBlank() || key.isNullOrBlank() || iv.isNullOrBlank()) return ""
        val cipherBytes = decodeCipherBytes(cipherText)
        val keyBytes = decodeKeyOrIvBytes(key, expectedHexLengths = setOf(32, 48, 64))
        val ivBytes = decodeKeyOrIvBytes(iv, expectedHexLengths = setOf(32))
        val cipher = Cipher.getInstance(SubscriptionDecryptor.TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(keyBytes, "AES"),
            IvParameterSpec(ivBytes),
        )
        return String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
    }

    fun des3EncodeCBC(plainText: String, key: String?, iv: String?): String {
        if (plainText.isEmpty() || key.isNullOrBlank() || iv.isNullOrBlank()) return ""
        return runCatching {
            val cipher = Cipher.getInstance("DESede/CBC/PKCS5Padding")
            cipher.init(
                Cipher.ENCRYPT_MODE,
                buildDes3Key(key),
                IvParameterSpec(padBytes(iv, 8)),
            )
            Base64.getEncoder().encodeToString(cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8)))
        }.getOrDefault("")
    }

    fun des3DecodeCBC(cipherText: String?, key: String?, iv: String?): String {
        if (cipherText.isNullOrBlank() || key.isNullOrBlank() || iv.isNullOrBlank()) return ""
        val cipherBytes = decodeCipherBytes(cipherText)
        val cipher = Cipher.getInstance("DESede/CBC/PKCS5Padding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            buildDes3Key(key),
            IvParameterSpec(padBytes(iv, 8)),
        )
        return String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
    }

    fun md5Hex(plainText: String, salt: String = ""): String {
        val bytes = (plainText + salt).toByteArray(StandardCharsets.UTF_8)
        val digest = MessageDigest.getInstance("MD5").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            if (v < 0x10) sb.append('0')
            sb.append(v.toString(16))
        }
        return sb.toString()
    }

    private fun buildDes3Key(key: String) =
        SecretKeyFactory.getInstance("DESede").generateSecret(DESedeKeySpec(padBytes(key, 24)))

    private fun padBytes(raw: String, size: Int): ByteArray {
        val src = raw.toByteArray(StandardCharsets.UTF_8)
        val out = ByteArray(size)
        src.copyInto(out, destinationOffset = 0, endIndex = minOf(src.size, size))
        return out
    }

    private fun decodeCipherBytes(input: String): ByteArray {
        val cleaned = input.trim()
        return if (cleaned.length % 2 == 0 && HEX_REGEX.matches(cleaned) && cleaned.length >= 32) {
            hexToBytes(cleaned)
        } else {
            SubscriptionDecryptor.decodeFlexibleBase64(cleaned)
        }
    }

    private fun decodeKeyOrIvBytes(value: String, expectedHexLengths: Set<Int>): ByteArray {
        val trimmed = value.trim()
        return if (trimmed.length in expectedHexLengths && HEX_REGEX.matches(trimmed)) {
            hexToBytes(trimmed)
        } else {
            trimmed.toByteArray(StandardCharsets.UTF_8)
        }
    }
}
