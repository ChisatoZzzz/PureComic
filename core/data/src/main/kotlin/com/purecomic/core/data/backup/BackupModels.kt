package com.purecomic.core.data.backup

import com.purecomic.core.data.db.entity.ReadingProgressEntity
import com.purecomic.core.data.db.entity.SourceBindingEntity
import com.purecomic.core.data.db.entity.SourceRepoEntity
import com.purecomic.core.data.db.entity.SourceRuleEntity
import com.purecomic.core.data.db.entity.WorkEntity
import com.purecomic.core.domain.model.AppThemeMode
import com.purecomic.core.domain.model.DiscoverPaginationMode
import com.purecomic.core.domain.model.ReaderBackground
import com.purecomic.core.domain.model.ReaderMode
import com.purecomic.core.domain.model.ReaderOrientation
import com.purecomic.core.domain.model.TapZoneAction
import com.purecomic.core.domain.model.TapZonePreset
import com.purecomic.core.domain.model.UserPreferences
import com.purecomic.core.domain.model.defaultTapZoneLongActions
import com.purecomic.core.domain.model.defaultTapZoneSingleActions
import kotlinx.serialization.Serializable

@Serializable
data class BackupWorkDto(
    val workId: String,
    val title: String,
    val author: String = "",
    val coverUrl: String = "",
    val isFavorite: Boolean = false,
    val isPinned: Boolean = false,
    val readerModeOverride: String? = null,
    val totalReadSeconds: Long = 0L,
    val createdAt: Long = 0L,
)

@Serializable
data class BackupSourceBindingDto(
    val bindingId: String,
    val workId: String,
    val sourceId: String,
    val remoteComicId: String,
    val isActive: Boolean = false,
    val lastChapterTitle: String = "",
    val updatedAt: Long = 0L,
)

@Serializable
data class BackupReadingProgressDto(
    val workId: String,
    val chapterIndex: Int = 0,
    val chapterTitleNormalized: String = "",
    val pageIndex: Int = 0,
    val pageOffsetRatio: Float = 0f,
    val updatedAt: Long = 0L,
)

@Serializable
data class BackupSourceRuleDto(
    val sourceId: String,
    val engineType: String,
    val name: String,
    val repoId: String? = null,
    val group: String = "",
    val rawPayloadJson: String,
    val isEnabled: Boolean = true,
    val cfAccelEnabled: Boolean = false,
    val latencyMs: Long? = null,
)

@Serializable
data class BackupSourceRepoDto(
    val repoId: String,
    val name: String,
    val url: String,
    val mirrorUrlsJson: String = "[]",
    val autoUpdate: Boolean = false,
    val lastSyncedAt: Long = 0L,
)

@Serializable
data class BackupPreferencesDto(
    val themeMode: String = AppThemeMode.SYSTEM.name,
    val defaultReaderMode: String = ReaderMode.WEBTOON.name,
    val readerBackground: String = ReaderBackground.WHITE.name,
    val discoverPaginationMode: String = DiscoverPaginationMode.INFINITE_SCROLL.name,
    val lastDiscoverSourceId: String? = null,
    val gridColumnsPortrait: Int = 0,
    val gridColumnsLandscape: Int = 0,
    val webtoonLandscapeWidthPercent: Int = 0,
    val webtoonPortraitWidthPercent: Int = 100,
    val warmEyeCareEnabled: Boolean = false,
    val warmEyeCareStrength: Float = 0.25f,
    val readerBrightness: Float = -1f,
    val keepScreenOn: Boolean = true,
    val readerOrientation: String = ReaderOrientation.SYSTEM.name,
    val volumeKeyPagingEnabled: Boolean = false,
    val showStatusCapsule: Boolean = true,
    val autoReadSpeed: Int = 5,
    val autoReadContinueChapter: Boolean = true,
    val tapZonePreset: String = TapZonePreset.LEFT_CENTER_RIGHT.name,
    val tapZoneSingleActions: List<String> = emptyList(),
    val tapZoneLongActions: List<String> = emptyList(),
    val incognitoMode: Boolean = false,
    val wifiOnlyDownload: Boolean = true,
    val downloadConcurrency: Int = 2,
    val privacyScreenEnabled: Boolean = false,
    val appLockEnabled: Boolean = false,
    val searchConcurrency: Int = 4,
    val cfAccelGlobalEnabled: Boolean = true,
    val dohFallbackEnabled: Boolean = true,
    val searchHistory: List<String> = emptyList(),
    val reversedChapterWorkIds: Set<String> = emptySet(),
    val webDavUrl: String = "",
    val webDavUsername: String = "",
    val webDavPassword: String = "",
)

