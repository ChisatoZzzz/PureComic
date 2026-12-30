package com.purecomic.reader.ui.sources

import com.purecomic.core.domain.error.CloudflareChallengeException
import com.purecomic.core.domain.model.DiagnosticReport

data class DiagnosticsUiState(
    val sourceId: String = "",
    val sourceName: String = "",
    val keyword: String = "海贼",
    val isRunning: Boolean = false,
    val report: DiagnosticReport? = null,
    val loginTarget: SourceLoginTarget? = null,
    val errorMessage: String? = null,
)

sealed interface DiagnosticsUiIntent {
    data class UpdateKeyword(val keyword: String) : DiagnosticsUiIntent
    data object RunDiagnosis : DiagnosticsUiIntent
    data object OpenLogin : DiagnosticsUiIntent
    data object DismissLogin : DiagnosticsUiIntent
    data class OnLoginSynced(val hasCookies: Boolean) : DiagnosticsUiIntent
    data class VerifyCloudflareAndRerun(val challenge: CloudflareChallengeException) : DiagnosticsUiIntent
}

sealed interface DiagnosticsUiEffect {
    data class ShowMessage(val text: String) : DiagnosticsUiEffect
}
