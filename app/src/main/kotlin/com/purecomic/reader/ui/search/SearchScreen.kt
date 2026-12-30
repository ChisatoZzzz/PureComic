package com.purecomic.reader.ui.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.purecomic.reader.domain.SourceSearchStatus
import com.purecomic.reader.ui.common.AdaptiveGridCalculator
import com.purecomic.reader.ui.common.PureEmptyState
import com.purecomic.reader.ui.theme.pureColors
import kotlinx.coroutines.flow.distinctUntilChanged
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onOpenDetail: (sourceId: String, comicId: String, title: String) -> Unit,
    viewModel: SearchViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val pure = MaterialTheme.pureColors
    var showSourceScopeSheet by remember { mutableStateOf(false) }
    var showIssuesSheet by remember { mutableStateOf(false) }
    val resultsListState = rememberLazyListState(
        initialFirstVisibleItemIndex = viewModel.savedScrollIndex,
        initialFirstVisibleItemScrollOffset = viewModel.savedScrollOffset,
    )

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is SearchUiEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.text)
            }
        }
    }

    LaunchedEffect(state.scrollResetNonce, state.lastHandledResetNonce) {
        if (state.scrollResetNonce > state.lastHandledResetNonce) {
            resultsListState.scrollToItem(0, 0)
            viewModel.onIntent(SearchUiIntent.MarkScrollResetHandled(state.scrollResetNonce))
        }
    }

    LaunchedEffect(resultsListState, state.results.isNotEmpty()) {
        if (state.results.isEmpty()) return@LaunchedEffect
        snapshotFlow {
            resultsListState.firstVisibleItemIndex to resultsListState.firstVisibleItemScrollOffset
        }
            .distinctUntilChanged()
            .collect { (idx, offset) ->
                viewModel.onIntent(SearchUiIntent.SaveScrollPosition(idx, offset))
            }
    }

    val progressList = state.progressBySource.values.toList()
    val totalSources = progressList.size
    val doneSources = progressList.count {
        it.status == SourceSearchStatus.SUCCESS ||
            it.status == SourceSearchStatus.FAILED ||
            it.status == SourceSearchStatus.CF_REQUIRED
    }
    val cfIssues = progressList.filter { it.status == SourceSearchStatus.CF_REQUIRED && it.cfChallenge != null }
    val failedIssues = progressList.filter { it.status == SourceSearchStatus.FAILED }
    val allIssues = cfIssues + failedIssues

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            SearchTopBar(
                query = state.query,
                isSearching = state.isSearching,
                onBack = onBack,
                onQueryChange = { viewModel.onIntent(SearchUiIntent.UpdateQuery(it)) },
                onSearch = { viewModel.onIntent(SearchUiIntent.ExecuteSearch) },
                onCancel = { viewModel.onIntent(SearchUiIntent.CancelSearch) },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(padding)) {
            val searchColumns = AdaptiveGridCalculator.computeSearchGridColumns(maxWidth.value)
            Column(modifier = Modifier.fillMaxSize()) {
            val scopeAll = state.availableSources.isNotEmpty() &&
                state.selectedSourceIds.size == state.availableSources.size
            val scopeLabel = if (scopeAll) {
                "图源范围 (全部)"
            } else {
                "图源范围 (${state.selectedSourceIds.size}/${state.availableSources.size})"
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    SearchTogglePill(
                        label = "精确标题",
                        selected = state.filters.exactTitleMatch,
                        onClick = { viewModel.onIntent(SearchUiIntent.ToggleExactMatch) },
                    )
                }
                item {
                    SearchTogglePill(
                        label = "仅搜作者",
                        selected = state.filters.authorOnly,
                        onClick = { viewModel.onIntent(SearchUiIntent.ToggleAuthorOnly) },
                    )
                }
                item {
                    SearchTogglePill(
                        label = scopeLabel,
                        selected = !scopeAll,
                        showDropdown = true,
                        onClick = { showSourceScopeSheet = true },
                    )
                }
                item {
                    SearchTogglePill(
                        label = if (state.viewMode == SearchViewMode.AGGREGATED) "视图: 聚合" else "视图: 分源",
                        selected = state.viewMode == SearchViewMode.BY_SOURCE,
                        onClick = { viewModel.onIntent(SearchUiIntent.ToggleViewMode) },
                    )
                }
            }

            if (totalSources > 0) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val statusText = if (state.isSearching) {
                            "搜索中 $doneSources/$totalSources 源 · 已找到 ${state.results.size} 部"
                        } else {
                            "已完成 $doneSources/$totalSources 源 · 共 ${state.results.size} 部"
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelMedium,
                            color = pure.textSecondary,
                        )
                        Text(
                            text = "并发 ${state.concurrency}",
                            style = MaterialTheme.typography.labelSmall,
                            color = pure.textTertiary,
                        )
                    }
                    if (state.isSearching) {
                        LinearProgressIndicator(
                            progress = { doneSources.toFloat() / totalSources.coerceAtLeast(1) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                    }
                }
            }

            if (allIssues.isNotEmpty()) {
                SearchIssueBanner(
                    cfCount = cfIssues.size,
                    failedCount = failedIssues.size,
                    onOpenSheet = { showIssuesSheet = true },
                    onQuickVerify = {
                        if (cfIssues.size == 1) {
                            val item = cfIssues.first()
                            item.cfChallenge?.let {
                                viewModel.onIntent(SearchUiIntent.VerifySourceCfAndRetry(item.sourceId, it))
                            }
                        } else {
                            showIssuesSheet = true
                        }
                    },
                    onQuickRetry = { viewModel.onIntent(SearchUiIntent.RetryAllFailed) },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            if (state.filters.exactTitleMatch && !state.showAllExactOverride && state.hiddenBroadCount > 0) {
                SearchExactHiddenBanner(
                    matchedCount = state.results.size,
                    hiddenCount = state.hiddenBroadCount,
                    onShowAll = { viewModel.onIntent(SearchUiIntent.ExpandHiddenBroadResults) },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            if (state.results.isEmpty() && !state.isSearching) {
                if (totalSources == 0) {
                    if (state.history.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "搜索历史",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = pure.textSecondary,
                                )
                                TextButton(onClick = { viewModel.onIntent(SearchUiIntent.ClearHistory) }) {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = null,
                                        tint = pure.textTertiary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(" 清空", color = pure.textTertiary, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(state.history, key = { it }) { item ->
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(0.5.dp, pure.cardBorder),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .clickable { viewModel.onIntent(SearchUiIntent.SearchFromHistory(item)) },
                                    ) {
                                        Text(
                                            text = item,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = pure.textPrimary,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        PureEmptyState(
                            icon = Icons.Outlined.Search,
                            title = "聚合多源搜索",
                            subtitle = "输入漫画名或作者，一键并发检索全部已启用图源并智能去重聚合。",
                        )
                    }
                } else {
                    PureEmptyState(
                        icon = Icons.Outlined.Search,
                        title = "未找到相关漫画",
                        subtitle = if (state.hiddenBroadCount > 0) {
                            "精准模式下已隐藏 ${state.hiddenBroadCount} 条泛结果，可点击上方横幅一键显示全部。"
                        } else {
                            "可尝试更换关键词、放宽筛选条件或处理上方异常图源。"
                        },
                    )
                }
            } else {
                SearchResultList(
                    results = state.results,
                    viewMode = state.viewMode,
                    columns = searchColumns,
                    activeQuery = state.activeQuery,
                    sourceHeaders = state.sourceHeaders,
                    listState = resultsListState,
                    onOpenDetail = onOpenDetail,
                    onOpenSourceChooser = { viewModel.onIntent(SearchUiIntent.OpenSourceChooser(it)) },
                    modifier = Modifier.weight(1f),
                )
            }
            }
        }
    }

    if (showSourceScopeSheet) {
        SearchSourceScopeSheet(
            sources = state.availableSources,
            selectedIds = state.selectedSourceIds,
            onToggle = { viewModel.onIntent(SearchUiIntent.ToggleSourceFilter(it)) },
            onSelectAll = { viewModel.onIntent(SearchUiIntent.SelectAllSources) },
            onClearAll = { viewModel.onIntent(SearchUiIntent.ClearSelectedSources) },
            onDismiss = { showSourceScopeSheet = false },
        )
    }

    if (showIssuesSheet) {
        SearchIssuesSheet(
            issues = allIssues,
            onVerifyCf = { item ->
                showIssuesSheet = false
                item.cfChallenge?.let {
                    viewModel.onIntent(SearchUiIntent.VerifySourceCfAndRetry(item.sourceId, it))
                }
            },
            onRetry = { sid -> viewModel.onIntent(SearchUiIntent.RetrySingleSource(sid)) },
            onDismiss = { showIssuesSheet = false },
        )
    }

    state.chooserComic?.let { comic ->
        ModalBottomSheet(
            onDismissRequest = { viewModel.onIntent(SearchUiIntent.DismissSourceChooser) },
            sheetMaxWidth = 640.dp,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                Text(
                    text = "选择来源 · ${comic.displayTitle}",
                    style = MaterialTheme.typography.titleMedium,
                    color = pure.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                HorizontalDivider(color = pure.cardBorder, thickness = 0.5.dp)
                comic.entries.forEach { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                viewModel.onIntent(SearchUiIntent.DismissSourceChooser)
                                onOpenDetail(entry.sourceId, entry.summary.id, comic.displayTitle)
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = entry.sourceName,
                                style = MaterialTheme.typography.titleSmall,
                                color = pure.textPrimary,
                            )
                            Text(
                                text = entry.summary.latestUpdate.ifBlank { entry.summary.title },
                                style = MaterialTheme.typography.bodySmall,
                                color = pure.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = Icons.Outlined.ChevronRight,
                            contentDescription = null,
                            tint = pure.textTertiary,
                        )
                    }
                    HorizontalDivider(
                        color = pure.cardBorder,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        }
    }
}
