package com.purecomic.reader.ui.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.purecomic.core.domain.model.Chapter
import com.purecomic.reader.domain.ChapterProgressAligner
import com.purecomic.reader.ui.common.AdaptiveGridCalculator
import com.purecomic.reader.ui.common.PureErrorBanner
import com.purecomic.reader.ui.theme.pureColors
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    sourceId: String,
    comicId: String,
    initialTitle: String,
    onBack: () -> Unit,
    onOpenChapter: (workId: String, sourceId: String, comicId: String, chapterPath: String, chapterTitle: String) -> Unit,
    viewModel: DetailViewModel = koinViewModel(parameters = { parametersOf(sourceId, comicId, initialTitle) }),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val pure = MaterialTheme.pureColors

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is DetailUiEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.text)
            }
        }
    }

    val openChapter: (Chapter) -> Unit = { ch ->
        val resolvedWorkId = state.workId ?: "${state.sourceId}:${state.comicId}"
        viewModel.onIntent(DetailUiIntent.RecordChapterOpen(ch, resolvedWorkId))
        onOpenChapter(
            resolvedWorkId,
            state.sourceId,
            state.comicId,
            ch.path,
            ch.title,
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surface,
                ),
                title = {
                    Text(
                        text = state.detail?.title?.ifBlank { initialTitle } ?: initialTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.onIntent(DetailUiIntent.OpenSwitchSource) }) {
                        Icon(Icons.Outlined.SwapHoriz, contentDescription = "一键换源")
                    }
                },
            )
        },
        bottomBar = {
            if (state.detail != null) {
                DetailBottomBar(
                    chapters = state.detail?.chapters.orEmpty(),
                    firstDisplayedChapter = state.displayedChapters.firstOrNull()?.chapter,
                    progress = state.progress,
                    currentReadChapterIndex = state.currentReadChapterIndex,
                    isFavorite = state.isFavorite,
                    isDownloadSelectMode = state.isDownloadSelectMode,
                    allSelected = state.selectedDownloadPaths.size == state.displayedChapters.size && state.displayedChapters.isNotEmpty(),
                    selectedCount = state.selectedDownloadPaths.size,
                    onToggleFavorite = { viewModel.onIntent(DetailUiIntent.ToggleFavorite) },
                    onStartOrContinueRead = openChapter,
                    onToggleSelectAll = { viewModel.onIntent(DetailUiIntent.SelectAllDownloadChapters) },
                    onCancelBatch = { viewModel.onIntent(DetailUiIntent.ToggleDownloadSelectMode) },
                    onConfirmBatchDownload = { viewModel.onIntent(DetailUiIntent.StartBatchDownload) },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(padding)) {
            val chapterColumns = AdaptiveGridCalculator.computeChapterGridColumns(maxWidth.value)
            Column(modifier = Modifier.fillMaxSize()) {
                if (state.isLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                state.errorMessage?.let { err ->
                    PureErrorBanner(
                        message = err,
                        onRetry = { viewModel.onIntent(DetailUiIntent.Retry) },
                        modifier = Modifier.padding(16.dp),
                    )
                }

                val detail = state.detail ?: return@Column
                val locateLastRead: () -> Unit = {
                    val targetCanonical = state.currentReadChapterIndex
                    if (targetCanonical != null) {
                        val displayPos = state.displayedChapters.indexOfFirst { it.canonicalIndex == targetCanonical }
                        if (displayPos >= 0) {
                            val lazyIndex = if (state.isChapterGrid) 2 + (displayPos / chapterColumns) else 2 + displayPos
                            scope.launch {
                                listState.animateScrollToItem(lazyIndex, scrollOffset = -64)
                            }
                        }
                    }
                }

                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Index 0: Hero header
                    item(key = "hero") {
                        DetailHeroHeader(
                            detail = detail,
                            sourceName = state.sourceName,
                            imageHeaders = state.imageHeaders,
                            selectedShuntIndex = state.selectedShuntIndex,
                            onSelectShunt = { viewModel.onIntent(DetailUiIntent.SelectShunt(it)) },
                            onSwitchSource = { viewModel.onIntent(DetailUiIntent.OpenSwitchSource) },
                        )
                    }

                    // Index 1: Chapter toolbar
                    item(key = "toolbar") {
                        DetailChapterToolbar(
                            chapterCount = detail.chapters.size,
                            isReverseOrder = state.isReverseOrder,
                            isChapterGrid = state.isChapterGrid,
                            hasLastRead = state.currentReadChapterIndex != null,
                            onLocateLastRead = locateLastRead,
                            onToggleBatchDownload = { viewModel.onIntent(DetailUiIntent.ToggleDownloadSelectMode) },
                            onToggleOrder = { viewModel.onIntent(DetailUiIntent.ToggleChapterOrder) },
                            onToggleLayout = { viewModel.onIntent(DetailUiIntent.ToggleChapterLayout) },
                        )
                    }

                    // Index 2+: Chapter grid rows or list items
                    if (state.isChapterGrid) {
                        val rows = state.displayedChapters.chunked(chapterColumns)
                        items(
                            items = rows,
                            key = { row -> "row_${row.first().canonicalIndex}_${row.first().chapter.path}" },
                        ) { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                rowItems.forEach { item ->
                                    DetailChapterGridCell(
                                        item = item,
                                        readState = ChapterProgressAligner.classifyChapterReadState(
                                            item.canonicalIndex,
                                            state.currentReadChapterIndex,
                                            state.isReverseOrder,
                                        ),
                                        downloadTask = state.chapterDownloads[item.chapter.path],
                                        isSelectMode = state.isDownloadSelectMode,
                                        isSelected = item.chapter.path in state.selectedDownloadPaths,
                                        onClick = {
                                            if (state.isDownloadSelectMode) {
                                                viewModel.onIntent(DetailUiIntent.ToggleSelectDownloadChapter(item.chapter.path))
                                            } else {
                                                openChapter(item.chapter)
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                repeat(chapterColumns - rowItems.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    } else {
                        items(
                            items = state.displayedChapters,
                            key = { "ch_${it.canonicalIndex}_${it.chapter.path}" },
                        ) { item ->
                            Row(modifier = Modifier.padding(horizontal = 16.dp)) {
                                DetailChapterListRow(
                                    item = item,
                                    readState = ChapterProgressAligner.classifyChapterReadState(
                                        item.canonicalIndex,
                                        state.currentReadChapterIndex,
                                        state.isReverseOrder,
                                    ),
                                    downloadTask = state.chapterDownloads[item.chapter.path],
                                    isSelectMode = state.isDownloadSelectMode,
                                    isSelected = item.chapter.path in state.selectedDownloadPaths,
                                    onClick = {
                                        if (state.isDownloadSelectMode) {
                                            viewModel.onIntent(DetailUiIntent.ToggleSelectDownloadChapter(item.chapter.path))
                                        } else {
                                            openChapter(item.chapter)
                                        }
                                    },
                                    onDownloadSingle = { viewModel.onIntent(DetailUiIntent.DownloadSingleChapter(item.chapter)) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.isSwitchSheetVisible) {
        ModalBottomSheet(
            onDismissRequest = { viewModel.onIntent(DetailUiIntent.DismissSwitchSource) },
            sheetMaxWidth = 640.dp,
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                Text(
                    "一键换源（保留作品与阅读进度）",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                if (state.isSearchingSwitchTargets) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                } else if (state.switchCandidates.isEmpty()) {
                    Text(
                        "未在其他启用图源中找到同名作品",
                        style = MaterialTheme.typography.bodyMedium,
                        color = pure.textSecondary,
                        modifier = Modifier.padding(16.dp),
                    )
                } else {
                    state.switchCandidates.take(20).forEach { entry ->
                        ListItem(
                            headlineContent = { Text(entry.sourceName, style = MaterialTheme.typography.titleSmall) },
                            supportingContent = {
                                Text(
                                    "${entry.summary.title} · ${entry.summary.latestUpdate}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = pure.textSecondary,
                                )
                            },
                            modifier = Modifier.clickable {
                                viewModel.onIntent(DetailUiIntent.SwitchToSource(entry))
                            },
                        )
                    }
                }
            }
        }
    }
}
