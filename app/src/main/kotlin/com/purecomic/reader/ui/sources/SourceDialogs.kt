package com.purecomic.reader.ui.sources

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.purecomic.core.domain.model.SourceRule
import com.purecomic.reader.data.ImportPreview

@Composable
fun RepoEditorDialog(
    draft: RepoDraft,
    showPresetButton: Boolean = false,
    presetLabel: String = "",
    onDraftChange: (RepoDraft) -> Unit,
    onApplyPreset: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (draft.repoId == null) "添加订阅仓库" else "编辑订阅仓库") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = draft.name,
                    onValueChange = { onDraftChange(draft.copy(name = it)) },
                    label = { Text("仓库名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = draft.url,
                    onValueChange = { onDraftChange(draft.copy(url = it)) },
                    label = { Text("订阅 URL") },
                    placeholder = { Text("https://raw.githubusercontent.com/...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = draft.mirrorUrlsText,
                    onValueChange = { onDraftChange(draft.copy(mirrorUrlsText = it)) },
                    label = { Text("国内镜像回退（每行一条）") },
                    placeholder = { Text("支持代理前缀或 {url} 模板；GitHub Raw 默认附带 jsDelivr") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("解密方式", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DecryptChip("自动", DecryptMode.AUTO, draft.decryptMode) {
                        onDraftChange(draft.copy(decryptMode = it))
                    }
                    DecryptChip("明文", DecryptMode.PLAINTEXT, draft.decryptMode) {
                        onDraftChange(draft.copy(decryptMode = it))
                    }
                    DecryptChip("AES-CBC", DecryptMode.AES_CBC, draft.decryptMode) {
                        onDraftChange(draft.copy(decryptMode = it))
                    }
                }
                if (showPresetButton && presetLabel.isNotBlank()) {
                    OutlinedButton(onClick = onApplyPreset) {
                        Text(presetLabel)
                    }
                }
                if (draft.decryptMode == DecryptMode.AES_CBC) {
                    OutlinedTextField(
                        value = draft.aesKey,
                        onValueChange = { onDraftChange(draft.copy(aesKey = it)) },
                        label = { Text("AES Key（16/24/32 字节）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = draft.aesIv,
                        onValueChange = { onDraftChange(draft.copy(aesIv = it)) },
                        label = { Text("AES IV（16 字节）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("自动更新", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = draft.autoUpdate,
                        onCheckedChange = { onDraftChange(draft.copy(autoUpdate = it)) },
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onConfirm) { Text("保存并同步") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun DecryptChip(
    label: String,
    mode: DecryptMode,
    selected: DecryptMode,
    onSelect: (DecryptMode) -> Unit,
) {
    FilterChip(
        selected = mode == selected,
        onClick = { onSelect(mode) },
        label = { Text(label) },
    )
}

@Composable
fun ImportPreviewDialog(
    preview: ImportPreview,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("导入预览") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "新增 ${preview.added.size} · 更新 ${preview.updated.size} · 跳过 ${preview.skipped.size}",
                    style = MaterialTheme.typography.titleMedium,
                )
                HorizontalDivider()
                if (preview.added.isNotEmpty()) {
                    Text("新增：", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    preview.added.take(30).forEach { Text("+ ${it.name} (${it.baseUrl})", style = MaterialTheme.typography.bodyMedium) }
                }
                if (preview.updated.isNotEmpty()) {
                    Text("更新：", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                    preview.updated.take(30).forEach { Text("~ ${it.name} (${it.baseUrl})", style = MaterialTheme.typography.bodyMedium) }
                }
                if (preview.skipped.isNotEmpty()) {
                    Text(
                        "跳过（内容未变）：${preview.skipped.size} 个",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = preview.totalActionable > 0,
                onClick = onConfirm,
            ) { Text("确认导入") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
fun RuleJsonEditorDialog(
    rule: SourceRule,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var jsonText by remember(rule.sourceId) { mutableStateOf(rule.rawPayloadJson) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑规则：${rule.name}") },
        text = {
            OutlinedTextField(
                value = jsonText,
                onValueChange = { jsonText = it },
                label = { Text("规则 JSON") },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 380.dp),
            )
        },
        confirmButton = {
            Button(onClick = { onSave(jsonText) }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
