package com.purecomic.reader.ui.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.purecomic.reader.domain.AggregatedComic
import com.purecomic.reader.domain.SearchTextNormalizer
import com.purecomic.reader.domain.SourceSearchEntry
import com.purecomic.reader.ui.common.ComicCoverImage
import com.purecomic.reader.ui.common.PureStatusPill
import com.purecomic.reader.ui.theme.pureColors

@Composable
fun SearchTopBar(
    query: String,
    isSearching: Boolean,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onCancel: () -> Unit,
) {
    val pure = MaterialTheme.pureColors
    Surface(
        color = MaterialTheme.colorScheme.background,
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 4.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "返回",
                    tint = pure.textPrimary,
                )
            }
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp),
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(0.5.dp, pure.cardBorder),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = pure.textTertiary,
                        modifier = Modifier.size(18.dp),
                    )
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text(
                                text = "搜索漫画名或作者...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = pure.textTertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = onQueryChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = pure.textPrimary),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (query.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "清空",
                            tint = pure.textTertiary,
                            modifier = Modifier
                                .size(18.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { onQueryChange("") },
                        )
                    }
                }
            }
            TextButton(onClick = if (isSearching) onCancel else onSearch) {
                Text(
                    text = if (isSearching) "取消" else "搜索",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isSearching) pure.danger else pure.brandText,
                )
            }
        }
    }
}

@Composable
fun SearchTogglePill(
    label: String,
    selected: Boolean,
    showDropdown: Boolean = false,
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
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = if (selected) pure.brandText else pure.textSecondary,
                maxLines = 1,
            )
            if (showDropdown) {
                Icon(
                    imageVector = Icons.Outlined.KeyboardArrowDown,
                    contentDescription = null,
                    tint = if (selected) pure.brandText else pure.textTertiary,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

@Composable
fun SearchIssueBanner(
    cfCount: Int,
    failedCount: Int,
    onOpenSheet: () -> Unit,
    onQuickVerify: () -> Unit,
    onQuickRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pure = MaterialTheme.pureColors
    val tint = if (cfCount > 0) pure.warning else pure.danger
    val bg = if (cfCount > 0) pure.warningSoft else pure.dangerSoft
    val summary = buildList {
        if (cfCount > 0) add("$cfCount 个源需过盾")
        if (failedCount > 0) add("$failedCount 个源失败")
    }.joinToString(" · ")

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onOpenSheet),
        shape = RoundedCornerShape(12.dp),
        color = bg,
        border = BorderStroke(0.5.dp, tint.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = if (cfCount > 0) Icons.Outlined.Shield else Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.labelMedium,
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (cfCount > 0) {
                TextButton(onClick = onQuickVerify) {
                    Text("过盾", color = tint, fontWeight = FontWeight.SemiBold)
                }
            }
            if (failedCount > 0) {
                TextButton(onClick = onQuickRetry) {
                    Text("重试", color = pure.danger, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun SearchExactHiddenBanner(
    matchedCount: Int,
    hiddenCount: Int,
    onShowAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pure = MaterialTheme.pureColors
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onShowAll),
        shape = RoundedCornerShape(10.dp),
        color = pure.brandSoft,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "精准匹配 $matchedCount 部 · 已隐藏 $hiddenCount 条泛结果",
                style = MaterialTheme.typography.labelMedium,
                color = pure.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "点击显示全部",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = pure.brandText,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

private fun buildHighlightedTitle(
    title: String,
    query: String,
    highlightColor: Color,
): AnnotatedString {
    val ranges = SearchTextNormalizer.findHighlightRanges(title, query)
    if (ranges.isEmpty()) return AnnotatedString(title)
    return buildAnnotatedString {
        append(title)
        ranges.forEach { range ->
            val start = range.first.coerceIn(0, title.length)
            val end = (range.last + 1).coerceIn(start, title.length)
            if (start < end) {
                addStyle(
                    style = SpanStyle(color = highlightColor, fontWeight = FontWeight.Bold),
                    start = start,
                    end = end,
                )
            }
        }
    }
}

@Composable
fun SearchAggregatedCard(
    comic: AggregatedComic,
    highlightQuery: String = "",
    headers: Map<String, String>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pure = MaterialTheme.pureColors
    Surface(
        modifier = modifier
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
                url = comic.coverUrl,
                headers = headers,
                cornerRadius = 8.dp,
                showBorder = true,
                modifier = Modifier.size(width = 60.dp, height = 80.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = buildHighlightedTitle(comic.displayTitle, highlightQuery, pure.brandText),
                        style = MaterialTheme.typography.titleMedium,
                        color = pure.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    PureStatusPill(
                        text = "${comic.entries.size} 源",
                        textColor = pure.brandText,
                        bgColor = pure.brandSoft,
                        roundedFull = true,
                    )
                }
                val meta = buildList {
                    if (comic.author.isNotBlank()) add(comic.author)
                    if (comic.latestUpdate.isNotBlank()) add(comic.latestUpdate)
                }.joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = pure.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val shown = comic.entries.take(3)
                val extra = comic.entries.size - shown.size
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    shown.forEach { entry ->
                        PureStatusPill(
                            text = entry.sourceName,
                            textColor = pure.textSecondary,
                            bgColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                    }
                    if (extra > 0) {
                        PureStatusPill(
                            text = "+$extra",
                            textColor = pure.brandText,
                            bgColor = pure.brandSoft,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SearchSourceEntryCard(
    entry: SourceSearchEntry,
    highlightQuery: String = "",
    headers: Map<String, String>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pure = MaterialTheme.pureColors
    Surface(
        modifier = modifier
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
                url = entry.summary.coverUrl,
                headers = headers,
                cornerRadius = 8.dp,
                showBorder = true,
                modifier = Modifier.size(width = 51.dp, height = 68.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = buildHighlightedTitle(entry.summary.title, highlightQuery, pure.brandText),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = pure.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.summary.author.isNotBlank()) {
                    Text(
                        text = entry.summary.author,
                        style = MaterialTheme.typography.bodySmall,
                        color = pure.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (entry.summary.latestUpdate.isNotBlank()) {
                    Text(
                        text = entry.summary.latestUpdate,
                        style = MaterialTheme.typography.labelSmall,
                        color = pure.brandText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
