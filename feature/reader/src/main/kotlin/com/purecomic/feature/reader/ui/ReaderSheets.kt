package com.purecomic.feature.reader.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.purecomic.core.domain.model.ReaderBackground
import com.purecomic.core.domain.model.ReaderMode
import com.purecomic.core.domain.model.ReaderOrientation
import com.purecomic.feature.reader.engine.ReaderUiIntent
import com.purecomic.feature.reader.engine.ReaderUiState
import com.purecomic.feature.reader.renderer.ReaderLayoutMetrics
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderSettingsBottomSheet(
    state: ReaderUiState,
    onIntent: (ReaderUiIntent) -> Unit,
) {
    val prefs = state.preferences
    val tokens = rememberReaderSheetTokens()
    val chipColors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = tokens.brandSoft,
        selectedLabelColor = tokens.brandText,
    )
    val sliderColors = SliderDefaults.colors(
        thumbColor = tokens.brand,
        activeTrackColor = tokens.brand,
        inactiveTrackColor = tokens.cardBorder,
    )
    val switchColors = SwitchDefaults.colors(
        checkedTrackColor = tokens.brand,
        checkedThumbColor = tokens.onBrand,
    )

    ModalBottomSheet(
        onDismissRequest = { onIntent(ReaderUiIntent.SetSettingsVisible(false)) },
        sheetMaxWidth = 640.dp,
        containerColor = tokens.sheetBg,
    ) {
        val configuration = LocalConfiguration.current
        val screenW = configuration.screenWidthDp.toFloat()
        val screenH = configuration.screenHeightDp.toFloat()
        val isLandscapeNow = ReaderLayoutMetrics.isLandscape(screenW, screenH)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "阅读设置",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = tokens.textPrimary,
            )

            Text("阅读模式", style = MaterialTheme.typography.labelLarge, color = tokens.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    ReaderMode.WEBTOON to "卷纸条漫",
                    ReaderMode.LTR to "普通翻页",
                    ReaderMode.RTL to "日漫翻页",
                ).forEach { (mode, label) ->
                    FilterChip(
                        selected = state.activeReaderMode == mode,
                        onClick = { onIntent(ReaderUiIntent.SetReaderMode(mode)) },
                        label = { Text(label) },
                        colors = chipColors,
                    )
                }
            }
            SettingSwitchRow("仅为当前漫画记住模式", state.rememberModeForWork, tokens, switchColors) {
                onIntent(ReaderUiIntent.SetRememberModeForWork(it))
            }

            HorizontalDivider(color = tokens.cardBorder, thickness = 0.5.dp)
            Text("画面宽度（卷纸模式）", style = MaterialTheme.typography.labelLarge, color = tokens.textSecondary)
            WebtoonWidthControlSection(
                isLandscapeNow = isLandscapeNow,
                screenWidthDp = screenW,
                screenHeightDp = screenH,
                landscapePercent = prefs.webtoonLandscapeWidthPercent,
                portraitPercent = prefs.webtoonPortraitWidthPercent,
                tokens = tokens,
                chipColors = chipColors,
                sliderColors = sliderColors,
                onLandscapePercentChange = { pct ->
                    onIntent(ReaderUiIntent.UpdatePreferences { it.copy(webtoonLandscapeWidthPercent = pct) })
                },
                onPortraitPercentChange = { pct ->
                    onIntent(ReaderUiIntent.UpdatePreferences { it.copy(webtoonPortraitWidthPercent = pct) })
                },
            )

            HorizontalDivider(color = tokens.cardBorder, thickness = 0.5.dp)
            Text("背景色", style = MaterialTheme.typography.labelLarge, color = tokens.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(
                    ReaderBackground.WHITE to Color.White,
                    ReaderBackground.SEPIA to Color(0xFFF4ECD8),
                    ReaderBackground.DARK to Color(0xFF2B2B2B),
                    ReaderBackground.AMOLED to Color.Black,
                ).forEach { (bg, color) ->
                    val selected = prefs.readerBackground == bg
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(color)
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) tokens.brand else tokens.cardBorder,
                                shape = CircleShape,
                            )
                            .clickable { onIntent(ReaderUiIntent.UpdatePreferences { it.copy(readerBackground = bg) }) },
                    )
                }
            }

            SettingSwitchRow("暖色护眼滤镜", prefs.warmEyeCareEnabled, tokens, switchColors) { checked ->
                onIntent(ReaderUiIntent.UpdatePreferences { it.copy(warmEyeCareEnabled = checked) })
            }
            if (prefs.warmEyeCareEnabled) {
                Text(
                    "滤镜强度：${(prefs.warmEyeCareStrength * 100).toInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.textSecondary,
                )
                Slider(
                    value = prefs.warmEyeCareStrength,
                    onValueChange = { v -> onIntent(ReaderUiIntent.UpdatePreferences { it.copy(warmEyeCareStrength = v) }) },
                    colors = sliderColors,
                )
            }

            val followSystem = prefs.readerBrightness < 0f
            SettingSwitchRow("亮度跟随系统", followSystem, tokens, switchColors) { checked ->
                onIntent(ReaderUiIntent.UpdatePreferences { it.copy(readerBrightness = if (checked) -1f else 0.5f) })
            }
            if (!followSystem) {
                Text(
                    "屏幕亮度：${(prefs.readerBrightness * 100).toInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.textSecondary,
                )
                Slider(
                    value = prefs.readerBrightness.coerceIn(0.02f, 1f),
                    valueRange = 0.02f..1f,
                    onValueChange = { v -> onIntent(ReaderUiIntent.UpdatePreferences { it.copy(readerBrightness = v) }) },
                    colors = sliderColors,
                )
            }

            SettingSwitchRow("保持屏幕常亮", prefs.keepScreenOn, tokens, switchColors) { checked ->
                onIntent(ReaderUiIntent.UpdatePreferences { it.copy(keepScreenOn = checked) })
            }

            Text("屏幕方向锁定", style = MaterialTheme.typography.labelLarge, color = tokens.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    ReaderOrientation.SYSTEM to "跟随系统",
                    ReaderOrientation.PORTRAIT to "竖屏",
                    ReaderOrientation.LANDSCAPE to "横屏",
                ).forEach { (ori, label) ->
                    FilterChip(
                        selected = prefs.readerOrientation == ori,
                        onClick = { onIntent(ReaderUiIntent.UpdatePreferences { it.copy(readerOrientation = ori) }) },
                        label = { Text(label) },
                        colors = chipColors,
                    )
                }
            }

            HorizontalDivider(color = tokens.cardBorder, thickness = 0.5.dp)
            SettingSwitchRow("音量键翻页", prefs.volumeKeyPagingEnabled, tokens, switchColors) { checked ->
                onIntent(ReaderUiIntent.UpdatePreferences { it.copy(volumeKeyPagingEnabled = checked) })
            }
            SettingSwitchRow("显示角落状态胶囊", prefs.showStatusCapsule, tokens, switchColors) { checked ->
                onIntent(ReaderUiIntent.UpdatePreferences { it.copy(showStatusCapsule = checked) })
            }

            HorizontalDivider(color = tokens.cardBorder, thickness = 0.5.dp)
            Text(
                "自动阅读速度：${prefs.autoReadSpeed} 档",
                style = MaterialTheme.typography.labelLarge,
                color = tokens.textSecondary,
            )
            Slider(
                value = prefs.autoReadSpeed.toFloat(),
                valueRange = 1f..10f,
                steps = 8,
                onValueChange = { v -> onIntent(ReaderUiIntent.UpdatePreferences { it.copy(autoReadSpeed = v.toInt()) }) },
                colors = sliderColors,
            )
            SettingSwitchRow("章末自动续读下一章", prefs.autoReadContinueChapter, tokens, switchColors) { checked ->
                onIntent(ReaderUiIntent.UpdatePreferences { it.copy(autoReadContinueChapter = checked) })
            }

            OutlinedButton(
                onClick = {
                    onIntent(ReaderUiIntent.SetSettingsVisible(false))
                    onIntent(ReaderUiIntent.SetTapZoneDialogVisible(true))
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("自定义 3×3 九宫格热区", color = tokens.brandText)
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    label: String,
    checked: Boolean,
    tokens: ReaderSheetTokens,
    switchColors: androidx.compose.material3.SwitchColors,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = tokens.textPrimary)
        Switch(checked = checked, onCheckedChange = onCheckedChange, colors = switchColors)
    }
}

