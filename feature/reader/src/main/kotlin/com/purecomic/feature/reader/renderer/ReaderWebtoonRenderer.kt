package com.purecomic.feature.reader.renderer

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import com.purecomic.core.domain.model.TapZoneAction
import com.purecomic.feature.reader.engine.WebtoonScrollCompensation
import com.purecomic.feature.reader.engine.WebtoonStreamItem
import com.purecomic.feature.reader.engine.resolveWebtoonAnchorTarget
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * True seamless continuous vertical webtoon renderer backed by a bounded 3-chapter stream.
 * Prepends/prunes preserve the visible item using key-anchored [LazyListState.requestScrollToItem]
 * with delta-index fallback so the viewport stays rock-steady across chapter mutations.
 */
@Composable
fun ReaderWebtoonRenderer(
    webtoonItems: List<WebtoonStreamItem>,
    currentChapterIndex: Int,
    currentChapterPath: String,
    chapterJumpNonce: Int,
    pageJumpTarget: Int?,
    listState: LazyListState,
    webtoonScrollCompensation: WebtoonScrollCompensation?,
    hasMorePrevChapter: Boolean,
    hasMoreNextChapter: Boolean,
    isLoadingPrevChapter: Boolean,
    isLoadingNextChapter: Boolean,
    onWebtoonPositionChanged: (flatIndex: Int, userScrolled: Boolean) -> Unit,
    onClearWebtoonCompensation: () -> Unit,
    onClearPageJump: () -> Unit,
    onTapAction: (TapZoneAction) -> Unit,
    onRetryWebtoonPage: (chapterPath: String, pageIndex: Int) -> Unit,
    onZoomChanged: (Boolean) -> Unit,
    onUserTouch: () -> Unit,
    onDecodeTargetWidthChanged: (Int) -> Unit = {},
    landscapeWidthPercent: Int = 0,
    portraitWidthPercent: Int = 100,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current.density
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var hasUserScrolled by remember(chapterJumpNonce) { mutableStateOf(false) }
    val isZoomed = scale > 1.02f

    val committedItemsRef = remember { arrayOf<List<WebtoonStreamItem>>(emptyList()) }
    var lastCompensatedNonce by remember { mutableLongStateOf(-1L) }

    val latestItems by rememberUpdatedState(webtoonItems)
    val latestHasUserScrolled by rememberUpdatedState(hasUserScrolled)
    val latestOnPositionChanged by rememberUpdatedState(onWebtoonPositionChanged)
    val latestOnClearCompensation by rememberUpdatedState(onClearWebtoonCompensation)

    SideEffect {
        val comp = webtoonScrollCompensation
        if (comp != null && comp.nonce != lastCompensatedNonce) {
            if (comp.deltaItems != 0 && webtoonItems.isNotEmpty()) {
                val curIdx = listState.firstVisibleItemIndex
                val curOffset = listState.firstVisibleItemScrollOffset
                val targetIdx = resolveWebtoonAnchorTarget(
                    previousItems = committedItemsRef[0],
                    newItems = webtoonItems,
                    currentFirstVisibleIndex = curIdx,
                    compensation = comp,
                )
                if (targetIdx != null) {
                    runCatching { listState.requestScrollToItem(targetIdx, curOffset) }
                }
            }
            lastCompensatedNonce = comp.nonce
            latestOnClearCompensation()
        }
        committedItemsRef[0] = webtoonItems
    }

    LaunchedEffect(isZoomed) { onZoomChanged(isZoomed) }

    LaunchedEffect(chapterJumpNonce) {
        scale = 1f
        offset = Offset.Zero
        hasUserScrolled = false
    }

    LaunchedEffect(pageJumpTarget, chapterJumpNonce) {
        val target = pageJumpTarget ?: return@LaunchedEffect
        val items = latestItems
        if (items.isNotEmpty()) {
            val targetFlat = items.indexOfFirst {
                it is WebtoonStreamItem.PageItem &&
                    it.chapterIndex == currentChapterIndex &&
                    it.pageIndex == target
            }.takeIf { it >= 0 }
                ?: items.indexOfFirst { it.chapterIndex == currentChapterIndex }.coerceAtLeast(0)
            val clamped = targetFlat.coerceIn(0, items.lastIndex)
            runCatching { listState.scrollToItem(clamped, 0) }
        }
        onClearPageJump()
    }

    LaunchedEffect(listState, chapterJumpNonce) {
        snapshotFlow {
            val items = latestItems
            if (items.isEmpty()) -1
            else listState.firstVisibleItemIndex.coerceIn(0, items.lastIndex)
        }
            .distinctUntilChanged()
            .collect { flatIdx ->
                if (flatIdx >= 0 && latestItems.isNotEmpty()) {
                    latestOnPositionChanged(flatIdx, latestHasUserScrolled)
                }
            }
    }

    fun clampOffset(raw: Offset, curScale: Float): Offset {
        if (!curScale.isFinite() || curScale <= 1f || containerSize.width <= 0 || containerSize.height <= 0) {
            return Offset.Zero
        }
        if (!raw.x.isFinite() || !raw.y.isFinite()) return offset
        val maxX = (containerSize.width * (curScale - 1f)) / 2f
        val maxY = (containerSize.height * (curScale - 1f)) / 2f
        return Offset(raw.x.coerceIn(-maxX, maxX), raw.y.coerceIn(-maxY, maxY))
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val contentWidthDp = ReaderLayoutMetrics.computeWebtoonContentWidthDp(
            screenWidthDp = maxWidth.value,
            screenHeightDp = maxHeight.value,
            landscapeWidthPercent = landscapeWidthPercent,
            portraitWidthPercent = portraitWidthPercent,
        )
        val isFullWidth = contentWidthDp >= maxWidth.value - 0.5f
        val decodeTargetWidthPx = ReaderLayoutMetrics.computeWebtoonDecodeTargetWidthPx(contentWidthDp, density)
        val itemWidthModifier = if (isFullWidth) Modifier.fillMaxWidth() else Modifier.width(contentWidthDp.dp)
        val firstLoadedChapterIndex = webtoonItems.firstOrNull()?.chapterIndex

        LaunchedEffect(decodeTargetWidthPx) {
            onDecodeTargetWidthChanged(decodeTargetWidthPx)
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { containerSize = it }
                .pointerInput(chapterJumpNonce) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        onUserTouch()
                        if (!hasUserScrolled) {
                            hasUserScrolled = true
                            val items = latestItems
                            if (items.isNotEmpty()) {
                                latestOnPositionChanged(
                                    listState.firstVisibleItemIndex.coerceIn(0, items.lastIndex),
                                    true,
                                )
                            }
                        }
                        while (true) {
                            val event = awaitPointerEvent()
                            val pointerCount = event.changes.count { it.pressed }
                            if (pointerCount >= 2) {
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                if (zoomChange.isFinite() && zoomChange > 0f &&
                                    panChange.x.isFinite() && panChange.y.isFinite()
                                ) {
                                    val nextScale = (scale * zoomChange).coerceIn(1f, 3f)
                                    scale = nextScale
                                    offset = clampOffset(offset + panChange, nextScale)
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } else if (pointerCount == 1 && scale > 1.02f) {
                                val panChange = event.calculatePan()
                                if (panChange != Offset.Zero && panChange.x.isFinite() && panChange.y.isFinite()) {
                                    offset = clampOffset(offset + panChange, scale)
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            }
                            if (event.changes.none { it.pressed }) break
                        }
                    }
                }
                .pointerInput(chapterJumpNonce) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (scale > 1.02f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                scale = 2f
                            }
                        },
                        onTap = {
                            onTapAction(TapZoneAction.TOGGLE_MENU)
                        },
                    )
                },
        ) {
            LazyColumn(
                state = listState,
                userScrollEnabled = !isZoomed,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
            ) {
                items(
                    items = webtoonItems,
                    key = { it.key },
                    contentType = { item -> if (item is WebtoonStreamItem.ChapterDivider) "divider" else "page" },
                ) { item ->
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        when (item) {
                            is WebtoonStreamItem.ChapterDivider -> ChapterStreamDivider(
                                title = item.chapterTitle,
                                showTopLoading = isLoadingPrevChapter && item.chapterIndex == firstLoadedChapterIndex,
                                isFirstOverall = item.isFirstChapter && !hasMorePrevChapter,
                                modifier = itemWidthModifier,
                            )
                            is WebtoonStreamItem.PageItem -> WebtoonPageRow(
                                item = item,
                                targetWidthPx = decodeTargetWidthPx,
                                onRetry = { onRetryWebtoonPage(item.chapterPath, item.pageIndex) },
                                modifier = itemWidthModifier,
                            )
                        }
                    }
                }

                if (isLoadingNextChapter || (!hasMoreNextChapter && webtoonItems.isNotEmpty())) {
                    item(
                        key = "stream_footer_$chapterJumpNonce",
                        contentType = "footer",
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            StreamEdgeNotice(
                                label = if (isLoadingNextChapter) "正在加载下一章..." else "已是最后一话",
                                showSpinner = isLoadingNextChapter,
                                modifier = itemWidthModifier,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChapterStreamDivider(
    title: String,
    showTopLoading: Boolean,
    isFirstOverall: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        if (showTopLoading) {
            StreamEdgeNotice(label = "正在加载上一章...", showSpinner = true)
        } else if (isFirstOverall) {
            StreamEdgeNotice(label = "已是第一话", showSpinner = false)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            HorizontalDivider(modifier = Modifier.weight(1f), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            Text(
                text = title.ifBlank { "章节" },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            HorizontalDivider(modifier = Modifier.weight(1f), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun WebtoonPageRow(
    item: WebtoonStreamItem.PageItem,
    targetWidthPx: Int,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val page = item.page
    val pageNumber = item.pageIndex + 1
    if (page.errorMessage != null) {
        Box(modifier = modifier.heightIn(min = 240.dp)) {
            PageErrorState(pageNumber, page.errorMessage) { onRetry() }
        }
    } else if (page.resolvedUrl.isNullOrBlank()) {
        Box(modifier = modifier.heightIn(min = 240.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator()
                Text("第 $pageNumber 页解析中...", style = MaterialTheme.typography.labelMedium)
            }
        }
    } else {
        val request = remember(page.resolvedUrl, page.headers, targetWidthPx) {
            ReaderImageRequestBuilder.buildPageRequest(context, page.resolvedUrl, page.headers, targetWidthPx)
        }
        SubcomposeAsyncImage(
            model = request,
            contentDescription = "第 $pageNumber 页",
            contentScale = ContentScale.FillWidth,
            loading = {
                Box(modifier = Modifier.fillMaxWidth().heightIn(min = 280.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = "第 $pageNumber 页",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            error = {
                Box(modifier = Modifier.fillMaxWidth().heightIn(min = 240.dp)) {
                    PageErrorState(pageNumber, "图片加载失败") { onRetry() }
                }
            },
            modifier = modifier,
        )
    }
}

@Composable
private fun StreamEdgeNotice(
    label: String,
    showSpinner: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(44.dp)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showSpinner) {
            CircularProgressIndicator(
                modifier = Modifier.padding(end = 8.dp).size(14.dp),
                strokeWidth = 2.dp,
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
