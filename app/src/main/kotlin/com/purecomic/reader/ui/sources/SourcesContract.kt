package com.purecomic.reader.ui.sources

import com.purecomic.core.domain.model.SourceRepo
import com.purecomic.core.domain.model.SourceRule
import com.purecomic.reader.data.ImportPreview

enum class DecryptMode {
    AUTO,
    PLAINTEXT,
    AES_CBC,
}

data class RepoDraft(
    val repoId: String? = null,
    val name: String = "",
    val url: String = "",
    val mirrorUrlsText: String = "",
    val autoUpdate: Boolean = false,
    val decryptMode: DecryptMode = DecryptMode.AUTO,
    val aesKey: String = "",
    val aesIv: String = "",
)

enum class SourceStatusFilter {
    ALL,
    ENABLED,
    DISABLED,
}

data class SourcesUiState(
    val rules: List<SourceRule> = emptyList(),
    val repos: List<SourceRepo> = emptyList(),
    val selectedTab: Int = 0,
    val searchQuery: String = "",
    val statusFilter: SourceStatusFilter = SourceStatusFilter.ALL,
    val isBusy: Boolean = false,
    val testingSourceIds: Set<String> = emptySet(),
    val repoDialogDraft: RepoDraft? = null,
    val importPreview: ImportPreview? = null,
    val editingRule: SourceRule? = null,
    val loginTarget: SourceLoginTarget? = null,
    val message: String? = null,
)

sealed interface SourcesUiIntent {
    data class SelectTab(val tab: Int) : SourcesUiIntent
    data class UpdateSearchQuery(val query: String) : SourcesUiIntent
    data class SetStatusFilter(val filter: SourceStatusFilter) : SourcesUiIntent
    data class ToggleRuleEnabled(val sourceId: String, val enabled: Boolean) : SourcesUiIntent
    data class ToggleRuleCfAccel(val sourceId: String, val enabled: Boolean) : SourcesUiIntent
    data class DeleteRule(val sourceId: String) : SourcesUiIntent
    data class TestLatency(val sourceId: String) : SourcesUiIntent
    data object TestAllLatencies : SourcesUiIntent
    data class OpenEditRule(val rule: SourceRule) : SourcesUiIntent
    data object DismissEditRule : SourcesUiIntent
    data class OpenSourceLogin(val rule: SourceRule) : SourcesUiIntent
    data object DismissSourceLogin : SourcesUiIntent
    data class OnSourceLoginSynced(val hasCookies: Boolean) : SourcesUiIntent
    data class SaveRuleJson(val sourceId: String, val rawJson: String) : SourcesUiIntent
    data class OpenRepoDialog(val repo: SourceRepo? = null) : SourcesUiIntent
    data class UpdateRepoDraft(val draft: RepoDraft) : SourcesUiIntent
    data object ApplyZsComicPreset : SourcesUiIntent
    data object DismissRepoDialog : SourcesUiIntent
    data object SaveAndSyncRepo : SourcesUiIntent
    data class SyncRepo(val repo: SourceRepo) : SourcesUiIntent
    data class DeleteRepo(val repoId: String) : SourcesUiIntent
    data class ImportLocalPayload(val rawText: String, val key: String = "", val iv: String = "") : SourcesUiIntent
    data object ConfirmImport : SourcesUiIntent
    data object DismissImportPreview : SourcesUiIntent
    data object ClearMessage : SourcesUiIntent
}

sealed interface SourcesUiEffect {
    data class ShowMessage(val text: String) : SourcesUiEffect
}
