package com.purecomic.reader.ui.bookshelf

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.purecomic.reader.local.LocalComicManager
import com.purecomic.reader.ui.common.AdaptiveGridCalculator
import com.purecomic.reader.ui.common.GridColumnPickerDialog
import com.purecomic.reader.ui.common.GridColumnTopBarChip
import com.purecomic.reader.ui.common.PureEmptyState
import com.purecomic.reader.ui.common.PureSegmentedTabs
import com.purecomic.reader.ui.theme.pureColors
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookshelfScreen(
    onOpenSearch: () -> Unit,
    onOpenDownloads: () -> Unit = {},
    onOpenWifiTransfer: () -> Unit = {},
    onOpenDetail: (sourceId: String, comicId: String, title: String) -> Unit,
    viewModel: BookshelfViewModel = koinViewModel(),
    localComicManager: LocalComicManager = koinInject(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val pure = MaterialTheme.pureColors
    var topMenuOpen by remember { mutableStateOf(false) }
    var showColumnPicker by remember { mutableStateOf(false) }
    val favGridState = rememberLazyGridState(viewModel.savedScrollIndex(0), viewModel.savedScrollOffset(0))
    val histGridState = rememberLazyGridState(viewModel.savedScrollIndex(1), viewModel.savedScrollOffset(1))
    val favListState = rememberLazyListState(viewModel.savedScrollIndex(0), viewModel.savedScrollOffset(0))
    val histListState = rememberLazyListState(viewModel.savedScrollIndex(1), viewModel.savedScrollOffset(1))

    val zipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val msg = runCatching {
                    val res = localComicManager.importArchiveFromUri(uri)
                    "已导入：${res.title}（${res.chapterCount} 章）"
                }.getOrElse { "导入失败：${it.message ?: "未知错误"}" }
                snackbarHostState.showSnackbar(msg)
            }
        }
    }

    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            scope.launch {
                val msg = runCatching {
                    val res = localComicManager.importFolderFromTreeUri(uri)
                    "已导入：${res.title}（${res.chapterCount} 章）"
                }.getOrElse { "导入失败：${it.message ?: "未知错误"}" }
                snackbarHostState.showSnackbar(msg)
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is BookshelfUiEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.text)
            }
        }
    }

    val openItem: (BookshelfItem) -> Unit = { item ->
        if (item.activeSourceId.isNotBlank() && item.activeComicId.isNotBlank()) {
            onOpenDetail(item.activeSourceId, item.activeComicId, item.work.title)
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

        val isFavorites = state.selectedTab == 0
        val items = if (isFavorites) state.favorites else state.history
        val activeGridState = if (isFavorites) favGridState else histGridState
        val activeListState = if (isFavorites) favListState else histListState
        val usesGridState = state.isGridMode || listColumns > 1

        LaunchedEffect(state.selectedTab, activeGridState, activeListState, usesGridState, items.isNotEmpty()) {
            if (items.isEmpty()) return@LaunchedEffect
            val tab = state.selectedTab
            snapshotFlow {
                if (usesGridState) {
                    activeGridState.firstVisibleItemIndex to activeGridState.firstVisibleItemScrollOffset
                } else {
                    activeListState.firstVisibleItemIndex to activeListState.firstVisibleItemScrollOffset
                }
            }
                .distinctUntilChanged()
                .collect { (idx, offset) ->
                    viewModel.onIntent(BookshelfUiIntent.SaveScrollPosition(tab, idx, offset))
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
                    title = {
                        Text(
                            text = "书架",
                            style = MaterialTheme.typography.titleLarge,
                        )
                    },
                    actions = {
                        if (state.isGridMode) {
                            GridColumnTopBarChip(
                                columns = columns,
                                isAuto = columnSetting == 0,
                                onClick = { showColumnPicker = true },
                                modifier = Modifier.padding(end = 4.dp),
                            )
                        }
                        IconButton(onClick = onOpenDownloads) {
                            Icon(Icons.Outlined.Download, contentDescription = "离线下载")
                        }
                        IconButton(onClick = { viewModel.onIntent(BookshelfUiIntent.ToggleLayout) }) {
                            Icon(
                                if (state.isGridMode) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView,
                                contentDescription = "切换视图",
                            )
                        }
                        IconButton(onClick = onOpenSearch) {
                            Icon(Icons.Outlined.Search, contentDescription = "聚合搜索")
                        }
                        Box {
                            IconButton(onClick = { topMenuOpen = true }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "更多")
                            }
                            DropdownMenu(expanded = topMenuOpen, onDismissRequest = { topMenuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("导入本地 ZIP / CBZ") },
                                    onClick = {
                                        topMenuOpen = false
                                        zipLauncher.launch(arrayOf("application/zip", "application/x-cbz", "application/octet-stream", "*/*"))
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("导入本地文件夹") },
                                    onClick = {
                                        topMenuOpen = false
                                        folderLauncher.launch(null)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Wi-Fi 传书") },
                                    onClick = {
                                        topMenuOpen = false
                                        onOpenWifiTransfer()
                                    },
                                )
                            }
                        }
                    },
                )
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
        ) { padding ->
            Column(
                modifier = Modifier.fillMaxSize().padding(padding),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (state.isIncognito) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(pure.dangerSoft)
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.VisibilityOff,
                            contentDescription = null,
                            tint = pure.danger,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "无痕阅读已开启 · 不会记录阅读进度与历史",
                            style = MaterialTheme.typography.labelMedium,
                            color = pure.danger,
                        )
                    }
                }

                val continueItem = state.history.firstOrNull {
                    it.activeSourceId.isNotBlank() && it.activeComicId.isNotBlank()
                }
                if (continueItem != null) {
                    ContinueReadingCard(
                        item = continueItem,
                        onClick = { openItem(continueItem) },
                        modifier = Modifier
                            .widthIn(max = 840.dp)
                            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 2.dp),
                    )
                }

                PureSegmentedTabs(
                    tabs = listOf("收藏 (${state.favorites.size})", "历史 (${state.history.size})"),
                    selectedIndex = state.selectedTab,
                    onSelect = { viewModel.onIntent(BookshelfUiIntent.SelectTab(it)) },
                    modifier = Modifier
                        .widthIn(max = 840.dp)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )

                val isFavorites = state.selectedTab == 0
                val items = if (isFavorites) state.favorites else state.history

                if (items.isEmpty()) {
                    PureEmptyState(
                        icon = if (isFavorites) Icons.AutoMirrored.Outlined.MenuBook else Icons.Outlined.History,
                        title = if (isFavorites) "书架还是空的" else "暂无阅读历史",
                        subtitle = if (isFavorites) {
                            "可通过右上角搜索、在「发现」中收藏漫画，或导入本地 ZIP/CBZ 压缩包。"
                        } else {
                            "开始阅读任意漫画后，最近的阅读进度会显示在这里。"
                        },
                        actionLabel = if (isFavorites) "去搜索漫画" else null,
                        onAction = if (isFavorites) onOpenSearch else null,
                    )
                } else if (state.isGridMode) {
                    LazyVerticalGrid(
                        state = activeGridState,
                        columns = GridCells.Fixed(columns),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(items, key = { it.work.workId }) { item ->
                            ShelfGridItem(
                                item = item,
                                onClick = { openItem(item) },
                                onIntent = viewModel::onIntent,
                            )
                        }
                    }
                } else if (listColumns > 1) {
                    LazyVerticalGrid(
                        state = activeGridState,
                        columns = GridCells.Fixed(listColumns),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(items, key = { it.work.workId }) { item ->
                            ShelfListItem(
                                item = item,
                                onClick = { openItem(item) },
                                onIntent = viewModel::onIntent,
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        state = activeListState,
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(items, key = { it.work.workId }) { item ->
                            ShelfListItem(
                                item = item,
                                onClick = { openItem(item) },
                                onIntent = viewModel::onIntent,
                            )
                        }
                    }
                }
            }
        }

        if (showColumnPicker) {
            GridColumnPickerDialog(
                isLandscape = isLandscape,
                currentSetting = columnSetting,
                autoResolvedColumns = autoColumns,
                onSelect = { viewModel.onIntent(BookshelfUiIntent.SetGridColumns(isLandscape, it)) },
                onDismiss = { showColumnPicker = false },
            )
        }
    }
}
