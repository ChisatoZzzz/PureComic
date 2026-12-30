package com.purecomic.feature.reader.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.purecomic.core.domain.model.ReaderMode
import com.purecomic.feature.reader.engine.ReaderUiIntent
import com.purecomic.feature.reader.engine.ReaderUiState

@Composable
fun ReaderHudOverlay(
    state: ReaderUiState,
    onBack: () -> Unit,
    onIntent: (ReaderUiIntent) -> Unit,
) {
    var draggingPage by remember { mutableStateOf<Int?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        // Floating page bubble while dragging bottom timeline slider.
        AnimatedVisibility(
            visible = state.isMenuVisible && draggingPage != null && state.pages.isNotEmpty(),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = 148.dp),
        ) {
            val previewPage = (draggingPage ?: state.currentPageIndex).coerceIn(0, (state.pages.size - 1).coerceAtLeast(0))
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = ReaderPalette.HudSurface,
                border = BorderStroke(1.dp, ReaderPalette.BrandDark),
            ) {
                Text(
                    text = "第 ${previewPage + 1} / ${state.pages.size} 页",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = ReaderPalette.BrandDark,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }

        // Floating auto-read pill with quick speed adjust & pause.
        AnimatedVisibility(
            visible = state.isAutoReading && !state.isMenuVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .padding(start = 10.dp, bottom = 10.dp),
        ) {
            AutoReadControlCapsule(
                speed = state.preferences.autoReadSpeed,
                onAdjustSpeed = { delta ->
                    onIntent(
                        ReaderUiIntent.UpdatePreferences {
                            it.copy(autoReadSpeed = (it.autoReadSpeed + delta).coerceIn(1, 10))
                        },
                    )
                },
                onPause = { onIntent(ReaderUiIntent.PauseAutoRead) },
            )
        }

        // Minimal bottom-right status capsule with tabular numerals.
        if (state.preferences.showStatusCapsule && state.pages.isNotEmpty()) {
            val baseModifier = Modifier.align(Alignment.BottomEnd)
            val positioned = if (state.isMenuVisible) {
                baseModifier
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(end = 10.dp, bottom = 140.dp)
            } else {
                baseModifier
                    .navigationBarsPadding()
                    .padding(end = 10.dp, bottom = 10.dp)
            }
            ReaderStatusCapsule(
                chapterTitle = state.currentChapterTitle,
                pageIndex = state.currentPageIndex,
                pageCount = state.pages.size,
                modifier = positioned,
            )
        }

        // Top menu bar with soft vertical gradient scrim.
        AnimatedVisibility(
            visible = state.isMenuVisible,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.86f),
                                Color.Black.copy(alpha = 0.50f),
                                Color.Transparent,
                            ),
                        ),
                    ),
                contentAlignment = Alignment.TopCenter,
            ) {
                Row(
                    modifier = Modifier
                        .widthIn(max = 840.dp)
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
                        .padding(start = 4.dp, end = 10.dp, top = 6.dp, bottom = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "返回",
                            tint = ReaderPalette.HudTextPrimary,
                        )
                    }
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                        Text(
                            text = state.comicTitle.ifBlank { state.currentChapterTitle },
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = ReaderPalette.HudTextPrimary,
                        )
                        Text(
                            text = state.currentChapterTitle,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = ReaderPalette.HudTextSecondary,
                        )
                    }
                    if (state.preferences.incognitoMode) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = ReaderPalette.DangerSoft,
                            modifier = Modifier.padding(end = 6.dp),
                        ) {
                            Icon(
                                Icons.Outlined.VisibilityOff,
                                contentDescription = "无痕模式",
                                tint = ReaderPalette.Danger,
                                modifier = Modifier.padding(5.dp).size(15.dp),
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = ReaderPalette.BrandSoftDark,
                        border = BorderStroke(0.5.dp, ReaderPalette.BrandDark.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { onIntent(ReaderUiIntent.CycleReaderMode) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                Icons.Outlined.SwapHoriz,
                                contentDescription = null,
                                tint = ReaderPalette.BrandDark,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = when (state.activeReaderMode) {
                                    ReaderMode.WEBTOON -> "卷纸"
                                    ReaderMode.LTR -> "左→右"
                                    ReaderMode.RTL -> "日漫"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = ReaderPalette.BrandDark,
                            )
                        }
                    }
                }
            }
        }

        // Bottom frosted deep-charcoal panel.
        AnimatedVisibility(
            visible = state.isMenuVisible,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Surface(
                color = ReaderPalette.HudSurface,
                contentColor = ReaderPalette.HudTextPrimary,
                shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    HorizontalDivider(color = ReaderPalette.HudBorder, thickness = 0.5.dp)
                    Column(
                        modifier = Modifier
                            .widthIn(max = 640.dp)
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.navigationBars)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (state.pages.isNotEmpty()) {
                            ReaderChapterTimeline(
                                currentPageIndex = draggingPage ?: state.currentPageIndex,
                                pageCount = state.pages.size,
                                hasPrevChapter = state.hasPrevChapter,
                                hasNextChapter = state.hasNextChapter,
                                onPrevChapter = { onIntent(ReaderUiIntent.PrevChapter) },
                                onNextChapter = { onIntent(ReaderUiIntent.NextChapter) },
                                onDragChange = { draggingPage = it },
                                onDragFinished = { target ->
                                    draggingPage = null
                                    onIntent(ReaderUiIntent.JumpToPage(target))
                                },
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceAround,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            HudActionButton(Icons.AutoMirrored.Outlined.FormatListBulleted, "目录", false) {
                                onIntent(ReaderUiIntent.SetTocVisible(true))
                            }
                            HudActionButton(
                                icon = if (state.isAutoReading) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                label = if (state.isAutoReading) "暂停" else "自动",
                                highlighted = state.isAutoReading,
                            ) {
                                onIntent(ReaderUiIntent.ToggleAutoRead)
                            }
                            HudActionButton(Icons.Outlined.Download, "存图", false) {
                                onIntent(ReaderUiIntent.RequestSaveCurrentPage)
                            }
                            HudActionButton(Icons.Outlined.Settings, "设置", false) {
                                onIntent(ReaderUiIntent.SetSettingsVisible(true))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderChapterTimeline(
    currentPageIndex: Int,
    pageCount: Int,
    hasPrevChapter: Boolean,
    hasNextChapter: Boolean,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onDragChange: (Int) -> Unit,
    onDragFinished: (Int) -> Unit,
) {
    val safeIndex = currentPageIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
    val maxIdx = (pageCount - 1).coerceAtLeast(1).toFloat()
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        TextButton(enabled = hasPrevChapter, onClick = onPrevChapter) {
            Text(
                text = "上章",
                color = if (hasPrevChapter) ReaderPalette.BrandDark else ReaderPalette.HudTextTertiary,
                fontWeight = FontWeight.Medium,
            )
        }
        Slider(
            value = safeIndex.toFloat(),
            valueRange = 0f..maxIdx,
            enabled = pageCount > 1,
            onValueChange = { onDragChange(it.toInt().coerceIn(0, pageCount - 1)) },
            onValueChangeFinished = { onDragFinished(safeIndex) },
            colors = SliderDefaults.colors(
                thumbColor = ReaderPalette.BrandDark,
                activeTrackColor = ReaderPalette.BrandDark,
                inactiveTrackColor = Color.White.copy(alpha = 0.22f),
            ),
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "${safeIndex + 1}/$pageCount",
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = ReaderPalette.HudTextSecondary,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        TextButton(enabled = hasNextChapter, onClick = onNextChapter) {
            Text(
                text = "下章",
                color = if (hasNextChapter) ReaderPalette.BrandDark else ReaderPalette.HudTextTertiary,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun HudActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit,
) {
    val tint = if (highlighted) ReaderPalette.BrandDark else ReaderPalette.HudTextPrimary
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (highlighted) ReaderPalette.BrandDark else ReaderPalette.HudTextSecondary,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}
