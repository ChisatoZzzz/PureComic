package com.purecomic.reader.ui.sources

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.purecomic.core.domain.model.SourceRepo
import com.purecomic.core.domain.model.SourceRule
import com.purecomic.core.network.cookie.WebViewCookieBridge
import com.purecomic.reader.BuildConfig
import com.purecomic.reader.ui.common.PureEmptyState
import com.purecomic.reader.ui.common.PureSegmentedTabs
import com.purecomic.reader.ui.theme.pureColors
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourcesScreen(
    onOpenDiagnostics: (sourceId: String) -> Unit,
    viewModel: SourcesViewModel = koinViewModel(),
    cookieBridge: WebViewCookieBridge = koinInject(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull().orEmpty()
            if (text.isNotBlank()) {
                viewModel.onIntent(SourcesUiIntent.ImportLocalPayload(text))
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is SourcesUiEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.text)
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = { Text("图源与订阅", style = MaterialTheme.typography.titleLarge) },
                actions = {
                    IconButton(onClick = { filePicker.launch(arrayOf("application/json", "text/plain", "*/*")) }) {
                        Icon(Icons.Outlined.UploadFile, contentDescription = "导入本地 JSON")
                    }
                    IconButton(onClick = { viewModel.onIntent(SourcesUiIntent.TestAllLatencies) }) {
                        Icon(Icons.Outlined.Speed, contentDescription = "全部测速")
                    }
                },
            )
        },
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = data.visuals.message,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { viewModel.onIntent(SourcesUiIntent.OpenRepoDialog()) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(Icons.Outlined.Add, contentDescription = "添加订阅")
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(modifier = Modifier.widthIn(max = 840.dp).fillMaxSize()) {
                PureSegmentedTabs(
                    tabs = listOf("图源 (${state.rules.size})", "订阅 (${state.repos.size})"),
                    selectedIndex = state.selectedTab,
                    onSelect = { viewModel.onIntent(SourcesUiIntent.SelectTab(it)) },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )

                if (state.isBusy) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                }

                if (state.selectedTab == 0) {
                    RuleListTab(
                        rules = state.rules,
                        searchQuery = state.searchQuery,
                        statusFilter = state.statusFilter,
                        testingIds = state.testingSourceIds,
                        onOpenDiagnostics = onOpenDiagnostics,
                        onIntent = viewModel::onIntent,
                    )
                } else {
                    RepoListTab(repos = state.repos, onIntent = viewModel::onIntent)
                }
            }
        }
    }

    state.repoDialogDraft?.let { draft ->
        val showPreset = BuildConfig.PRESET_SUB_KEY.isNotBlank() && BuildConfig.PRESET_SUB_IV.isNotBlank()
        val presetLabel = BuildConfig.PRESET_SUB_LABEL.ifBlank { "填充兼容预设" }
        RepoEditorDialog(
            draft = draft,
            showPresetButton = showPreset,
            presetLabel = presetLabel,
            onDraftChange = { viewModel.onIntent(SourcesUiIntent.UpdateRepoDraft(it)) },
            onApplyPreset = { viewModel.onIntent(SourcesUiIntent.ApplyZsComicPreset) },
            onConfirm = { viewModel.onIntent(SourcesUiIntent.SaveAndSyncRepo) },
            onDismiss = { viewModel.onIntent(SourcesUiIntent.DismissRepoDialog) },
        )
    }

    state.importPreview?.let { preview ->
        ImportPreviewDialog(
            preview = preview,
            onConfirm = { viewModel.onIntent(SourcesUiIntent.ConfirmImport) },
            onDismiss = { viewModel.onIntent(SourcesUiIntent.DismissImportPreview) },
        )
    }

    state.editingRule?.let { rule ->
        RuleJsonEditorDialog(
            rule = rule,
            onSave = { viewModel.onIntent(SourcesUiIntent.SaveRuleJson(rule.sourceId, it)) },
            onDismiss = { viewModel.onIntent(SourcesUiIntent.DismissEditRule) },
        )
    }

    state.loginTarget?.let { target ->
        SourceLoginDialog(
            target = target,
            cookieBridge = cookieBridge,
            onSynced = { viewModel.onIntent(SourcesUiIntent.OnSourceLoginSynced(it)) },
            onDismiss = { viewModel.onIntent(SourcesUiIntent.DismissSourceLogin) },
        )
    }
}

