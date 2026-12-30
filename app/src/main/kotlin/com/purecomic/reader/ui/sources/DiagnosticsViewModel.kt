package com.purecomic.reader.ui.sources

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.purecomic.core.domain.error.CloudflareChallengeException
import com.purecomic.core.ruleengine.diagnostics.SourceHealthChecker
import com.purecomic.reader.data.SourceRuntimeManager
import com.purecomic.reader.ui.cf.CloudflareChallengeCoordinator
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class DiagnosticsViewModel(
    private val sourceId: String,
    private val runtimeManager: SourceRuntimeManager,
    private val healthChecker: SourceHealthChecker,
    private val cfCoordinator: CloudflareChallengeCoordinator,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DiagnosticsUiState(sourceId = sourceId))
    val uiState: StateFlow<DiagnosticsUiState> = _uiState.asStateFlow()

    private val _effects = Channel<DiagnosticsUiEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    init {
        val source = runtimeManager.getSource(sourceId)
        _uiState.update { it.copy(sourceName = source?.name ?: sourceId) }
        runDiagnosis()
    }

    fun onIntent(intent: DiagnosticsUiIntent) {
        when (intent) {
            is DiagnosticsUiIntent.UpdateKeyword -> _uiState.update { it.copy(keyword = intent.keyword) }
            DiagnosticsUiIntent.RunDiagnosis -> runDiagnosis()
            DiagnosticsUiIntent.OpenLogin -> openLogin()
            DiagnosticsUiIntent.DismissLogin -> _uiState.update { it.copy(loginTarget = null) }
            is DiagnosticsUiIntent.OnLoginSynced -> {
                _uiState.update { it.copy(loginTarget = null) }
                if (intent.hasCookies) {
                    _effects.trySend(DiagnosticsUiEffect.ShowMessage("Cookie 与 UA 已同步，正在重新诊断..."))
                    runDiagnosis()
                } else {
                    _effects.trySend(DiagnosticsUiEffect.ShowMessage("未检测到新 Cookie，请确认已登录后重试"))
                }
            }
            is DiagnosticsUiIntent.VerifyCloudflareAndRerun -> verifyAndRerun(intent.challenge)
        }
    }

    private fun openLogin() {
        viewModelScope.launch {
            val resolved = runtimeManager.resolveLoginTarget(sourceId)
            if (resolved == null) {
                _effects.trySend(DiagnosticsUiEffect.ShowMessage("该图源未配置 loginUrl 或 baseUrl"))
                return@launch
            }
            _uiState.update {
                it.copy(
                    loginTarget = SourceLoginTarget(
                        sourceId = sourceId,
                        sourceName = _uiState.value.sourceName.ifBlank { sourceId },
                        loginUrl = resolved.loginUrl,
                        baseUrl = resolved.baseUrl,
                        userAgent = resolved.userAgent,
                    ),
                )
            }
        }
    }

    private fun runDiagnosis() {
        viewModelScope.launch {
            runtimeManager.syncFromDatabase()
            val source = runtimeManager.getSource(sourceId)
            if (source == null) {
                _uiState.update { it.copy(isRunning = false, errorMessage = "图源未启用或未加载：$sourceId") }
                return@launch
            }
            _uiState.update { it.copy(sourceName = source.name, isRunning = true, errorMessage = null) }
            val report = healthChecker.diagnose(
                source = source,
                searchKeyword = _uiState.value.keyword.trim().ifBlank { "海贼" },
            )
            _uiState.update { it.copy(isRunning = false, report = report) }
        }
    }

    private fun verifyAndRerun(challenge: CloudflareChallengeException) {
        viewModelScope.launch {
            val verified = cfCoordinator.requestVerification(challenge)
            if (verified) {
                _effects.trySend(DiagnosticsUiEffect.ShowMessage("验证凭证已同步，正在重测..."))
                runDiagnosis()
            } else {
                _effects.trySend(DiagnosticsUiEffect.ShowMessage("已取消验证"))
            }
        }
    }
}
