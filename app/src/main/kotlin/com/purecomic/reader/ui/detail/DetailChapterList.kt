package com.purecomic.reader.ui.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.purecomic.core.domain.model.Chapter
import com.purecomic.core.domain.model.DownloadStatus
import com.purecomic.core.domain.model.DownloadTask
import com.purecomic.core.domain.model.ReadingProgress
import com.purecomic.reader.domain.ChapterProgressAligner
import com.purecomic.reader.domain.ChapterReadState
import com.purecomic.reader.ui.common.PureStatusPill
import com.purecomic.reader.ui.theme.pureColors

@Composable
fun DetailChapterToolbar(
    chapterCount: Int,
    isReverseOrder: Boolean,
    isChapterGrid: Boolean,
    hasLastRead: Boolean,
    onLocateLastRead: () -> Unit,
    onToggleBatchDownload: () -> Unit,
    onToggleOrder: () -> Unit,
    onToggleLayout: () -> Unit,
) {
    val pure = MaterialTheme.pureColors
    Column(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
        HorizontalDivider(color = pure.cardBorder, thickness = 0.5.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "章节 ($chapterCount)",
                    style = MaterialTheme.typography.titleMedium,
                    color = pure.textPrimary,
                )
                if (hasLastRead) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = pure.brandSoft,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(onClick = onLocateLastRead),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MyLocation,
                                contentDescription = "定位上次读到",
                                tint = pure.brandText,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = "定位上次",
                                style = MaterialTheme.typography.labelSmall,
                                color = pure.brandText,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onToggleBatchDownload) {
                    Icon(Icons.Outlined.Download, contentDescription = "批量下载", tint = pure.textSecondary)
                }
                IconButton(onClick = onToggleOrder) {
                    Icon(
                        Icons.Outlined.SwapVert,
                        contentDescription = if (isReverseOrder) "切换为正序" else "切换为倒序",
                        tint = if (isReverseOrder) pure.brandText else pure.textSecondary,
                    )
                }
                IconButton(onClick = onToggleLayout) {
                    Icon(
                        if (isChapterGrid) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView,
                        contentDescription = "网格/列表",
                        tint = pure.textSecondary,
                    )
                }
            }
        }
    }
}

@Composable
fun DetailChapterGridCell(
    item: DetailChapterItem,
    readState: ChapterReadState,
    downloadTask: DownloadTask?,
    isSelectMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pure = MaterialTheme.pureColors
    val bgColor = when {
        isSelected -> MaterialTheme.colorScheme.primaryContainer
        readState == ChapterReadState.CURRENT -> pure.brandSoft
        readState == ChapterReadState.READ -> MaterialTheme.colorScheme.surfaceContainerLow
        else -> MaterialTheme.colorScheme.surface
    }
    val border = when {
        isSelected -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        readState == ChapterReadState.CURRENT -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        readState == ChapterReadState.READ -> BorderStroke(0.5.dp, pure.cardBorder.copy(alpha = 0.55f))
        else -> BorderStroke(0.5.dp, pure.cardBorder)
    }
    val textColor = when {
        isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
        readState == ChapterReadState.CURRENT -> pure.brandText
        readState == ChapterReadState.READ -> pure.textTertiary
        else -> pure.textPrimary
    }

    Surface(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        border = border,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = item.chapter.title,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (readState == ChapterReadState.CURRENT) FontWeight.Bold else FontWeight.Medium,
                ),
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (isSelectMode && isSelected) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = "已选",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 2.dp).size(13.dp),
                )
            } else if (downloadTask?.status == DownloadStatus.COMPLETED) {
                Box(
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(pure.success),
                )
            }
        }
    }
}

