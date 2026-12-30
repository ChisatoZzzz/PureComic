package com.purecomic.reader.ui.downloads

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.purecomic.core.domain.model.DownloadStatus
import com.purecomic.reader.ui.common.PureEmptyState
import com.purecomic.reader.ui.common.PureGroupedCard
import com.purecomic.reader.ui.common.PureStatusPill
import com.purecomic.reader.ui.settings.formatStorageSize
import com.purecomic.reader.ui.theme.pureColors
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    onBack: () -> Unit,
    viewModel: DownloadsViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val pure = MaterialTheme.pureColors
    var confirmClearAll by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is DownloadsUiEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.text)
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = { Text("离线下载", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    if (state.items.isNotEmpty()) {
                        IconButton(onClick = { confirmClearAll = true }) {
                            Icon(Icons.Outlined.DeleteSweep, contentDescription = "清空全部", tint = pure.danger)
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 840.dp)
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
            val completedCount = state.items.count { it.task.status == DownloadStatus.COMPLETED }
            val activeCount = state.items.count {
                it.task.status == DownloadStatus.DOWNLOADING || it.task.status == DownloadStatus.PENDING
            }
            val issueCount = state.items.count {
                it.task.status == DownloadStatus.FAILED || it.task.status == DownloadStatus.PARTIAL_FAILED
            }

            PureGroupedCard(modifier = Modifier.padding(top = 4.dp)) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "本地离线缓存占用",
                                style = MaterialTheme.typography.labelMedium,
                                color = pure.textSecondary,
                            )
                            Text(
                                text = formatStorageSize(state.totalSizeBytes),
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                color = pure.brandText,
                            )
                        }
                        if (state.items.isNotEmpty()) {
                            TextButton(onClick = { confirmClearAll = true }) {
                                Text("清空全部", color = pure.danger)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PureStatusPill(
                            text = "总计 ${state.items.size}",
                            textColor = pure.textSecondary,
                            bgColor = MaterialTheme.colorScheme.surfaceVariant,
                            roundedFull = true,
                        )
                        PureStatusPill(
                            text = "已完成 $completedCount",
                            textColor = pure.success,
                            bgColor = pure.successSoft,
                            roundedFull = true,
                        )
                        if (activeCount > 0) {
                            PureStatusPill(
                                text = "进行中 $activeCount",
                                textColor = pure.info,
                                bgColor = pure.infoSoft,
                                roundedFull = true,
                            )
                        }
                        if (issueCount > 0) {
                            PureStatusPill(
                                text = "异常 $issueCount",
                                textColor = pure.danger,
                                bgColor = pure.dangerSoft,
                                roundedFull = true,
                            )
                        }
                    }
                }
            }

            if (state.items.isEmpty()) {
                PureEmptyState(
                    icon = Icons.Outlined.Download,
                    title = "暂无下载任务",
                    subtitle = "在漫画详情页点击「批量下载」即可离线缓存章节，离线也能顺畅阅读。",
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(top = 2.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    items(state.items, key = { it.task.taskId }) { item ->
                        DownloadItemCard(item = item, onIntent = viewModel::onIntent)
                    }
                }
            }
            }
        }
    }

    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            title = { Text("清空全部下载") },
            text = { Text("将删除全部已下载章节的本地缓存文件和任务记录，确定继续吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearAll = false
                        viewModel.onIntent(DownloadsUiIntent.ClearAll)
                    },
                ) { Text("确定清空", color = pure.danger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearAll = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun DownloadItemCard(
    item: DownloadDisplayItem,
    onIntent: (DownloadsUiIntent) -> Unit,
) {
    val pure = MaterialTheme.pureColors
    val task = item.task
    val progress = if (task.totalPages > 0) {
        (task.downloadedPages.toFloat() / task.totalPages).coerceIn(0f, 1f)
    } else {
        0f
    }

    val (statusText, statusTint, statusBg) = when (task.status) {
        DownloadStatus.PENDING -> Triple("等待中", pure.textSecondary, MaterialTheme.colorScheme.surfaceVariant)
        DownloadStatus.DOWNLOADING -> Triple("下载中", pure.info, pure.infoSoft)
        DownloadStatus.PAUSED -> Triple("已暂停", pure.warning, pure.warningSoft)
        DownloadStatus.COMPLETED -> Triple("已完成", pure.success, pure.successSoft)
        DownloadStatus.PARTIAL_FAILED -> Triple("部分失败 (${task.failedPages.size}页)", pure.danger, pure.dangerSoft)
        DownloadStatus.FAILED -> Triple("下载失败", pure.danger, pure.dangerSoft)
    }
    val barColor = when (task.status) {
        DownloadStatus.COMPLETED -> pure.success
        DownloadStatus.FAILED, DownloadStatus.PARTIAL_FAILED -> pure.danger
        DownloadStatus.PAUSED -> pure.warning
        else -> MaterialTheme.colorScheme.primary
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, pure.cardBorder),
        shadowElevation = if (pure.isDark) 0.dp else 1.dp,
    ) {
        Column(
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = item.workTitle,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = pure.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = item.chapterTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = pure.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row {
                    when (task.status) {
                        DownloadStatus.DOWNLOADING, DownloadStatus.PENDING -> {
                            IconButton(onClick = { onIntent(DownloadsUiIntent.Pause(task.taskId)) }) {
                                Icon(Icons.Outlined.Pause, contentDescription = "暂停", tint = pure.textSecondary)
                            }
                        }
                        DownloadStatus.PAUSED, DownloadStatus.FAILED -> {
                            IconButton(onClick = { onIntent(DownloadsUiIntent.Resume(task.taskId)) }) {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = "继续", tint = pure.brandText)
                            }
                        }
                        DownloadStatus.PARTIAL_FAILED -> {
                            IconButton(onClick = { onIntent(DownloadsUiIntent.RetryFailed(task.taskId)) }) {
                                Icon(Icons.Outlined.Refresh, contentDescription = "重试失败页", tint = pure.danger)
                            }
                        }
                        DownloadStatus.COMPLETED -> Unit
                    }
                    IconButton(onClick = { onIntent(DownloadsUiIntent.Delete(task.taskId)) }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "删除", tint = pure.textTertiary)
                    }
                }
            }

            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 6.dp)
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = barColor,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )

            Row(
                modifier = Modifier.fillMaxWidth().padding(end = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PureStatusPill(
                    text = statusText,
                    textColor = statusTint,
                    bgColor = statusBg,
                    roundedFull = true,
                )
                Text(
                    text = "${task.downloadedPages}/${task.totalPages} 页",
                    style = MaterialTheme.typography.labelSmall,
                    color = pure.textSecondary,
                )
            }
        }
    }
}
