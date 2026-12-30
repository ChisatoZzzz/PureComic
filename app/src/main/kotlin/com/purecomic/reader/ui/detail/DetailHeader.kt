package com.purecomic.reader.ui.detail

import android.os.Build
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.purecomic.core.domain.model.ComicDetail
import com.purecomic.reader.ui.common.ComicCoverImage
import com.purecomic.reader.ui.common.PureStatusPill
import com.purecomic.reader.ui.theme.pureColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailHeroHeader(
    detail: ComicDetail,
    sourceName: String,
    imageHeaders: Map<String, String>,
    selectedShuntIndex: Int,
    onSelectShunt: (Int) -> Unit,
    onSwitchSource: () -> Unit,
) {
    val pure = MaterialTheme.pureColors
    val pageBg = MaterialTheme.colorScheme.background
    var introExpanded by remember(detail.id) { mutableStateOf(false) }
    var introHasOverflow by remember(detail.id) { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        // Immersive hero backdrop: safe low-alpha cover + smooth vertical gradient on all API 24+,
        // progressive Modifier.blur layered only on Android 12+ (API 31+).
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val isWide = maxWidth.value >= 600f
            val coverWidth = if (isWide) 124.dp else 108.dp
            val coverHeight = if (isWide) 165.dp else 144.dp
            if (detail.coverUrl.isNotBlank()) {
                val bgModifier = Modifier
                    .matchParentSize()
                    .alpha(if (pure.isDark) 0.28f else 0.22f)
                    .let { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) it.blur(20.dp) else it }
                ComicCoverImage(
                    url = detail.coverUrl,
                    headers = imageHeaders,
                    contentScale = ContentScale.Crop,
                    showBorder = false,
                    modifier = bgModifier,
                )
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                pageBg.copy(alpha = if (pure.isDark) 0.25f else 0.15f),
                                pageBg.copy(alpha = 0.72f),
                                pageBg,
                            ),
                        ),
                    ),
            )

            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Row(
                    modifier = Modifier
                        .widthIn(max = 960.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (isWide) 18.dp else 14.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        shadowElevation = if (pure.isDark) 0.dp else 6.dp,
                        modifier = Modifier.size(width = coverWidth, height = coverHeight),
                    ) {
                        ComicCoverImage(
                            url = detail.coverUrl,
                            headers = imageHeaders,
                            cornerRadius = 10.dp,
                            showBorder = true,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = detail.title,
                            style = MaterialTheme.typography.headlineSmall,
                            color = pure.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (detail.author.isNotBlank()) {
                            Text(
                                text = detail.author,
                                style = MaterialTheme.typography.bodyMedium,
                                color = pure.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(top = 2.dp),
                        ) {
                            if (sourceName.isNotBlank()) {
                                PureStatusPill(
                                    text = sourceName,
                                    textColor = pure.brandText,
                                    bgColor = pure.brandSoft,
                                    dotColor = MaterialTheme.colorScheme.primary,
                                )
                            }
                            if (detail.status.isNotBlank()) {
                                val isDone = detail.status.contains("完结")
                                PureStatusPill(
                                    text = detail.status,
                                    textColor = if (isDone) pure.success else pure.info,
                                    bgColor = if (isDone) pure.successSoft else pure.infoSoft,
                                )
                            }
                        }
                        if (detail.updatedAt.isNotBlank()) {
                            Text(
                                text = "更新：${detail.updatedAt}",
                                style = MaterialTheme.typography.bodySmall,
                                color = pure.textTertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                            border = BorderStroke(0.5.dp, pure.cardBorder),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(onClick = onSwitchSource),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.SwapHoriz,
                                    contentDescription = null,
                                    tint = pure.textPrimary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "一键换源",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = pure.textPrimary,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (detail.intro.isNotBlank()) {
            Column(
                modifier = Modifier
                    .widthIn(max = 960.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp)
                    .animateContentSize(),
            ) {
                Text(
                    text = detail.intro.trim(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = pure.textSecondary,
                    maxLines = if (introExpanded) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { result ->
                        if (!introExpanded) introHasOverflow = result.hasVisualOverflow
                    },
                )
                if (introHasOverflow || introExpanded || detail.intro.length > 72) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.End)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { introExpanded = !introExpanded }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (introExpanded) "收起" else "展开简介",
                            style = MaterialTheme.typography.labelMedium,
                            color = pure.brandText,
                            fontWeight = FontWeight.Medium,
                        )
                        Icon(
                            imageVector = if (introExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = null,
                            tint = pure.brandText,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        if (detail.shunts.isNotEmpty()) {
            LazyRow(
                modifier = Modifier
                    .widthIn(max = 960.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(detail.shunts.indices.toList()) { idx ->
                    val selected = idx == selectedShuntIndex
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectShunt(idx) },
                        label = { Text(detail.shunts[idx].name, style = MaterialTheme.typography.labelMedium) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = pure.brandSoft,
                            selectedLabelColor = pure.brandText,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = pure.cardBorder,
                            selectedBorderColor = MaterialTheme.colorScheme.primary,
                        ),
                    )
                }
            }
        }
    }
}
