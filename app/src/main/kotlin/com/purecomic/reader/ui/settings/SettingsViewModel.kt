package com.purecomic.reader.ui.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.purecomic.core.data.backup.BackupService
import com.purecomic.core.domain.model.EngineType
import com.purecomic.core.domain.repository.DownloadRepository
import com.purecomic.core.domain.repository.PreferencesRepository
import com.purecomic.core.domain.repository.SourceRuleRepository
import com.purecomic.core.domain.repository.WorkRepository
import com.purecomic.core.network.webdav.WebDavClient
import com.purecomic.core.network.webdav.WebDavConfig
import com.purecomic.reader.data.SourceRuntimeManager
import com.purecomic.reader.diagnostics.LocalCrashLogger
import com.purecomic.reader.download.DownloadManager
import com.purecomic.reader.security.AppLockManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsViewModel(
    private val context: Context,
    private val preferencesRepository: PreferencesRepository,
    private val runtimeManager: SourceRuntimeManager,
    private val appLockManager: AppLockManager,
    private val backupService: BackupService,
    private val webDavClient: WebDavClient,
    private val workRepository: WorkRepository,
    private val sourceRuleRepository: SourceRuleRepository,
    private val downloadRepository: DownloadRepository,
    private val downloadManager: DownloadManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState(crashLogs = LocalCrashLogger.listLogs(context)))
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private val _effects = Channel<SettingsUiEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    init {
        viewModelScope.launch {
            preferencesRepository.preferences.collect { prefs ->
                _uiState.update { it.copy(preferences = prefs) }
            }
        }
        viewModelScope.launch {
            workRepository.observeFavorites().collect { favorites ->
                _uiState.update { it.copy(favoritesCount = favorites.size) }
            }
        }
        viewModelScope.launch {
            sourceRuleRepository.observeEnabled().collect { rules ->
                _uiState.update {
                    it.copy(enabledSourcesCount = rules.count { r -> r.engineType != EngineType.LOCAL })
                }
            }
        }
        viewModelScope.launch {
            downloadRepository.observeAll().collect {
                val bytes = withContext(Dispatchers.IO) { downloadManager.calculateTotalSizeBytes() }
                _uiState.update { it.copy(offlineCacheBytes = bytes) }
            }
        }
    }

    fun isEncryptedBackup(rawJson: String): Boolean = backupService.isEncryptedBackup(rawJson)

    fun onIntent(intent: SettingsUiIntent) {
        when (intent) {
            is SettingsUiIntent.SetThemeMode -> viewModelScope.launch {
                preferencesRepository.update { it.copy(themeMode = intent.mode) }
            }
            is SettingsUiIntent.SetGridColumnsPortrait -> viewModelScope.launch {
                val sanitized = if (intent.columns <= 0) 0 else intent.columns.coerceIn(2, 8)
                preferencesRepository.update { it.copy(gridColumnsPortrait = sanitized) }
            }
            is SettingsUiIntent.SetGridColumnsLandscape -> viewModelScope.launch {
                val sanitized = if (intent.columns <= 0) 0 else intent.columns.coerceIn(2, 8)
                preferencesRepository.update { it.copy(gridColumnsLandscape = sanitized) }
            }
            is SettingsUiIntent.SetIncognitoMode -> viewModelScope.launch {
                preferencesRepository.update { it.copy(incognitoMode = intent.enabled) }
            }
            is SettingsUiIntent.SetWifiOnlyDownload -> viewModelScope.launch {
                preferencesRepository.update { it.copy(wifiOnlyDownload = intent.enabled) }
            }
            is SettingsUiIntent.SetDownloadConcurrency -> viewModelScope.launch {
                preferencesRepository.update { it.copy(downloadConcurrency = intent.concurrency.coerceIn(1, 4)) }
            }
            is SettingsUiIntent.SetPrivacyScreen -> viewModelScope.launch {
                preferencesRepository.update { it.copy(privacyScreenEnabled = intent.enabled) }
            }
            is SettingsUiIntent.SetAppLockEnabled -> toggleAppLock(intent.enabled)
            is SettingsUiIntent.SetSearchConcurrency -> viewModelScope.launch {
                preferencesRepository.update { it.copy(searchConcurrency = intent.concurrency.coerceIn(1, 8)) }
            }
            is SettingsUiIntent.SetCfAccelGlobal -> viewModelScope.launch {
                runtimeManager.setGlobalCfAccel(intent.enabled)
            }
            is SettingsUiIntent.SetDohFallback -> viewModelScope.launch {
                runtimeManager.setDohFallback(intent.enabled)
            }
            is SettingsUiIntent.ExportBackupJson -> exportBackup(intent.targetUriString, intent.passphrase)
            is SettingsUiIntent.ImportBackupJson -> importBackup(intent.rawJson, intent.passphrase, intent.overwrite)
            is SettingsUiIntent.SaveWebDavConfig -> saveWebDav(intent.url, intent.username, intent.password)
            is SettingsUiIntent.TestWebDav -> testWebDav(intent.url, intent.username, intent.password)
            is SettingsUiIntent.UploadWebDavBackup -> uploadWebDav(intent.url, intent.username, intent.password, intent.passphrase)
            is SettingsUiIntent.RestoreWebDavBackup -> restoreWebDav(intent.url, intent.username, intent.password, intent.passphrase, intent.overwrite)
            SettingsUiIntent.RefreshCrashLogs -> _uiState.update { it.copy(crashLogs = LocalCrashLogger.listLogs(context)) }
            SettingsUiIntent.ClearCrashLogs -> {
                LocalCrashLogger.clearLogs(context)
                _uiState.update { it.copy(crashLogs = emptyList()) }
                _effects.trySend(SettingsUiEffect.ShowMessage("已清空本地崩溃日志"))
            }
        }
    }

    private fun toggleAppLock(enabled: Boolean) {
        viewModelScope.launch {
            if (enabled && !AppLockManager.canAuthenticate(context)) {
                _effects.trySend(SettingsUiEffect.ShowMessage("系统未设置锁屏密码或生物识别，无法开启应用锁"))
                return@launch
            }
            if (enabled) appLockManager.markUnlockedWithoutPrompt()
            preferencesRepository.update { it.copy(appLockEnabled = enabled) }
        }
    }

    private fun exportBackup(uriString: String, passphrase: String?) {
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true) }
            val result = runCatching {
                val payload = backupService.exportJson(passphrase?.takeIf { it.isNotBlank() })
                withContext(Dispatchers.IO) {
                    val uri = Uri.parse(uriString)
                    val out = context.contentResolver.openOutputStream(uri) ?: error("无法写入目标文件")
                    out.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                }
            }
            _uiState.update { it.copy(isWorking = false) }
            val msg = result.fold(
                onSuccess = { if (passphrase.isNullOrBlank()) "已导出明文 JSON 备份" else "已导出 AES-GCM 加密备份" },
                onFailure = { "导出失败：${it.message ?: "未知错误"}" },
            )
            _effects.trySend(SettingsUiEffect.ShowMessage(msg))
        }
    }

    private fun importBackup(rawJson: String, passphrase: String?, overwrite: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true) }
            val result = runCatching {
                val summary = backupService.importJson(rawJson, passphrase?.takeIf { it.isNotBlank() }, overwrite)
                runtimeManager.syncFromDatabase()
                summary
            }
            _uiState.update { it.copy(isWorking = false) }
            val msg = result.fold(
                onSuccess = { s -> "恢复成功：作品 ${s.worksCount}、进度 ${s.progressCount}、图源 ${s.rulesCount}" },
                onFailure = { "恢复失败：${it.message ?: "口令错误或文件损坏"}" },
            )
            _effects.trySend(SettingsUiEffect.ShowMessage(msg))
        }
    }

    private fun saveWebDav(url: String, username: String, password: String) {
        viewModelScope.launch {
            preferencesRepository.update {
                it.copy(webDavUrl = url.trim(), webDavUsername = username.trim(), webDavPassword = password)
            }
            _effects.trySend(SettingsUiEffect.ShowMessage("WebDAV 配置已保存"))
        }
    }

    private fun testWebDav(url: String, username: String, password: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true) }
            val config = WebDavConfig(url.trim(), username.trim(), password)
            val result = webDavClient.testConnection(config)
            _uiState.update { it.copy(isWorking = false) }
            _effects.trySend(SettingsUiEffect.ShowMessage(result.getOrElse { it.message ?: "WebDAV 连接失败" }))
        }
    }

    private fun uploadWebDav(url: String, username: String, password: String, passphrase: String?) {
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true) }
            val result = runCatching {
                val config = WebDavConfig(url.trim(), username.trim(), password)
                preferencesRepository.update {
                    it.copy(webDavUrl = config.baseUrl, webDavUsername = config.username, webDavPassword = config.password)
                }
                val payload = backupService.exportJson(passphrase?.takeIf { it.isNotBlank() })
                webDavClient.uploadBackup(config, payload).getOrThrow()
            }
            _uiState.update { it.copy(isWorking = false) }
            val msg = result.fold(
                onSuccess = { "备份已上传至 WebDAV" },
                onFailure = { "上传失败：${it.message ?: "未知错误"}" },
            )
            _effects.trySend(SettingsUiEffect.ShowMessage(msg))
        }
    }

    private fun restoreWebDav(url: String, username: String, password: String, passphrase: String?, overwrite: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true) }
            val result = runCatching {
                val config = WebDavConfig(url.trim(), username.trim(), password)
                val raw = webDavClient.downloadBackup(config).getOrThrow()
                val summary = backupService.importJson(raw, passphrase?.takeIf { it.isNotBlank() }, overwrite)
                runtimeManager.syncFromDatabase()
                summary
            }
            _uiState.update { it.copy(isWorking = false) }
            val msg = result.fold(
                onSuccess = { s -> "WebDAV 恢复成功：作品 ${s.worksCount}、进度 ${s.progressCount}、图源 ${s.rulesCount}" },
                onFailure = { "恢复失败：${it.message ?: "请检查地址/账号/解密口令"}" },
            )
            _effects.trySend(SettingsUiEffect.ShowMessage(msg))
        }
    }
}
