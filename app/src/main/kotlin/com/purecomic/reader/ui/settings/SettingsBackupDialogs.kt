package com.purecomic.reader.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

@Composable
fun ExportBackupDialog(
    onDismiss: () -> Unit,
    onConfirm: (passphrase: String?) -> Unit,
) {
    var passphrase by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("导出本地备份") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("留空则导出明文 JSON；填写口令则使用 PBKDF2 + AES-GCM 加密。")
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text("加密口令（可选）") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(passphrase.takeIf { it.isNotBlank() }) }) { Text("选择保存位置") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
fun ImportBackupDialog(
    isEncrypted: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (passphrase: String?, overwrite: Boolean) -> Unit,
) {
    var passphrase by remember { mutableStateOf("") }
    var overwrite by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isEncrypted) "恢复加密备份" else "恢复本地备份") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isEncrypted) {
                    Text("检测到 AES-GCM 加密备份，请输入解密口令。")
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        label = { Text("解密口令") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Text("检测到明文 JSON 备份。")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = overwrite, onCheckedChange = { overwrite = it })
                    Text("覆盖现有书架/规则（不勾选则合并）")
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isEncrypted || passphrase.isNotBlank(),
                onClick = { onConfirm(passphrase.takeIf { it.isNotBlank() }, overwrite) },
            ) { Text("开始恢复") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
fun WebDavConfigDialog(
    initialUrl: String,
    initialUsername: String,
    initialPassword: String,
    onDismiss: () -> Unit,
    onSave: (url: String, user: String, pass: String) -> Unit,
    onTest: (url: String, user: String, pass: String) -> Unit,
    onUpload: (url: String, user: String, pass: String, passphrase: String?) -> Unit,
    onRestore: (url: String, user: String, pass: String, passphrase: String?, overwrite: Boolean) -> Unit,
) {
    var url by remember(initialUrl) { mutableStateOf(initialUrl) }
    var username by remember(initialUsername) { mutableStateOf(initialUsername) }
    var password by remember(initialPassword) { mutableStateOf(initialPassword) }
    var backupPassphrase by remember { mutableStateOf("") }
    var overwrite by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("WebDAV 备份同步") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("服务器目录 URL") },
                    placeholder = { Text("https://dav.example.com/purecomic/") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("账号") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("密码 / 应用专用密码") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = backupPassphrase,
                    onValueChange = { backupPassphrase = it },
                    label = { Text("备份加密/解密口令（可选）") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = overwrite, onCheckedChange = { overwrite = it })
                    Text("恢复时覆盖现有数据")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        enabled = url.isNotBlank(),
                        onClick = { onTest(url, username, password) },
                        modifier = Modifier.weight(1f),
                    ) { Text("测试") }
                    Button(
                        enabled = url.isNotBlank(),
                        onClick = { onUpload(url, username, password, backupPassphrase.takeIf { it.isNotBlank() }) },
                        modifier = Modifier.weight(1f),
                    ) { Text("上传") }
                    OutlinedButton(
                        enabled = url.isNotBlank(),
                        onClick = { onRestore(url, username, password, backupPassphrase.takeIf { it.isNotBlank() }, overwrite) },
                        modifier = Modifier.weight(1f),
                    ) { Text("恢复") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(url, username, password)
                onDismiss()
            }) { Text("保存配置") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}