@Composable
private fun WebtoonWidthControlSection(
    isLandscapeNow: Boolean,
    screenWidthDp: Float,
    screenHeightDp: Float,
    landscapePercent: Int,
    portraitPercent: Int,
    tokens: ReaderSheetTokens,
    chipColors: androidx.compose.material3.SelectableChipColors,
    sliderColors: androidx.compose.material3.SliderColors,
    onLandscapePercentChange: (Int) -> Unit,
    onPortraitPercentChange: (Int) -> Unit,
) {
    val landscapeRefW = if (isLandscapeNow) screenWidthDp else maxOf(screenWidthDp, screenHeightDp)
    val landscapeRefH = if (isLandscapeNow) screenHeightDp else minOf(screenWidthDp, screenHeightDp)
    val portraitRefW = if (!isLandscapeNow) screenWidthDp else minOf(screenWidthDp, screenHeightDp)
    val portraitRefH = if (!isLandscapeNow) screenHeightDp else maxOf(screenWidthDp, screenHeightDp)

    val landscapeEffectiveDp = ReaderLayoutMetrics.computeWebtoonContentWidthDp(
        screenWidthDp = landscapeRefW,
        screenHeightDp = landscapeRefH,
        landscapeWidthPercent = landscapePercent,
        portraitWidthPercent = portraitPercent,
    ).roundToInt()
    val portraitEffectiveDp = ReaderLayoutMetrics.computeWebtoonContentWidthDp(
        screenWidthDp = portraitRefW,
        screenHeightDp = portraitRefH,
        landscapeWidthPercent = landscapePercent,
        portraitWidthPercent = portraitPercent,
    ).roundToInt()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        WidthPreferenceCard(
            title = "横屏宽度",
            isCurrentOrientation = isLandscapeNow,
            valueSummary = if (landscapePercent <= 0) {
                "智能自动（约 ${landscapeEffectiveDp}dp）"
            } else {
                "${landscapePercent}%（约 ${landscapeEffectiveDp}dp）"
            },
            tokens = tokens,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = landscapePercent <= 0,
                    onClick = { onLandscapePercentChange(0) },
                    label = { Text("智能自动") },
                    colors = chipColors,
                )
                FilterChip(
                    selected = landscapePercent == 100,
                    onClick = { onLandscapePercentChange(100) },
                    label = { Text("满宽 100%") },
                    colors = chipColors,
                )
            }
            val sliderVal = if (landscapePercent <= 0) {
                ((landscapeEffectiveDp / landscapeRefW.coerceAtLeast(1f)) * 100f)
                    .coerceIn(40f, 100f)
            } else {
                landscapePercent.coerceIn(40, 100).toFloat()
            }
            Slider(
                value = sliderVal,
                valueRange = 40f..100f,
                steps = 11,
                onValueChange = { v ->
                    val snapped = ((v / 5f).roundToInt() * 5).coerceIn(40, 100)
                    onLandscapePercentChange(snapped)
                },
                colors = sliderColors,
            )
        }

        WidthPreferenceCard(
            title = "竖屏宽度",
            isCurrentOrientation = !isLandscapeNow,
            valueSummary = "${portraitPercent}%（约 ${portraitEffectiveDp}dp）",
            tokens = tokens,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = portraitPercent == 100,
                    onClick = { onPortraitPercentChange(100) },
                    label = { Text("默认满宽 100%") },
                    colors = chipColors,
                )
            }
            Slider(
                value = portraitPercent.coerceIn(50, 100).toFloat(),
                valueRange = 50f..100f,
                steps = 9,
                onValueChange = { v ->
                    val snapped = ((v / 5f).roundToInt() * 5).coerceIn(50, 100)
                    onPortraitPercentChange(snapped)
                },
                colors = sliderColors,
            )
        }
    }
}

@Composable
private fun WidthPreferenceCard(
    title: String,
    isCurrentOrientation: Boolean,
    valueSummary: String,
    tokens: ReaderSheetTokens,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isCurrentOrientation) tokens.brandSoft.copy(alpha = 0.55f) else tokens.cardBg,
        border = BorderStroke(
            width = if (isCurrentOrientation) 1.dp else 0.5.dp,
            color = if (isCurrentOrientation) tokens.brand else tokens.cardBorder,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = tokens.textPrimary,
                    )
                    if (isCurrentOrientation) {
                        Text(
                            text = "当前方向",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = tokens.onBrand,
                            modifier = Modifier
                                .background(tokens.brand, RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                }
                Text(
                    text = valueSummary,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isCurrentOrientation) tokens.brandText else tokens.textSecondary,
                )
            }
            content()
        }
    }
}
