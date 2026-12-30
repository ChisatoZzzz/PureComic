package com.purecomic.reader.ui.bookshelf

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.purecomic.reader.local.LocalComicSource
import com.purecomic.reader.ui.common.COVER_ASPECT_RATIO
import com.purecomic.reader.ui.common.ComicCoverImage
import com.purecomic.reader.ui.common.PureStatusPill
import com.purecomic.reader.ui.theme.pureColors

@Composable
fun ContinueReadingCard(
    item: BookshelfItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pure = MaterialTheme.pureColors
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, pure.cardBorder),
        shadowElevation = if (pure.isDark) 0.dp else 1.dp,
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ComicCoverImage(
                url = item.work.coverUrl,
                headers = item.headers,
                cornerRadius = 8.dp,
                showBorder = true,
                modifier = Modifier.size(width = 48.dp, height = 64.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "继续阅读",
                    style = MaterialTheme.typography.labelSmall,
                    color = pure.brandText,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = item.work.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = pure.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val progressText = item.progress?.let {
                    "上次读至 第 ${it.chapterIndex + 1} 话 · 第 ${it.pageIndex + 1} 页"
                } ?: item.lastChapterTitle
                if (progressText.isNotBlank()) {
                    Text(
                        text = progressText,
                        style = MaterialTheme.typography.bodySmall,
                        color = pure.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primary,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PlayArrow,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = "续读",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShelfGridItem(
    item: BookshelfItem,
    onClick: () -> Unit,
    onIntent: (BookshelfUiIntent) -> Unit,
) {
    val pure = MaterialTheme.pureColors
    var menuOpen by remember { mutableStateOf(false) }
    val isLocal = item.activeSourceId == LocalComicSource.SOURCE_ID

    Box {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .combinedClickable(onClick = onClick, onLongClick = { menuOpen = true }),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(COVER_ASPECT_RATIO)
                    .clip(RoundedCornerShape(10.dp)),
            ) {
                ComicCoverImage(
                    url = item.work.coverUrl,
                    headers = item.headers,
                    cornerRadius = 10.dp,
                    showBorder = true,
                    modifier = Modifier.fillMaxSize(),
                )
                if (item.work.isPinned) {
                    PureStatusPill(
                        text = "置顶",
                        textColor = MaterialTheme.colorScheme.onPrimary,
                        bgColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
                        modifier = Modifier.align(Alignment.TopStart).padding(5.dp),
                    )
                }
                if (isLocal) {
                    PureStatusPill(
                        text = "本地",
                        textColor = Color.White,
                        bgColor = pure.purple.copy(alpha = 0.88f),
                        modifier = Modifier.align(Alignment.TopEnd).padding(5.dp),
                    )
                }
                val bottomBadge = item.progress?.let { "读至第 ${it.chapterIndex + 1} 话" }
                    ?: item.lastChapterTitle.takeIf { it.isNotBlank() }
                if (bottomBadge != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(34.dp)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)),
                                ),
                            ),
                    )
                    Text(
                        text = bottomBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
            }
            Text(
                text = item.work.title,
                style = MaterialTheme.typography.titleSmall,
                color = pure.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        ShelfItemMenu(menuOpen, item, onDismiss = { menuOpen = false }, onIntent = onIntent)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShelfListItem(
    item: BookshelfItem,
    onClick: () -> Unit,
    onIntent: (BookshelfUiIntent) -> Unit,
) {
    val pure = MaterialTheme.pureColors
    var menuOpen by remember { mutableStateOf(false) }
    val isLocal = item.activeSourceId == LocalComicSource.SOURCE_ID

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(onClick = onClick, onLongClick = { menuOpen = true }),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, pure.cardBorder),
        shadowElevation = if (pure.isDark) 0.dp else 1.dp,
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ComicCoverImage(
                url = item.work.coverUrl,
                headers = item.headers,
                cornerRadius = 8.dp,
                showBorder = true,
                modifier = Modifier.size(width = 60.dp, height = 80.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = item.work.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = pure.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (item.work.isPinned) {
                        PureStatusPill("置顶", pure.brandText, pure.brandSoft)
                    }
                    if (isLocal) {
                        PureStatusPill("本地", pure.purple, pure.purpleSoft)
                    }
                }
                if (item.work.author.isNotBlank()) {
                    Text(
                        text = item.work.author,
                        style = MaterialTheme.typography.bodySmall,
                        color = pure.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val subtitle = item.progress?.let {
                    "读至第 ${it.chapterIndex + 1} 话 · 第 ${it.pageIndex + 1} 页"
                } ?: item.lastChapterTitle
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = pure.brandText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "操作", tint = pure.textSecondary)
                }
                ShelfItemMenu(menuOpen, item, onDismiss = { menuOpen = false }, onIntent = onIntent)
            }
        }
    }
}

@Composable
private fun ShelfItemMenu(
    expanded: Boolean,
    item: BookshelfItem,
    onDismiss: () -> Unit,
    onIntent: (BookshelfUiIntent) -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text(if (item.work.isPinned) "取消置顶" else "置顶") },
            onClick = {
                onDismiss()
                onIntent(BookshelfUiIntent.TogglePin(item.work.workId, item.work.isPinned))
            },
        )
        if (item.work.isFavorite) {
            DropdownMenuItem(
                text = { Text("取消收藏") },
                onClick = {
                    onDismiss()
                    onIntent(BookshelfUiIntent.RemoveFavorite(item.work.workId))
                },
            )
        }
    }
}
