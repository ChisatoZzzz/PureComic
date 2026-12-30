package com.purecomic.reader.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ViewColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.purecomic.reader.ui.theme.pureColors

@Composable
fun GridColumnTopBarChip(
    columns: Int,
    isAuto: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pure = MaterialTheme.pureColors
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (isAuto) MaterialTheme.colorScheme.surfaceVariant else pure.brandSoft,
        border = BorderStroke(
            width = 0.5.dp,
            color = if (isAuto) pure.cardBorder else MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
        ),
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.ViewColumn,
                contentDescription = "调整列数",
                tint = if (isAuto) pure.textSecondary else pure.brandText,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = if (isAuto) "自动·${columns}列" else "${columns}列",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (isAuto) pure.textSecondary else pure.brandText,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun GridColumnPickerDialog(
    isLandscape: Boolean,
    currentSetting: Int,
    autoResolvedColumns: Int?,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val pure = MaterialTheme.pureColors
    val options = if (isLandscape) {
        AdaptiveGridCalculator.LANDSCAPE_COLUMN_OPTIONS
    } else {
        AdaptiveGridCalculator.PORTRAIT_COLUMN_OPTIONS
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = if (isLandscape) "横屏网格列数" else "竖屏网格列数",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "横屏与竖屏列数独立保存，切换方向互不干扰",
                    style = MaterialTheme.typography.bodySmall,
                    color = pure.textSecondary,
                )
                options.forEach { opt ->
                    val selected = opt == currentSetting
                    val label = AdaptiveGridCalculator.columnSettingLabel(
                        setting = opt,
                        autoResolvedColumns = if (opt == 0) autoResolvedColumns else null,
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) pure.brandSoft else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(
                            width = if (selected) 1.dp else 0.5.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else pure.cardBorder,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                onSelect(opt)
                                onDismiss()
                            },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                                color = if (selected) pure.brandText else pure.textPrimary,
                            )
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = "当前选中",
                                    tint = pure.brandText,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭")
            }
        },
    )
}
