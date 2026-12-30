package com.purecomic.reader.ui.sources

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.purecomic.core.domain.model.SourceRepo
import com.purecomic.core.domain.repository.SourceRepoRepository
import com.purecomic.core.domain.repository.SourceRuleRepository
import com.purecomic.reader.BuildConfig
import com.purecomic.reader.data.SourceRuntimeManager
import com.purecomic.reader.ui.cf.CloudflareChallengeCoordinator
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.UUID

class SourcesViewModel(
    private val sourceRuleRepository: SourceRuleRepository,
    private val sourceRepoRepository: SourceRepoRepository,
    private val runtimeManager: SourceRuntimeManager,
    private val cfCoordinator: CloudflareChallengeCoordinator,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SourcesUiState())
    val uiState: StateFlow<SourcesUiState> = _uiState.asStateFlow()

    private val _effects = Channel<SourcesUiEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    init {
        viewModelScope.launch {
            combine(
                sourceRuleRepository.observeAll(),
                sourceRepoRepository.observeAll(),
            ) { rules, repos -> rules to repos }
                .collect { (rules, repos) ->
                    _uiState.update { it.copy(rules = rules, repos = repos) }
                }
        }
    }

    fun onIntent(intent: SourcesUiIntent) {
        when (intent) {
            is SourcesUiIntent.SelectTab -> _uiState.update { it.copy(selectedTab = intent.tab) }
            is SourcesUiIntent.UpdateSearchQuery -> _uiState.update { it.copy(searchQuery = intent.query) }
            is SourcesUiIntent.SetStatusFilter -> _uiState.update { it.copy(statusFilter = intent.filter) }
            is SourcesUiIntent.ToggleRuleEnabled -> viewModelScope.launch {
                sourceRuleRepository.setEnabled(intent.sourceId, intent.enabled)
                runtimeManager.syncFromDatabase()
            }
            is SourcesUiIntent.ToggleRuleCfAccel -> viewModelScope.launch {
                sourceRuleRepository.setCfAccelEnabled(intent.sourceId, intent.enabled)
                runtimeManager.syncFromDatabase()
            }
            is SourcesUiIntent.DeleteRule -> viewModelScope.launch {
                sourceRuleRepository.delete(intent.sourceId)
                runtimeManager.syncFromDatabase()
                emit("已删除图源")
            }
            is SourcesUiIntent.TestLatency -> runLatencyCheck(listOf(intent.sourceId))
            SourcesUiIntent.TestAllLatencies -> {
                val ids = _uiState.value.rules.filter { it.isEnabled }.map { it.sourceId }
                if (ids.isEmpty()) emit("当前没有启用的图源") else runLatencyCheck(ids)
            }
            is SourcesUiIntent.OpenEditRule -> _uiState.update { it.copy(editingRule = intent.rule) }
            SourcesUiIntent.DismissEditRule -> _uiState.update { it.copy(editingRule = null) }
            is SourcesUiIntent.OpenSourceLogin -> openSourceLogin(intent.rule.sourceId, intent.rule.name)
            SourcesUiIntent.DismissSourceLogin -> _uiState.update { it.copy(loginTarget = null) }
            is SourcesUiIntent.OnSourceLoginSynced -> {
                _uiState.update { it.copy(loginTarget = null) }
                emit(if (intent.hasCookies) "Cookie 与 UA 已同步" else "未检测到新 Cookie，请确认已登录后重试")
            }
            is SourcesUiIntent.SaveRuleJson -> saveRuleJson(intent.sourceId, intent.rawJson)
            is SourcesUiIntent.OpenRepoDialog -> openRepoDialog(intent.repo)
            is SourcesUiIntent.UpdateRepoDraft -> _uiState.update { it.copy(repoDialogDraft = intent.draft) }
            SourcesUiIntent.ApplyZsComicPreset -> _uiState.update { state ->
                val draft = state.repoDialogDraft ?: return@update state
                if (!hasConfiguredPreset) return@update state
                state.copy(
                    repoDialogDraft = draft.copy(
                        decryptMode = DecryptMode.AES_CBC,
                        aesKey = draft.aesKey.ifBlank { BuildConfig.PRESET_SUB_KEY },
                        aesIv = draft.aesIv.ifBlank { BuildConfig.PRESET_SUB_IV },
                        mirrorUrlsText = draft.mirrorUrlsText.ifBlank { DEFAULT_MIRROR_HINT },
                    ),
                )
            }
            SourcesUiIntent.DismissRepoDialog -> _uiState.update { it.copy(repoDialogDraft = null) }
            SourcesUiIntent.SaveAndSyncRepo -> saveAndSyncRepo()
            is SourcesUiIntent.SyncRepo -> syncRepo(intent.repo, DecryptMode.AUTO, "", "")
            is SourcesUiIntent.DeleteRepo -> viewModelScope.launch {
                sourceRepoRepository.delete(intent.repoId)
                emit("已删除订阅源")
            }
            is SourcesUiIntent.ImportLocalPayload -> importLocal(intent.rawText, intent.key, intent.iv)
            SourcesUiIntent.ConfirmImport -> confirmImport()
            SourcesUiIntent.DismissImportPreview -> _uiState.update { it.copy(importPreview = null) }
            SourcesUiIntent.ClearMessage -> _uiState.update { it.copy(message = null) }
        }
    }

    private fun openRepoDialog(repo: SourceRepo?) {
        val draft = if (repo == null) {
            RepoDraft()
        } else {
            RepoDraft(
                repoId = repo.repoId,
                name = repo.name,
                url = repo.url,
                mirrorUrlsText = repo.mirrorUrls.joinToString("\n"),
                autoUpdate = repo.autoUpdate,
            )
        }
        _uiState.update { it.copy(repoDialogDraft = draft) }
    }

    private fun saveAndSyncRepo() {
        val draft = _uiState.value.repoDialogDraft ?: return
        val cleanUrl = draft.url.trim()
        if (cleanUrl.isEmpty()) {
            emit("请输入订阅 URL")
            return
        }
        val repo = SourceRepo(
            repoId = draft.repoId ?: UUID.randomUUID().toString(),
            name = draft.name.trim().ifBlank { cleanUrl.substringAfterLast('/').ifBlank { "未命名订阅" } },
            url = cleanUrl,
            mirrorUrls = draft.mirrorUrlsText.lines().map { it.trim() }.filter { it.isNotEmpty() },
            autoUpdate = draft.autoUpdate,
            lastSyncedAt = System.currentTimeMillis(),
        )
        viewModelScope.launch {
            sourceRepoRepository.upsert(repo)
            _uiState.update { it.copy(repoDialogDraft = null) }
            syncRepo(repo, draft.decryptMode, draft.aesKey.trim(), draft.aesIv.trim())
        }
    }

    private fun syncRepo(repo: SourceRepo, mode: DecryptMode, key: String, iv: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            try {
                val result = cfCoordinator.runWithCfRetry {
                    runtimeManager.fetchRepoRules(
                        repo = repo,
                        key = if (mode == DecryptMode.AES_CBC || key.isNotEmpty()) key else null,
                        iv = if (mode == DecryptMode.AES_CBC || iv.isNotEmpty()) iv else null,
                        plaintextOnly = mode == DecryptMode.PLAINTEXT,
                    )
                }
                val preview = runtimeManager.previewImport(result.rules, repoId = repo.repoId)
                sourceRepoRepository.upsert(repo.copy(lastSyncedAt = System.currentTimeMillis()))
                _uiState.update { it.copy(importPreview = preview, isBusy = false) }
                if (result.failedAttempts.isNotEmpty()) {
                    emit("已通过镜像回退拉取（跳过 ${result.failedAttempts.size} 个失败地址）")
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isBusy = false) }
                emit(formatSyncError(e))
            }
        }
    }

    private fun importLocal(rawText: String, key: String, iv: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            try {
                val rules = runtimeManager.parseLocalRules(rawText, key, iv)
                val preview = runtimeManager.previewImport(rules, repoId = null)
                _uiState.update { it.copy(importPreview = preview, isBusy = false) }
            } catch (e: Exception) {
                _uiState.update { it.copy(isBusy = false) }
                emit("本地导入解析失败：${e.message ?: "请检查格式或密钥"}")
            }
        }
    }

    private fun confirmImport() {
        val preview = _uiState.value.importPreview ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, importPreview = null) }
            runCatching { runtimeManager.commitImport(preview) }
                .onSuccess {
                    emit("已导入：新增 ${preview.added.size}，更新 ${preview.updated.size}，跳过 ${preview.skipped.size}")
                }
                .onFailure { emit("写入数据库失败：${it.message}") }
            _uiState.update { it.copy(isBusy = false) }
        }
    }

    private fun openSourceLogin(sourceId: String, sourceName: String) {
        viewModelScope.launch {
            val resolved = runtimeManager.resolveLoginTarget(sourceId)
            if (resolved == null) {
                emit("该图源未配置 loginUrl 或 baseUrl")
                return@launch
            }
            _uiState.update {
                it.copy(
                    loginTarget = SourceLoginTarget(
                        sourceId = sourceId,
                        sourceName = sourceName,
                        loginUrl = resolved.loginUrl,
                        baseUrl = resolved.baseUrl,
                        userAgent = resolved.userAgent,
                    ),
                )
            }
        }
    }

    private fun saveRuleJson(sourceId: String, rawJson: String) {
        viewModelScope.launch {
            runCatching { runtimeManager.updateRuleJson(sourceId, rawJson) }
                .onSuccess {
                    _uiState.update { it.copy(editingRule = null) }
                    emit("规则已保存并热更新")
                }
                .onFailure { emit("规则保存失败：${it.message}") }
        }
    }

    private fun runLatencyCheck(sourceIds: List<String>) {
        viewModelScope.launch {
            val semaphore = Semaphore(4)
            _uiState.update { it.copy(testingSourceIds = it.testingSourceIds + sourceIds) }
            sourceIds.map { id ->
                async {
                    semaphore.withPermit {
                        try {
                            runtimeManager.measureLatency(id)
                        } finally {
                            _uiState.update { it.copy(testingSourceIds = it.testingSourceIds - id) }
                        }
                    }
                }
            }.awaitAll()
            emit("测速完成（共 ${sourceIds.size} 个图源）")
        }
    }

    private fun formatSyncError(error: Throwable): String {
        val raw = error.message.orEmpty()
        return when {
            raw.contains("requires AES key", ignoreCase = true) -> {
                if (hasConfiguredPreset) {
                    "订阅已加密：请在编辑中填入 Key/IV（或点预设填充）"
                } else {
                    "订阅已加密：请在编辑中填入自定义 AES Key/IV"
                }
            }
            raw.contains("Invalid AES", ignoreCase = true) -> "AES Key/IV 长度无效，请检查（Key 16/24/32 字节，IV 16 字节）"
            raw.contains("Failed to decrypt", ignoreCase = true) -> "订阅解密失败：Key/IV 不匹配或密文损坏"
            raw.contains("timed out", ignoreCase = true) || raw.contains("超时") -> "订阅连接超时，请检查网络或配置国内镜像"
            raw.contains("域名解析失败") || raw.contains("UnknownHost", ignoreCase = true) -> "订阅域名解析失败，请检查网络或开启 DoH 兜底"
            raw.contains("HTTP ") -> "订阅请求返回错误（${raw.substringBefore(';').take(48)}）"
            raw.isNotBlank() -> "订阅同步失败：${raw.take(60)}"
            else -> "订阅同步失败，请稍后重试"
        }
    }

    private fun emit(text: String) {
        _effects.trySend(SourcesUiEffect.ShowMessage(text))
    }

    private val hasConfiguredPreset: Boolean
        get() = BuildConfig.PRESET_SUB_KEY.isNotBlank() && BuildConfig.PRESET_SUB_IV.isNotBlank()

    private companion object {
        const val DEFAULT_MIRROR_HINT = ""
    }
}