@Serializable
data class BackupPayload(
    val format: String = FORMAT_PLAIN,
    val version: Int = CURRENT_VERSION,
    val exportedAt: Long = 0L,
    val works: List<BackupWorkDto> = emptyList(),
    val sourceBindings: List<BackupSourceBindingDto> = emptyList(),
    val readingProgress: List<BackupReadingProgressDto> = emptyList(),
    val sourceRules: List<BackupSourceRuleDto> = emptyList(),
    val sourceRepos: List<BackupSourceRepoDto> = emptyList(),
    val preferences: BackupPreferencesDto = BackupPreferencesDto(),
) {
    companion object {
        const val FORMAT_PLAIN = "purecomic-backup"
        const val CURRENT_VERSION = 1
    }
}

@Serializable
data class EncryptedBackupEnvelope(
    val format: String = FORMAT_ENCRYPTED,
    val version: Int = 1,
    val kdf: String = KDF_ALGORITHM,
    val iterations: Int = DEFAULT_ITERATIONS,
    val cipher: String = CIPHER_TRANSFORMATION,
    val salt: String,
    val iv: String,
    val ciphertext: String,
) {
    companion object {
        const val FORMAT_ENCRYPTED = "purecomic-backup-encrypted"
        const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"
        const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
        const val DEFAULT_ITERATIONS = 65_536
    }
}

data class BackupImportSummary(
    val worksCount: Int,
    val bindingsCount: Int,
    val progressCount: Int,
    val rulesCount: Int,
    val reposCount: Int,
)

internal fun WorkEntity.toBackupDto() = BackupWorkDto(
    workId, title, author, coverUrl, isFavorite, isPinned, readerModeOverride, totalReadSeconds, createdAt,
)

internal fun BackupWorkDto.toEntity() = WorkEntity(
    workId, title, author, coverUrl, isFavorite, isPinned, readerModeOverride, totalReadSeconds, createdAt,
)

internal fun SourceBindingEntity.toBackupDto() = BackupSourceBindingDto(
    bindingId, workId, sourceId, remoteComicId, isActive, lastChapterTitle, updatedAt,
)

internal fun BackupSourceBindingDto.toEntity() = SourceBindingEntity(
    bindingId, workId, sourceId, remoteComicId, isActive, lastChapterTitle, updatedAt,
)

internal fun ReadingProgressEntity.toBackupDto() = BackupReadingProgressDto(
    workId, chapterIndex, chapterTitleNormalized, pageIndex, pageOffsetRatio, updatedAt,
)

internal fun BackupReadingProgressDto.toEntity() = ReadingProgressEntity(
    workId, chapterIndex, chapterTitleNormalized, pageIndex, pageOffsetRatio, updatedAt,
)

internal fun SourceRuleEntity.toBackupDto() = BackupSourceRuleDto(
    sourceId, engineType, name, repoId, group, rawPayloadJson, isEnabled, cfAccelEnabled, latencyMs,
)

internal fun BackupSourceRuleDto.toEntity() = SourceRuleEntity(
    sourceId, engineType, name, repoId, group, rawPayloadJson, isEnabled, cfAccelEnabled, latencyMs,
)

internal fun SourceRepoEntity.toBackupDto() = BackupSourceRepoDto(
    repoId, name, url, mirrorUrlsJson, autoUpdate, lastSyncedAt,
)

internal fun BackupSourceRepoDto.toEntity() = SourceRepoEntity(
    repoId, name, url, mirrorUrlsJson, autoUpdate, lastSyncedAt,
)

