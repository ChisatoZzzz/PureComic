package com.purecomic.feature.reader.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.purecomic.feature.reader.engine.ReaderUiIntent
import com.purecomic.feature.reader.engine.ReaderUiState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderTocBottomSheet(
    state: ReaderUiState,
    onIntent: (ReaderUiIntent) -> Unit,
) {
    val tokens = rememberReaderSheetTokens()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val isReverseOrder = state.isChapterOrderReversed

    val displayItems = remember(state.chapters, isReverseOrder) {
        val indexed = state.chapters.mapIndexed { canonicalIdx, chapter -> canonicalIdx to chapter }
        if (isReverseOrder) indexed.asReversed() else indexed
    }

    val currentDisplayPos = remember(displayItems, state.currentChapterIndex) {
        displayItems.indexOfFirst { it.first == state.currentChapterIndex }
    }

    LaunchedEffect(Unit) {
        if (currentDisplayPos >= 0) {
            runCatching { listState.scrollToItem((currentDisplayPos - 2).coerceAtLeast(0)) }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { onIntent(ReaderUiIntent.SetTocVisible(false)) },
        sheetMaxWidth = 640.dp,
        containerColor = tokens.sheetBg,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "章节目录（${state.chapters.size}）",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = tokens.textPrimary,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (currentDisplayPos >= 0) {
                        TocActionPill(
                            text = "回到当前",
                            icon = Icons.Outlined.MyLocation,
                            highlighted = true,
                            tokens = tokens,
                            onClick = {
                                scope.launch {
                                    runCatching {
                                        listState.animateScrollToItem((currentDisplayPos - 1).coerceAtLeast(0))
                                    }
                                }
                            },
                        )
                    }
                    TocActionPill(
                        text = if (isReverseOrder) "倒序" else "正序",
                        icon = Icons.Outlined.SwapVert,
                        highlighted = isReverseOrder,
                        tokens = tokens,
                        onClick = { onIntent(ReaderUiIntent.ToggleChapterOrder) },
                    )
                }
            }
            HorizontalDivider(color = tokens.cardBorder, thickness = 0.5.dp, modifier = Modifier.padding(top = 4.dp))
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
            ) {
                items(displayItems, key = { (canonicalIdx, ch) -> "${canonicalIdx}_${ch.id}" }) { (canonicalIdx, chapter) ->
                    val isCurrent = canonicalIdx == state.currentChapterIndex
                    val isRead = state.currentChapterIndex >= 0 && if (isReverseOrder) {
                        canonicalIdx > state.currentChapterIndex
                    } else {
                        canonicalIdx < state.currentChapterIndex
                    }

                    val bg = when {
                        isCurrent -> tokens.brandSoft
                        isRead -> tokens.cardDimBg
                        else -> tokens.cardBg
                    }
                    val border = when {
                        isCurrent -> BorderStroke(1.5.dp, tokens.brand)
                        isRead -> BorderStroke(0.5.dp, tokens.cardBorder.copy(alpha = 0.6f))
                        else -> BorderStroke(0.5.dp, tokens.cardBorder)
                    }
                    val titleColor = when {
                        isCurrent -> tokens.brandText
                        isRead -> tokens.textTertiary
                        else -> tokens.textPrimary
                    }

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                onIntent(ReaderUiIntent.SetTocVisible(false))
                                onIntent(ReaderUiIntent.SwitchChapter(canonicalIdx, startAtEnd = false, notifyUser = true))
                            },
                        shape = RoundedCornerShape(10.dp),
                        color = bg,
                        border = border,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = chapter.title,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                ),
                                color = titleColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            when {
                                isCurrent -> Text(
                                    text = "当前",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = tokens.onBrand,
                                    maxLines = 1,
                                    modifier = Modifier
                                        .background(tokens.brand, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                                isRead -> Text(
                                    text = "已读",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.textTertiary,
                                    maxLines = 1,
                                    modifier = Modifier
                                        .background(tokens.cardBorder.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TocActionPill(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    highlighted: Boolean,
    tokens: ReaderSheetTokens,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (highlighted) tokens.brandSoft else tokens.cardBg,
        border = BorderStroke(0.5.dp, if (highlighted) tokens.brand else tokens.cardBorder),
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = text,
                tint = if (highlighted) tokens.brandText else tokens.textSecondary,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = if (highlighted) tokens.brandText else tokens.textSecondary,
                maxLines = 1,
            )
        }
    }
}
