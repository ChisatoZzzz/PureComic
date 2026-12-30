package com.purecomic.core.data.backup

import com.purecomic.core.domain.model.AppThemeMode
import com.purecomic.core.domain.model.ReaderMode
import com.purecomic.core.domain.model.UserPreferences
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCryptoTest {
    private val crypto = BackupCrypto()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun plainBackupPayloadRoundTripPreservesAllSections() {
        val original = BackupPayload(
            exportedAt = 1_700_000_000_000L,
            works = listOf(BackupWorkDto("w1", "Test Comic", "Author A", "https://img/c.jpg", isFavorite = true, isPinned = true, totalReadSeconds = 3600L)),
            sourceBindings = listOf(BackupSourceBindingDto("b1", "w1", "s1", "r1", isActive = true, lastChapterTitle = "第10话")),
            readingProgress = listOf(BackupReadingProgressDto("w1", chapterIndex = 3, chapterTitleNormalized = "第4话", pageIndex = 12)),
            sourceRules = listOf(BackupSourceRuleDto("s1", "ZSCOMIC", "Demo Source", rawPayloadJson = "{}")),
            sourceRepos = listOf(BackupSourceRepoDto("repo1", "Main", "https://repo.example/rules.json")),
            preferences = UserPreferences(
                themeMode = AppThemeMode.DARK,
                defaultReaderMode = ReaderMode.RTL,
                lastDiscoverSourceId = "src_demo_a",
                gridColumnsPortrait = 4,
                gridColumnsLandscape = 7,
                webtoonLandscapeWidthPercent = 65,
                webtoonPortraitWidthPercent = 85,
                downloadConcurrency = 3,
                appLockEnabled = true,
                webDavUrl = "https://dav.example/purecomic/",
            ).toBackupDto(),
        )
        val encoded = json.encodeToString(original)
        assertFalse(crypto.isEncryptedBackup(encoded))
        val decoded = json.decodeFromString<BackupPayload>(encoded)
        assertEquals(original, decoded)
        val domainPrefs = decoded.preferences.toDomain()
        assertEquals(ReaderMode.RTL, domainPrefs.defaultReaderMode)
        assertEquals("src_demo_a", domainPrefs.lastDiscoverSourceId)
        assertEquals(4, domainPrefs.gridColumnsPortrait)
        assertEquals(7, domainPrefs.gridColumnsLandscape)
        assertEquals(65, domainPrefs.webtoonLandscapeWidthPercent)
        assertEquals(85, domainPrefs.webtoonPortraitWidthPercent)
        assertEquals(3, domainPrefs.downloadConcurrency)
    }

    @Test
    fun legacyBackupWithoutTabletPrefsUsesSafeDefaults() {
        val legacyJson = """{"format":"purecomic-backup","version":1,"preferences":{"themeMode":"DARK"}}"""
        val decoded = json.decodeFromString<BackupPayload>(legacyJson).preferences.toDomain()
        assertEquals(0, decoded.gridColumnsPortrait)
        assertEquals(0, decoded.gridColumnsLandscape)
        assertEquals(0, decoded.webtoonLandscapeWidthPercent)
        assertEquals(100, decoded.webtoonPortraitWidthPercent)
    }

    @Test
    fun aesGcmEncryptAndDecryptRoundTripSucceeds() {
        val payload = """{"format":"purecomic-backup","version":1,"works":[{"workId":"w1","title":"秘密书架"}]}"""
        val encrypted = crypto.encrypt(payload, "StrongPass#2026")
        assertTrue(crypto.isEncryptedBackup(encrypted))
        assertFalse(encrypted.contains("秘密书架"))
        val decrypted = crypto.decrypt(encrypted, "StrongPass#2026")
        assertEquals(payload, decrypted)
    }

    @Test(expected = Exception::class)
    fun decryptWithWrongPassphraseThrows() {
        val encrypted = crypto.encrypt("""{"secret":"data"}""", "correct-password")
        crypto.decrypt(encrypted, "wrong-password")
    }

    @Test(expected = Exception::class)
    fun decryptWithTamperedCiphertextThrows() {
        val encrypted = crypto.encrypt("""{"secret":"data"}""", "correct-password")
        val env = json.decodeFromString<EncryptedBackupEnvelope>(encrypted)
        val mutatedCipher = if (env.ciphertext.startsWith("A")) "B" + env.ciphertext.drop(1) else "A" + env.ciphertext.drop(1)
        val tampered = json.encodeToString(env.copy(ciphertext = mutatedCipher))
        crypto.decrypt(tampered, "correct-password")
    }
}
