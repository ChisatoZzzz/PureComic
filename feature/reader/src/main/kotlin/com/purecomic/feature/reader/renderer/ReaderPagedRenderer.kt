package com.purecomic.feature.reader.renderer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.purecomic.core.domain.model.ReaderMode
import com.purecomic.core.domain.model.TapZoneAction
import com.purecomic.feature.reader.engine.ReaderPageItem
import com.purecomic.feature.reader.input.TapZoneMapper
import kotlinx.coroutines.flow.distinctUntilChanged
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState

/**
 * Horizontal paged reader (LTR / RTL) backed by Telephoto [ZoomableAsyncImage] for
 * hardware-accelerated sub-sampled tiled decoding, pinch zoom, and double-tap zoom.
 *
 * Recreates pager & zoom state cleanly per chapter (`key(chapterPath, chapterJumpNonce)`)
 * to prevent stale index/zoom node crashes during rapid chapter transitions.
 */
@Composable
fun ReaderPagedRenderer(
    chapterPath: String,
    pages: List<ReaderPageItem>,
    mode: ReaderMode,
    currentPageIndex: Int,
    pageJumpTarget: Int?,
    chapterJumpNonce: Int,
    singleTapActions: List<TapZoneAction>,
    longPressActions: List<TapZoneAction>,
    onPageChanged: (Int) -> Unit,
    onClearPageJump: () -> Unit,
    onTapAction: (TapZoneAction) -> Unit,
    onRetryPage: (Int) -> Unit,
    onZoomChanged: (Boolean) -> Unit,
    onUserTouch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (pages.isEmpty()) return
    val context = LocalContext.current

    key(chapterPath, chapterJumpNonce) {
        val initialSafe = currentPageIndex.coerceIn(0, pages.lastIndex)
        val pagerState = rememberPagerState(
            initialPage = initialSafe,
            pageCount = { pages.size },
        )

        LaunchedEffect(pageJumpTarget, pages.size) {
            val target = pageJumpTarget ?: return@LaunchedEffect
            if (pages.isNotEmpty()) {
                val clamped = target.coerceIn(0, pages.lastIndex)
                if (pagerState.currentPage != clamped) {
                    runCatching { pagerState.scrollToPage(clamped) }
                }
            }
            onClearPageJump()
        }

        LaunchedEffect(pagerState, pages.size) {
            snapshotFlow { pagerState.settledPage }
                .distinctUntilChanged()
                .collect { settled ->
                    if (pages.isNotEmpty()) {
                        onPageChanged(settled.coerceIn(0, pages.lastIndex))
                    }
                }
        }

        HorizontalPager(
            state = pagerState,
            reverseLayout = mode == ReaderMode.RTL,
            beyondViewportPageCount = 1,
            key = { idx ->
                val item = pages.getOrNull(idx)
                if (item != null) "${chapterPath}_${idx}_${item.rawUrl}" else "${chapterPath}_$idx"
            },
            modifier = modifier.fillMaxSize(),
        ) { pageIndex ->
            val page = pages.getOrNull(pageIndex) ?: return@HorizontalPager
            val zoomableImageState = rememberZoomableImageState()
            var viewportSize by remember { mutableStateOf(IntSize.Zero) }
            val isPageZoomed by remember {
                derivedStateOf {
                    runCatching { (zoomableImageState.zoomableState.zoomFraction ?: 0f) > 0.02f }
                        .getOrDefault(false)
                }
            }
            LaunchedEffect(isPageZoomed, pageIndex, pagerState.currentPage) {
                if (pageIndex == pagerState.currentPage) {
                    onZoomChanged(isPageZoomed)
                }
            }

            val handleTap: (Offset, Float, Float, List<TapZoneAction>) -> Unit = { offset, w, h, actions ->
                onUserTouch()
                if (!isPageZoomed && w > 0f && h > 0f) {
                    val action = TapZoneMapper.resolveAction(offset.x / w, offset.y / h, actions)
                    onTapAction(action)
                } else if (isPageZoomed) {
                    onTapAction(TapZoneAction.TOGGLE_MENU)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { viewportSize = it },
            ) {
                when {
                    page.errorMessage != null -> PageErrorState(
                        pageNumber = pageIndex + 1,
                        message = page.errorMessage,
                        onRetry = { onRetryPage(pageIndex) },
                    )
                    page.resolvedUrl.isNullOrBlank() -> PageLoadingState(pageIndex + 1)
                    else -> {
                        val request = remember(page.resolvedUrl, page.headers) {
                            ReaderImageRequestBuilder.buildPageRequest(context, page.resolvedUrl, page.headers)
                        }
                        ZoomableAsyncImage(
                            model = request,
                            contentDescription = "第 ${pageIndex + 1} 页",
                            state = zoomableImageState,
                            contentScale = ContentScale.Fit,
                            onClick = { offset ->
                                handleTap(offset, viewportSize.width.toFloat(), viewportSize.height.toFloat(), singleTapActions)
                            },
                            onLongClick = { offset ->
                                handleTap(offset, viewportSize.width.toFloat(), viewportSize.height.toFloat(), longPressActions)
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (!zoomableImageState.isImageDisplayed) {
                            PageLoadingState(pageIndex + 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PageLoadingState(pageNumber: Int) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CircularProgressIndicator()
            Text("第 $pageNumber 页加载中...", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
internal fun PageErrorState(
    pageNumber: Int,
    message: String,
    onRetry: () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("第 $pageNumber 页加载失败", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
            Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = onRetry) { Text("重试") }
        }
    }
}