@Composable
fun DetailChapterListRow(
    item: DetailChapterItem,
    readState: ChapterReadState,
    downloadTask: DownloadTask?,
    isSelectMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onDownloadSingle: () -> Unit,
) {
    val pure = MaterialTheme.pureColors
    val bgColor = when {
        isSelected -> MaterialTheme.colorScheme.primaryContainer
        readState == ChapterReadState.CURRENT -> pure.brandSoft
        readState == ChapterReadState.READ -> MaterialTheme.colorScheme.surfaceContainerLow
        else -> MaterialTheme.colorScheme.surface
    }
    val border = when {
        isSelected -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        readState == ChapterReadState.CURRENT -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        readState == ChapterReadState.READ -> BorderStroke(0.5.dp, pure.cardBorder.copy(alpha = 0.55f))
        else -> BorderStroke(0.5.dp, pure.cardBorder)
    }
    val textColor = when {
        isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
        readState == ChapterReadState.CURRENT -> pure.brandText
        readState == ChapterReadState.READ -> pure.textTertiary
        else -> pure.textPrimary
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        border = border,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(start = 12.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = item.chapter.title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (readState == ChapterReadState.CURRENT) FontWeight.Bold else FontWeight.Normal,
                ),
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            when (readState) {
                ChapterReadState.CURRENT -> PureStatusPill(
                    text = "上次读到",
                    textColor = MaterialTheme.colorScheme.onPrimary,
                    bgColor = MaterialTheme.colorScheme.primary,
                )
                ChapterReadState.READ -> PureStatusPill(
                    text = "已读",
                    textColor = pure.textTertiary,
                    bgColor = MaterialTheme.colorScheme.surfaceVariant,
                )
                ChapterReadState.UNREAD -> Unit
            }
            when (downloadTask?.status) {
                DownloadStatus.COMPLETED -> Icon(
                    Icons.Outlined.CheckCircle,
                    contentDescription = "已下载",
                    tint = pure.success,
                    modifier = Modifier.padding(end = 8.dp).size(18.dp),
                )
                DownloadStatus.DOWNLOADING, DownloadStatus.PENDING -> PureStatusPill(
                    text = "下载中",
                    textColor = pure.info,
                    bgColor = pure.infoSoft,
                    modifier = Modifier.padding(end = 6.dp),
                )
                DownloadStatus.PARTIAL_FAILED -> PureStatusPill(
                    text = "待重试",
                    textColor = pure.danger,
                    bgColor = pure.dangerSoft,
                    modifier = Modifier.padding(end = 6.dp),
                )
                else -> if (!isSelectMode) {
                    IconButton(onClick = onDownloadSingle) {
                        Icon(
                            Icons.Outlined.Download,
                            contentDescription = "下载本章",
                            tint = pure.textSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                } else if (isSelected) {
                    Icon(
                        Icons.Outlined.CheckCircle,
                        contentDescription = "已选",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(end = 8.dp).size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun DetailBottomBar(
    chapters: List<Chapter>,
    firstDisplayedChapter: Chapter? = chapters.firstOrNull(),
    progress: ReadingProgress?,
    currentReadChapterIndex: Int?,
    isFavorite: Boolean,
    isDownloadSelectMode: Boolean,
    allSelected: Boolean,
    selectedCount: Int,
    onToggleFavorite: () -> Unit,
    onStartOrContinueRead: (Chapter) -> Unit,
    onToggleSelectAll: () -> Unit,
    onCancelBatch: () -> Unit,
    onConfirmBatchDownload: () -> Unit,
) {
    val pure = MaterialTheme.pureColors
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        shadowElevation = if (pure.isDark) 0.dp else 6.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            HorizontalDivider(color = pure.cardBorder, thickness = 0.5.dp)
            if (isDownloadSelectMode) {
                Row(
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onToggleSelectAll) {
                        Text(if (allSelected) "取消全选" else "全选")
                    }
                    OutlinedButton(
                        onClick = onCancelBatch,
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("取消")
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Button(
                        enabled = selectedCount > 0,
                        onClick = onConfirmBatchDownload,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(44.dp),
                    ) {
                        Text("下载所选 ($selectedCount)")
                    }
                }
            } else {
                val targetChapter = when {
                    chapters.isEmpty() -> null
                    currentReadChapterIndex != null -> chapters.getOrNull(currentReadChapterIndex) ?: firstDisplayedChapter
                    else -> firstDisplayedChapter ?: chapters.first()
                }
                val ctaText = when {
                    targetChapter == null -> "暂无章节"
                    progress != null && currentReadChapterIndex != null ->
                        "继续阅读 · ${targetChapter.title}（第 ${progress.pageIndex + 1} 页）"
                    else -> "开始阅读 · ${targetChapter.title}"
                }
                Row(
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onToggleFavorite)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = "收藏",
                            tint = if (isFavorite) pure.danger else pure.textSecondary,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = if (isFavorite) "已收藏" else "收藏",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isFavorite) pure.danger else pure.textSecondary,
                        )
                    }
                    Button(
                        enabled = targetChapter != null,
                        onClick = { targetChapter?.let(onStartOrContinueRead) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier.weight(1f).height(46.dp),
                    ) {
                        Text(
                            text = ctaText,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