@Composable
private fun RuleListTab(
    rules: List<SourceRule>,
    searchQuery: String,
    statusFilter: SourceStatusFilter,
    testingIds: Set<String>,
    onOpenDiagnostics: (String) -> Unit,
    onIntent: (SourcesUiIntent) -> Unit,
) {
    val pure = MaterialTheme.pureColors
    if (rules.isEmpty()) {
        PureEmptyState(
            icon = Icons.Outlined.Extension,
            title = "暂无图源规则",
            subtitle = "点击右下角 + 添加订阅仓库，或右上角导入本地 JSON 规则文件。",
        )
        return
    }

    val enabledCount = rules.count { it.isEnabled }
    val disabledCount = rules.size - enabledCount
    val filteredRules = remember(rules, searchQuery, statusFilter) {
        val q = searchQuery.trim()
        rules.filter { rule ->
            val matchStatus = when (statusFilter) {
                SourceStatusFilter.ALL -> true
                SourceStatusFilter.ENABLED -> rule.isEnabled
                SourceStatusFilter.DISABLED -> !rule.isEnabled
            }
            val matchQuery = q.isEmpty() ||
                rule.name.contains(q, ignoreCase = true) ||
                rule.group.contains(q, ignoreCase = true)
            matchStatus && matchQuery
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .height(40.dp),
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(0.5.dp, pure.cardBorder),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Outlined.Search, contentDescription = null, tint = pure.textTertiary, modifier = Modifier.size(16.dp))
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "搜索图源名或分组...",
                            style = MaterialTheme.typography.bodySmall,
                            color = pure.textTertiary,
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { onIntent(SourcesUiIntent.UpdateSearchQuery(it)) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(color = pure.textPrimary),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "清空",
                        tint = pure.textTertiary,
                        modifier = Modifier
                            .size(16.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { onIntent(SourcesUiIntent.UpdateSearchQuery("")) },
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterPill("全部 (${rules.size})", statusFilter == SourceStatusFilter.ALL) {
                onIntent(SourcesUiIntent.SetStatusFilter(SourceStatusFilter.ALL))
            }
            FilterPill("已启用 ($enabledCount)", statusFilter == SourceStatusFilter.ENABLED) {
                onIntent(SourcesUiIntent.SetStatusFilter(SourceStatusFilter.ENABLED))
            }
            FilterPill("已停用 ($disabledCount)", statusFilter == SourceStatusFilter.DISABLED) {
                onIntent(SourcesUiIntent.SetStatusFilter(SourceStatusFilter.DISABLED))
            }
        }

        if (filteredRules.isEmpty()) {
            PureEmptyState(
                icon = Icons.Outlined.Search,
                title = "没有匹配的图源",
                subtitle = "请尝试调整搜索词或切换状态筛选。",
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 84.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(filteredRules, key = { it.sourceId }) { rule ->
                    SourceCompactCard(
                        rule = rule,
                        isTesting = rule.sourceId in testingIds,
                        onOpenDiagnostics = { onOpenDiagnostics(rule.sourceId) },
                        onIntent = onIntent,
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val pure = MaterialTheme.pureColors
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (selected) pure.brandSoft else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (selected) 1.dp else 0.5.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else pure.cardBorder,
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (selected) pure.brandText else pure.textSecondary,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun RepoListTab(
    repos: List<SourceRepo>,
    onIntent: (SourcesUiIntent) -> Unit,
) {
    if (repos.isEmpty()) {
        PureEmptyState(
            icon = Icons.Outlined.CloudDownload,
            title = "暂无订阅仓库",
            subtitle = "点击右下角 + 添加远程订阅地址（支持国内镜像自动回退）。",
        )
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(repos, key = { it.repoId }) { repo ->
            SourceRepoCard(repo = repo, onIntent = onIntent)
        }
    }
}
