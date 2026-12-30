package com.purecomic.feature.reader.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.purecomic.core.domain.model.TapZoneAction
import com.purecomic.core.domain.model.TapZonePreset
import com.purecomic.feature.reader.engine.ReaderUiIntent
import com.purecomic.feature.reader.engine.ReaderUiState
import com.purecomic.feature.reader.input.TapZoneMapper

@Composable
fun TapZoneConfigDialog(
    state: ReaderUiState,
    onIntent: (ReaderUiIntent) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val isLongPress = selectedTab == 1
    val actions = if (isLongPress) state.preferences.tapZoneLongActions else state.preferences.tapZoneSingleActions

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("3×3 九宫格热区配置") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "卷纸模式下已取消点击翻页以防误触（单击任意区域仅呼出/收起菜单），以下热区配置仅对翻页模式生效。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
                TabRow(selectedTabIndex = selectedTab) {
                    Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("单击") })
                    Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("长按") })
                }

                if (!isLongPress) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TapZonePreset.entries.forEach { preset ->
                            FilterChip(
                                selected = state.preferences.tapZonePreset == preset,
                                onClick = { onIntent(ReaderUiIntent.ApplyTapZonePreset(preset)) },
                                label = { Text(TapZoneMapper.presetLabel(preset)) },
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (row in 0 until 3) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            for (col in 0 until 3) {
                                val cellIndex = row * 3 + col
                                var expanded by remember(isLongPress, cellIndex) { mutableStateOf(false) }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1.1f)
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small)
                                        .clickable { expanded = true }
                                        .padding(4.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = TapZoneMapper.actionLabel(actions.getOrElse(cellIndex) { TapZoneAction.NONE }),
                                        style = MaterialTheme.typography.labelSmall,
                                        textAlign = TextAlign.Center,
                                    )
                                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                        TapZoneAction.entries.forEach { action ->
                                            DropdownMenuItem(
                                                text = { Text(TapZoneMapper.actionLabel(action)) },
                                                onClick = {
                                                    expanded = false
                                                    onIntent(ReaderUiIntent.UpdateTapZoneAction(isLongPress, cellIndex, action))
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("完成") }
        },
    )
}