internal fun UserPreferences.toBackupDto() = BackupPreferencesDto(
    themeMode = themeMode.name,
    defaultReaderMode = defaultReaderMode.name,
    readerBackground = readerBackground.name,
    discoverPaginationMode = discoverPaginationMode.name,
    lastDiscoverSourceId = lastDiscoverSourceId,
    gridColumnsPortrait = gridColumnsPortrait,
    gridColumnsLandscape = gridColumnsLandscape,
    webtoonLandscapeWidthPercent = webtoonLandscapeWidthPercent,
    webtoonPortraitWidthPercent = webtoonPortraitWidthPercent,
    warmEyeCareEnabled = warmEyeCareEnabled,
    warmEyeCareStrength = warmEyeCareStrength,
    readerBrightness = readerBrightness,
    keepScreenOn = keepScreenOn,
    readerOrientation = readerOrientation.name,
    volumeKeyPagingEnabled = volumeKeyPagingEnabled,
    showStatusCapsule = showStatusCapsule,
    autoReadSpeed = autoReadSpeed,
    autoReadContinueChapter = autoReadContinueChapter,
    tapZonePreset = tapZonePreset.name,
    tapZoneSingleActions = tapZoneSingleActions.map { it.name },
    tapZoneLongActions = tapZoneLongActions.map { it.name },
    incognitoMode = incognitoMode,
    wifiOnlyDownload = wifiOnlyDownload,
    downloadConcurrency = downloadConcurrency,
    privacyScreenEnabled = privacyScreenEnabled,
    appLockEnabled = appLockEnabled,
    searchConcurrency = searchConcurrency,
    cfAccelGlobalEnabled = cfAccelGlobalEnabled,
    dohFallbackEnabled = dohFallbackEnabled,
    searchHistory = searchHistory,
    reversedChapterWorkIds = reversedChapterWorkIds,
    webDavUrl = webDavUrl,
    webDavUsername = webDavUsername,
    webDavPassword = webDavPassword,
)

internal fun BackupPreferencesDto.toDomain(): UserPreferences {
    val preset = enumOrDefault(tapZonePreset, TapZonePreset.LEFT_CENTER_RIGHT)
    return UserPreferences(
        themeMode = enumOrDefault(themeMode, AppThemeMode.SYSTEM),
        defaultReaderMode = enumOrDefault(defaultReaderMode, ReaderMode.WEBTOON),
        readerBackground = enumOrDefault(readerBackground, ReaderBackground.WHITE),
        discoverPaginationMode = enumOrDefault(discoverPaginationMode, DiscoverPaginationMode.INFINITE_SCROLL),
        lastDiscoverSourceId = lastDiscoverSourceId?.takeIf { it.isNotBlank() },
        gridColumnsPortrait = if (gridColumnsPortrait <= 0) 0 else gridColumnsPortrait.coerceIn(2, 8),
        gridColumnsLandscape = if (gridColumnsLandscape <= 0) 0 else gridColumnsLandscape.coerceIn(2, 8),
        webtoonLandscapeWidthPercent = if (webtoonLandscapeWidthPercent <= 0) 0 else webtoonLandscapeWidthPercent.coerceIn(40, 100),
        webtoonPortraitWidthPercent = webtoonPortraitWidthPercent.coerceIn(50, 100),
        warmEyeCareEnabled = warmEyeCareEnabled,
        warmEyeCareStrength = warmEyeCareStrength.coerceIn(0f, 1f),
        readerBrightness = if (readerBrightness < 0f) -1f else readerBrightness.coerceIn(0.02f, 1f),
        keepScreenOn = keepScreenOn,
        readerOrientation = enumOrDefault(readerOrientation, ReaderOrientation.SYSTEM),
        volumeKeyPagingEnabled = volumeKeyPagingEnabled,
        showStatusCapsule = showStatusCapsule,
        autoReadSpeed = autoReadSpeed.coerceIn(1, 10),
        autoReadContinueChapter = autoReadContinueChapter,
        tapZonePreset = preset,
        tapZoneSingleActions = decodeActions(tapZoneSingleActions, defaultTapZoneSingleActions(preset)),
        tapZoneLongActions = decodeActions(tapZoneLongActions, defaultTapZoneLongActions()),
        incognitoMode = incognitoMode,
        wifiOnlyDownload = wifiOnlyDownload,
        downloadConcurrency = downloadConcurrency.coerceIn(1, 4),
        privacyScreenEnabled = privacyScreenEnabled,
        appLockEnabled = appLockEnabled,
        searchConcurrency = searchConcurrency.coerceIn(1, 8),
        cfAccelGlobalEnabled = cfAccelGlobalEnabled,
        dohFallbackEnabled = dohFallbackEnabled,
        searchHistory = searchHistory.take(20),
        reversedChapterWorkIds = reversedChapterWorkIds,
        webDavUrl = webDavUrl,
        webDavUsername = webDavUsername,
        webDavPassword = webDavPassword,
    )
}

private fun decodeActions(names: List<String>, fallback: List<TapZoneAction>): List<TapZoneAction> {
    if (names.size != 9) return fallback
    val parsed = names.map { name -> TapZoneAction.entries.firstOrNull { it.name == name } }
    return if (parsed.all { it != null }) parsed.filterNotNull() else fallback
}

private inline fun <reified T : Enum<T>> enumOrDefault(name: String, default: T): T =
    enumValues<T>().firstOrNull { it.name == name } ?: default
