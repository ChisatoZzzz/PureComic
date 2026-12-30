package com.purecomic.core.data.backup

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Encrypts and decrypts backup JSON payloads using PBKDF2WithHmacSHA256 + AES/GCM/NoPadding.
 * Uses `java.util.Base64` (desugared on Android API 24+ and native on JVM 17 tests).
 */
class BackupCrypto(
    private val secureRandom: SecureRandom = SecureRandom(),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun isEncryptedBackup(rawJson: String): Boolean {
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith("{")) return false
        val format = runCatching {
            json.parseToJsonElement(trimmed).jsonObject["format"]?.jsonPrimitive?.content
        }.getOrNull()
        return format == EncryptedBackupEnvelope.FORMAT_ENCRYPTED
    }

    fun encrypt(plainJson: String, passphrase: String): String {
        require(passphrase.isNotBlank()) { "加密口令不能为空" }
        val salt = ByteArray(SALT_LENGTH_BYTES).also(secureRandom::nextBytes)
        val iv = ByteArray(IV_LENGTH_BYTES).also(secureRandom::nextBytes)
        val secretKey = deriveKey(passphrase, salt, EncryptedBackupEnvelope.DEFAULT_ITERATIONS)

        val cipher = Cipher.getInstance(EncryptedBackupEnvelope.CIPHER_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))

        val encoder = Base64.getEncoder()
        val envelope = EncryptedBackupEnvelope(
            salt = encoder.encodeToString(salt),
            iv = encoder.encodeToString(iv),
            ciphertext = encoder.encodeToString(ciphertext),
        )
        return json.encodeToString(envelope)
    }

    fun decrypt(envelopeJson: String, passphrase: String): String {
        require(passphrase.isNotBlank()) { "请输入解密口令" }
        val envelope = json.decodeFromString<EncryptedBackupEnvelope>(envelopeJson)
        require(envelope.format == EncryptedBackupEnvelope.FORMAT_ENCRYPTED) { "不是有效的加密备份文件" }
        require(envelope.iterations in MIN_ITERATIONS..MAX_ITERATIONS) { "不支持的 KDF 迭代次数：${envelope.iterations}" }

        val decoder = Base64.getDecoder()
        val salt = decoder.decode(envelope.salt)
        val iv = decoder.decode(envelope.iv)
        val ciphertext = decoder.decode(envelope.ciphertext)

        val secretKey = deriveKey(passphrase, salt, envelope.iterations)
        val cipher = Cipher.getInstance(EncryptedBackupEnvelope.CIPHER_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        val plainBytes = cipher.doFinal(ciphertext)
        return String(plainBytes, Charsets.UTF_8)
    }

    private fun deriveKey(passphrase: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, KEY_LENGTH_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance(EncryptedBackupEnvelope.KDF_ALGORITHM)
            val keyBytes = factory.generateSecret(spec).encoded
            SecretKeySpec(keyBytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private companion object {
        const val SALT_LENGTH_BYTES = 16
        const val IV_LENGTH_BYTES = 12
        const val GCM_TAG_BITS = 128
        const val KEY_LENGTH_BITS = 256
        const val MIN_ITERATIONS = 10_000
        const val MAX_ITERATIONS = 1_000_000
    }
}
