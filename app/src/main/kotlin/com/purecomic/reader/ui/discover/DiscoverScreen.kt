package com.purecomic.reader.ui.discover

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import com.purecomic.core.domain.model.DiscoverPaginationMode
import com.purecomic.reader.ui.common.AdaptiveGridCalculator
import com.purecomic.reader.ui.common.ComicGridSkeleton
import com.purecomic.reader.ui.common.GridColumnPickerDialog
import com.purecomic.reader.ui.common.GridColumnTopBarChip
import com.purecomic.reader.ui.common.PureEmptyState
import com.purecomic.reader.ui.common.PureErrorBanner
import com.purecomic.reader.ui.theme.pureColors
import kotlinx.coroutines.flow.distinctUntilChanged
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    onOpenSearch: () -> Unit,
    onOpenDetail: (sourceId: String, comicId: String, title: String) -> Unit,
    viewModel: DiscoverViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = viewModel.savedScrollIndex,
        initialFirstVisibleItemScrollOffset = viewModel.savedScrollOffset,
    )
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = viewModel.savedScrollIndex,
        initialFirstVisibleItemScrollOffset = viewModel.savedScrollOffset,
    )
    val pure = MaterialTheme.pureColors
    var showSourcePicker by remember { mutableStateOf(false) }
    var showColumnPicker by remember { mutableStateOf(false) }

    val activeSource = state.sources.firstOrNull { it.id == state.selectedSourceId }

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is DiscoverUiEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.text)
            }
        }
    }

    LaunchedEffect(state.scrollResetNonce, state.lastHandledResetNonce) {
        if (state.scrollResetNonce > state.lastHandledResetNonce) {
            gridState.scrollToItem(0, 0)
            listState.scrollToItem(0, 0)
            viewModel.onIntent(DiscoverUiIntent.MarkScrollResetHandled(state.scrollResetNonce))
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isLandscape = AdaptiveGridCalculator.isLandscapeLayout(maxWidth.value, maxHeight.value)
        val columnSetting = AdaptiveGridCalculator.effectiveGridSetting(
            isLandscape = isLandscape,
            portraitSetting = state.gridColumnsPortrait,
            landscapeSetting = state.gridColumnsLandscape,
        )
        val autoColumns = AdaptiveGridCalculator.computeCoverGridColumns(maxWidth.value, 0)
        val columns = AdaptiveGridCalculator.computeCoverGridColumns(maxWidth.value, columnSetting)
        val listColumns = AdaptiveGridCalculator.computeSearchGridColumns(maxWidth.value)
        val usesGridState = state.isGridMode || listColumns > 1

        LaunchedEffect(gridState, listState, usesGridState, state.items.isNotEmpty(), state.isLoading) {
            if (state.items.isEmpty() || state.isLoading) return@LaunchedEffect
            snapshotFlow {
                if (usesGridState) {
                    gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset
                } else {
                    listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                }
            }
                .distinctUntilChanged()
                .collect { (idx, offset) ->
                    viewModel.onIntent(DiscoverUiIntent.SaveScrollPosition(idx, offset))
                }
        }

        LaunchedEffect(
            gridState,
            listState,
            state.isGridMode,
            state.paginationMode,
            state.items.size,
            state.hasNextPage,
            state.isLoading,
            state.isLoadingMore,
            columns,
            listColumns,
        ) {
            if (state.paginationMode != DiscoverPaginationMode.INFINITE_SCROLL) return@LaunchedEffect
            val effectiveCols = if (state.isGridMode) columns else listColumns
            val prefetchBuffer = AdaptiveGridCalculator.computeInfiniteScrollPrefetchBuffer(effectiveCols, state.isGridMode)
            snapshotFlow {
                if (state.isGridMode || listColumns > 1) {
                    gridState.layoutInfo.totalItemsCount to
                        (gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1)
                } else {
                    listState.layoutInfo.totalItemsCount to
                        (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1)
                }
            }
                .distinctUntilChanged()
                .collect { (total, lastVisible) ->
                    if (total > 0 && lastVisible >= total - prefetchBuffer &&
                        state.hasNextPage && !state.isLoading && !state.isLoadingMore
                    ) {
                        viewModel.onIntent(DiscoverUiIntent.LoadNextPage)
                    }
                }
        }

        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                    ),
                    title = {
                        if (activeSource != null) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                border = BorderStroke(0.5.dp, pure.cardBorder),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { showSourcePicker = true },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = activeSource.name,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = pure.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Icon(
                                        imageVector = Icons.Outlined.KeyboardArrowDown,
                                        contentDescription = "切换图源",
                                        tint = pure.textSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        } else {
                            Text("发现", style = MaterialTheme.typography.titleLarge)
                        }
                    },
                    actions = {
                        if (state.isGridMode && state.sources.isNotEmpty()) {
                            GridColumnTopBarChip(
                                columns = columns,
                                isAuto = columnSetting == 0,
                                onClick = { showColumnPicker = true },
                                modifier = Modifier.padding(end = 4.dp),
                            )
                        }
                        TextButton(onClick = { viewModel.onIntent(DiscoverUiIntent.TogglePaginationMode) }) {
                            Text(
                                text = if (state.paginationMode == DiscoverPaginationMode.INFINITE_SCROLL) "滚动" else "翻页",
                                color = pure.brandText,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                        IconButton(onClick = { viewModel.onIntent(DiscoverUiIntent.ToggleLayout) }) {
                            Icon(
                                if (state.isGridMode) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView,
                                contentDescription = "切换视图",
                            )
                        }
                        IconButton(onClick = onOpenSearch) {
                            Icon(Icons.Outlined.Search, contentDescription = "聚合搜索")
                        }
                    },
                )
            },
        ) { padding ->
            Column(modifier = Modifier.fillMaxSize().padding(padding)) {
                if (state.sources.isEmpty()) {
                    PureEmptyState(
                        icon = Icons.Outlined.Explore,
                        title = "暂无可用图源",
                        subtitle = "PureComic 不内置硬编码图源；请先前往「图源」页导入并启用规则。",
                    )
                    return@Column
                }

                if (state.categories.isNotEmpty()) {
                    ScrollableTabRow(
                        selectedTabIndex = state.selectedCategoryIndex.coerceIn(0, state.categories.lastIndex),
                        edgePadding = 16.dp,
                        containerColor = MaterialTheme.colorScheme.background,
                        divider = { HorizontalDivider(color = pure.cardBorder, thickness = 0.5.dp) },
                        indicator = { tabPositions ->
                            val idx = state.selectedCategoryIndex.coerceIn(0, tabPositions.lastIndex)
                            TabRowDefaults.SecondaryIndicator(
                                modifier = Modifier.tabIndicatorOffset(tabPositions[idx]),
                                height = 2.5.dp,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        },
                    ) {
                        state.categories.forEachIndexed { idx, tab ->
                            val selected = idx == state.selectedCategoryIndex
                            Tab(
                                selected = selected,
                                onClick = { viewModel.onIntent(DiscoverUiIntent.SelectCategory(idx)) },
                                text = {
                                    Text(
                                        text = tab.name,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        ),
                                        color = if (selected) pure.brandText else pure.textSecondary,
                                    )
                                },
                            )
                        }
                    }
                }

                if (state.isLoading && state.items.isNotEmpty()) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                state.errorMessage?.let { err ->
                    PureErrorBanner(
                        message = err,
                        onRetry = { viewModel.onIntent(DiscoverUiIntent.Retry) },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                }

                if (state.isLoading && state.items.isEmpty()) {
                    ComicGridSkeleton(columns = columns, modifier = Modifier.weight(1f))
                } else {
                    val isInfinite = state.paginationMode == DiscoverPaginationMode.INFINITE_SCROLL
                    if (state.isGridMode) {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(columns),
                            contentPadding = PaddingValues(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            items(state.items, key = { "${it.sourceId}|${it.id}" }) { item ->
                                DiscoverGridCard(item, state.imageHeaders) {
                                    onOpenDetail(item.sourceId, item.id, item.title)
                                }
                            }
                            if (isInfinite && (state.isLoadingMore || (!state.hasNextPage && state.items.isNotEmpty()))) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    DiscoverScrollFooter(isLoadingMore = state.isLoadingMore)
                                }
                            }
                        }
                    } else if (listColumns > 1) {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(listColumns),
                            contentPadding = PaddingValues(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            items(state.items, key = { "${it.sourceId}|${it.id}" }) { item ->
                                DiscoverListRow(item, state.imageHeaders) {
                                    onOpenDetail(item.sourceId, item.id, item.title)
                                }
                            }
                            if (isInfinite && (state.isLoadingMore || (!state.hasNextPage && state.items.isNotEmpty()))) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    DiscoverScrollFooter(isLoadingMore = state.isLoadingMore)
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            items(state.items, key = { "${it.sourceId}|${it.id}" }) { item ->
                                DiscoverListRow(item, state.imageHeaders) {
                                    onOpenDetail(item.sourceId, item.id, item.title)
                                }
                            }
                            if (isInfinite && (state.isLoadingMore || (!state.hasNextPage && state.items.isNotEmpty()))) {
                                item {
                                    DiscoverScrollFooter(isLoadingMore = state.isLoadingMore)
                                }
                            }
                        }
                    }

                    if (!isInfinite && state.categories.isNotEmpty()) {
                        DiscoverPagedFooter(
                            page = state.page,
                            hasNextPage = state.hasNextPage,
                            isLoading = state.isLoading,
                            onPrevious = { viewModel.onIntent(DiscoverUiIntent.LoadPreviousPage) },
                            onNext = { viewModel.onIntent(DiscoverUiIntent.LoadNextPage) },
                        )
                    }
                }
            }
        }

        if (showColumnPicker) {
            GridColumnPickerDialog(
                isLandscape = isLandscape,
                currentSetting = columnSetting,
                autoResolvedColumns = autoColumns,
                onSelect = { viewModel.onIntent(DiscoverUiIntent.SetGridColumns(isLandscape, it)) },
                onDismiss = { showColumnPicker = false },
            )
        }
    }

    if (showSourcePicker) {
        DiscoverSourcePickerSheet(
            sources = state.sources,
            selectedSourceId = state.selectedSourceId,
            onSelect = { viewModel.onIntent(DiscoverUiIntent.SelectSource(it)) },
            onDismiss = { showSourcePicker = false },
        )
    }
}
