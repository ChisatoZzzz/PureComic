package com.purecomic.reader.ui.settings

import com.purecomic.core.domain.model.AppThemeMode
import com.purecomic.core.domain.model.UserPreferences
import com.purecomic.reader.diagnostics.CrashLogEntry

data class SettingsUiState(
    val preferences: UserPreferences = UserPreferences(),
    val favoritesCount: Int = 0,
    val enabledSourcesCount: Int = 0,
    val offlineCacheBytes: Long = 0L,
    val isWorking: Boolean = false,
    val crashLogs: List<CrashLogEntry> = emptyList(),
)

sealed interface SettingsUiIntent {
    data class SetThemeMode(val mode: AppThemeMode) : SettingsUiIntent
    data class SetGridColumnsPortrait(val columns: Int) : SettingsUiIntent
    data class SetGridColumnsLandscape(val columns: Int) : SettingsUiIntent
    data class SetIncognitoMode(val enabled: Boolean) : SettingsUiIntent
    data class SetWifiOnlyDownload(val enabled: Boolean) : SettingsUiIntent
    data class SetDownloadConcurrency(val concurrency: Int) : SettingsUiIntent
    data class SetPrivacyScreen(val enabled: Boolean) : SettingsUiIntent
    data class SetAppLockEnabled(val enabled: Boolean) : SettingsUiIntent
    data class SetSearchConcurrency(val concurrency: Int) : SettingsUiIntent
    data class SetCfAccelGlobal(val enabled: Boolean) : SettingsUiIntent
    data class SetDohFallback(val enabled: Boolean) : SettingsUiIntent
    data class ExportBackupJson(val passphrase: String?, val targetUriString: String) : SettingsUiIntent
    data class ImportBackupJson(val rawJson: String, val passphrase: String?, val overwrite: Boolean) : SettingsUiIntent
    data class SaveWebDavConfig(val url: String, val username: String, val password: String) : SettingsUiIntent
    data class TestWebDav(val url: String, val username: String, val password: String) : SettingsUiIntent
    data class UploadWebDavBackup(val url: String, val username: String, val password: String, val passphrase: String?) : SettingsUiIntent
    data class RestoreWebDavBackup(val url: String, val username: String, val password: String, val passphrase: String?, val overwrite: Boolean) : SettingsUiIntent
    data object RefreshCrashLogs : SettingsUiIntent
    data object ClearCrashLogs : SettingsUiIntent
}

sealed interface SettingsUiEffect {
    data class ShowMessage(val text: String) : SettingsUiEffect
}
