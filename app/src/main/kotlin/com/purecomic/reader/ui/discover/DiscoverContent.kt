package com.purecomic.reader.ui.discover

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.purecomic.core.domain.model.ComicSummary
import com.purecomic.reader.ui.common.COVER_ASPECT_RATIO
import com.purecomic.reader.ui.common.ComicCoverImage
import com.purecomic.reader.ui.theme.pureColors

@Composable
fun DiscoverPagedFooter(
    page: Int,
    hasNextPage: Boolean,
    isLoading: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    val pure = MaterialTheme.pureColors
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
    ) {
        Column {
            HorizontalDivider(color = pure.cardBorder, thickness = 0.5.dp)
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        enabled = page > 1 && !isLoading,
                        onClick = onPrevious,
                        shape = RoundedCornerShape(10.dp),
                    ) { Text("上一页") }
                    Text(
                        text = "第 $page 页",
                        style = MaterialTheme.typography.bodySmall,
                        color = pure.textSecondary,
                    )
                    Button(
                        enabled = hasNextPage && !isLoading,
                        onClick = onNext,
                        shape = RoundedCornerShape(10.dp),
                    ) { Text("下一页") }
                }
            }
        }
    }
}

@Composable
fun DiscoverScrollFooter(isLoadingMore: Boolean) {
    val pure = MaterialTheme.pureColors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isLoadingMore) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            Text(
                text = "正在加载下一页...",
                style = MaterialTheme.typography.labelMedium,
                color = pure.textSecondary,
                modifier = Modifier.padding(start = 8.dp),
            )
        } else {
            Text(
                text = "已加载全部",
                style = MaterialTheme.typography.labelMedium,
                color = pure.textTertiary,
            )
        }
    }
}

@Composable
fun DiscoverGridCard(
    item: ComicSummary,
    headers: Map<String, String>,
    onClick: () -> Unit,
) {
    val pure = MaterialTheme.pureColors
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(COVER_ASPECT_RATIO)
                .clip(RoundedCornerShape(10.dp)),
        ) {
            ComicCoverImage(
                url = item.coverUrl,
                headers = headers,
                cornerRadius = 10.dp,
                showBorder = true,
                modifier = Modifier.fillMaxSize(),
            )
            if (item.latestUpdate.isNotBlank()) {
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
                    text = item.latestUpdate,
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
            text = item.title,
            style = MaterialTheme.typography.titleSmall,
            color = pure.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
fun DiscoverListRow(
    item: ComicSummary,
    headers: Map<String, String>,
    onClick: () -> Unit,
) {
    val pure = MaterialTheme.pureColors
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, pure.cardBorder),
        shadowElevation = if (pure.isDark) 0.dp else 1.dp,
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ComicCoverImage(
                url = item.coverUrl,
                headers = headers,
                cornerRadius = 8.dp,
                showBorder = true,
                modifier = Modifier.size(width = 60.dp, height = 80.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = pure.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.author.isNotBlank()) {
                    Text(
                        text = item.author,
                        style = MaterialTheme.typography.bodySmall,
                        color = pure.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (item.latestUpdate.isNotBlank()) {
                    Text(
                        text = item.latestUpdate,
                        style = MaterialTheme.typography.labelMedium,
                        color = pure.brandText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
