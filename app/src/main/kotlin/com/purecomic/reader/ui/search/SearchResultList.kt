package com.purecomic.reader.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.purecomic.reader.domain.AggregatedComic
import com.purecomic.reader.ui.common.PureStatusPill
import com.purecomic.reader.ui.theme.pureColors

@Composable
fun SearchResultList(
    results: List<AggregatedComic>,
    viewMode: SearchViewMode,
    columns: Int,
    activeQuery: String,
    sourceHeaders: Map<String, Map<String, String>>,
    listState: LazyListState,
    onOpenDetail: (sourceId: String, comicId: String, title: String) -> Unit,
    onOpenSourceChooser: (AggregatedComic) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pure = MaterialTheme.pureColors
    val safeCols = columns.coerceIn(1, 2)

    if (viewMode == SearchViewMode.AGGREGATED) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = modifier,
        ) {
            if (safeCols == 1) {
                items(results, key = { it.normalizedTitle }) { comic ->
                    val firstEntry = comic.entries.first()
                    val headers = sourceHeaders[firstEntry.sourceId].orEmpty()
                    SearchAggregatedCard(
                        comic = comic,
                        highlightQuery = activeQuery,
                        headers = headers,
                        onClick = {
                            if (comic.entries.size == 1) {
                                onOpenDetail(firstEntry.sourceId, firstEntry.summary.id, comic.displayTitle)
                            } else {
                                onOpenSourceChooser(comic)
                            }
                        },
                    )
                }
            } else {
                val rows = results.chunked(safeCols)
                items(rows, key = { row -> "row_${row.first().normalizedTitle}" }) { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        rowItems.forEach { comic ->
                            val firstEntry = comic.entries.first()
                            val headers = sourceHeaders[firstEntry.sourceId].orEmpty()
                            SearchAggregatedCard(
                                comic = comic,
                                highlightQuery = activeQuery,
                                headers = headers,
                                onClick = {
                                    if (comic.entries.size == 1) {
                                        onOpenDetail(firstEntry.sourceId, firstEntry.summary.id, comic.displayTitle)
                                    } else {
                                        onOpenSourceChooser(comic)
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(safeCols - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    } else {
        val grouped = remember(results) {
            results
                .flatMap { it.entries }
                .groupBy { it.sourceId }
                .entries
                .sortedByDescending { it.value.size }
        }
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = modifier,
        ) {
            grouped.forEach { (sourceId, entries) ->
                val sourceName = entries.first().sourceName
                val headers = sourceHeaders[sourceId].orEmpty()
                item(key = "header_$sourceId") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.background)
                            .padding(top = 6.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = sourceName,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = pure.textPrimary,
                        )
                        PureStatusPill(
                            text = "${entries.size} 部",
                            textColor = pure.brandText,
                            bgColor = pure.brandSoft,
                            roundedFull = true,
                        )
                    }
                }
                if (safeCols == 1) {
                    items(entries, key = { "${it.sourceId}|${it.summary.id}" }) { entry ->
                        SearchSourceEntryCard(
                            entry = entry,
                            highlightQuery = activeQuery,
                            headers = headers,
                            onClick = {
                                onOpenDetail(entry.sourceId, entry.summary.id, entry.summary.title)
                            },
                        )
                    }
                } else {
                    val rows = entries.chunked(safeCols)
                    items(rows, key = { row -> "srow_${sourceId}_${row.first().summary.id}" }) { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            rowItems.forEach { entry ->
                                SearchSourceEntryCard(
                                    entry = entry,
                                    highlightQuery = activeQuery,
                                    headers = headers,
                                    onClick = {
                                        onOpenDetail(entry.sourceId, entry.summary.id, entry.summary.title)
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(safeCols - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}
