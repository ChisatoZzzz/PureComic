package com.purecomic.reader.ui.sources

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.purecomic.core.domain.model.SourceRepo
import com.purecomic.core.domain.model.SourceRule
import com.purecomic.reader.ui.common.PureStatusPill
import com.purecomic.reader.ui.theme.pureColors

@Composable
fun SourceCompactCard(
    rule: SourceRule,
    isTesting: Boolean,
    onOpenDiagnostics: () -> Unit,
    onIntent: (SourcesUiIntent) -> Unit,
) {
    val pure = MaterialTheme.pureColors
    var menuOpen by remember { mutableStateOf(false) }

    val latency = rule.latencyMs
    val (dotColor, latencyText, latencyTint, latencyBg) = when {
        !rule.isEnabled -> LatencyBadgeStyle(
            dot = pure.textTertiary,
            label = if (latency != null && latency >= 0) "${latency}ms" else "已停用",
            tint = pure.textTertiary,
            bg = MaterialTheme.colorScheme.surfaceVariant,
        )
        isTesting -> LatencyBadgeStyle(
            dot = pure.info,
            label = "测速中",
            tint = pure.info,
            bg = pure.infoSoft,
        )
        latency == null -> LatencyBadgeStyle(
            dot = pure.textTertiary,
            label = "未测速",
            tint = pure.textSecondary,
            bg = MaterialTheme.colorScheme.surfaceVariant,
        )
        latency < 0 -> LatencyBadgeStyle(
            dot = pure.danger,
            label = "超时",
            tint = pure.danger,
            bg = pure.dangerSoft,
        )
        latency < 800L -> LatencyBadgeStyle(
            dot = pure.success,
            label = "${latency}ms",
            tint = pure.success,
            bg = pure.successSoft,
        )
        latency <= 2500L -> LatencyBadgeStyle(
            dot = pure.warning,
            label = "${latency}ms",
            tint = pure.warning,
            bg = pure.warningSoft,
        )
        else -> LatencyBadgeStyle(
            dot = pure.danger,
            label = "${latency}ms",
            tint = pure.danger,
            bg = pure.dangerSoft,
        )
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onOpenDiagnostics),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, pure.cardBorder),
        shadowElevation = if (pure.isDark) 0.dp else 1.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (isTesting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(10.dp),
                    strokeWidth = 1.5.dp,
                    color = pure.info,
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = rule.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (rule.isEnabled) pure.textPrimary else pure.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PureStatusPill(
                        text = latencyText,
                        textColor = latencyTint,
                        bgColor = latencyBg,
                    )
                    if (rule.cfAccelEnabled) {
                        PureStatusPill(
                            text = "CF",
                            textColor = pure.info,
                            bgColor = pure.infoSoft,
                        )
                    }
                    if (rule.group.isNotBlank()) {
                        PureStatusPill(
                            text = rule.group,
                            textColor = pure.textSecondary,
                            bgColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                    }
                }
            }
            Switch(
                checked = rule.isEnabled,
                onCheckedChange = { onIntent(SourcesUiIntent.ToggleRuleEnabled(rule.sourceId, it)) },
                modifier = Modifier.scale(0.84f),
            )
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        imageVector = Icons.Outlined.MoreVert,
                        contentDescription = "更多操作",
                        tint = pure.textSecondary,
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Outlined.BugReport, contentDescription = null) },
                        text = { Text("5 步诊断") },
                        onClick = {
                            menuOpen = false
                            onOpenDiagnostics()
                        },
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Login, contentDescription = null) },
                        text = { Text("登录 / 同步 Cookie") },
                        onClick = {
                            menuOpen = false
                            onIntent(SourcesUiIntent.OpenSourceLogin(rule))
                        },
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Outlined.Speed, contentDescription = null) },
                        text = { Text("立即测速") },
                        onClick = {
                            menuOpen = false
                            onIntent(SourcesUiIntent.TestLatency(rule.sourceId))
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(if (rule.cfAccelEnabled) "关闭 CF 优选加速" else "开启 CF 优选加速") },
                        onClick = {
                            menuOpen = false
                            onIntent(SourcesUiIntent.ToggleRuleCfAccel(rule.sourceId, !rule.cfAccelEnabled))
                        },
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                        text = { Text("编辑规则 JSON") },
                        onClick = {
                            menuOpen = false
                            onIntent(SourcesUiIntent.OpenEditRule(rule))
                        },
                    )
                    HorizontalDivider(color = pure.cardBorder, thickness = 0.5.dp)
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null, tint = pure.danger) },
                        text = { Text("删除图源", color = pure.danger) },
                        onClick = {
                            menuOpen = false
                            onIntent(SourcesUiIntent.DeleteRule(rule.sourceId))
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun SourceRepoCard(
    repo: SourceRepo,
    onIntent: (SourcesUiIntent) -> Unit,
) {
    val pure = MaterialTheme.pureColors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, pure.cardBorder),
        shadowElevation = if (pure.isDark) 0.dp else 1.dp,
    ) {
        Column(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = repo.name,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = pure.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 8.dp),
            )
            Text(
                text = repo.url,
                style = MaterialTheme.typography.bodySmall,
                color = pure.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 8.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (repo.mirrorUrls.isNotEmpty()) {
                        PureStatusPill(
                            text = "${repo.mirrorUrls.size} 个镜像",
                            textColor = pure.info,
                            bgColor = pure.infoSoft,
                        )
                    }
                    if (repo.autoUpdate) {
                        PureStatusPill(
                            text = "自动更新",
                            textColor = pure.success,
                            bgColor = pure.successSoft,
                        )
                    }
                }
                Row {
                    IconButton(onClick = { onIntent(SourcesUiIntent.SyncRepo(repo)) }) {
                        Icon(Icons.Outlined.Sync, contentDescription = "同步", tint = pure.brandText)
                    }
                    IconButton(onClick = { onIntent(SourcesUiIntent.OpenRepoDialog(repo)) }) {
                        Icon(Icons.Outlined.Edit, contentDescription = "编辑", tint = pure.textSecondary)
                    }
                    IconButton(onClick = { onIntent(SourcesUiIntent.DeleteRepo(repo.repoId)) }) {
                        Icon(Icons.Outlined.Delete, contentDescription = "删除", tint = pure.danger)
                    }
                }
            }
        }
    }
}

private data class LatencyBadgeStyle(
    val dot: androidx.compose.ui.graphics.Color,
    val label: String,
    val tint: androidx.compose.ui.graphics.Color,
    val bg: androidx.compose.ui.graphics.Color,
)
