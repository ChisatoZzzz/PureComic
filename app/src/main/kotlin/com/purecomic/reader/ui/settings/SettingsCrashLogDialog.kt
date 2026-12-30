package com.purecomic.reader.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.purecomic.reader.diagnostics.CrashLogEntry

@Composable
fun CrashLogDialog(
    logs: List<CrashLogEntry>,
    onDismiss: () -> Unit,
    onClearAll: () -> Unit,
    onCopied: () -> Unit,
) {
    val context = LocalContext.current
    var expandedFile by remember { mutableStateOf<String?>(logs.firstOrNull()?.fileName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("本地崩溃日志（最多保留 5 份）") },
        text = {
            if (logs.isEmpty()) {
                Text("暂无本地崩溃记录（零网络上报）。", style = MaterialTheme.typography.bodyMedium)
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(logs, key = { it.fileName }) { entry ->
                        val expanded = expandedFile == entry.fileName
                        Card(
                            onClick = { expandedFile = if (expanded) null else entry.fileName },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(entry.fileName, style = MaterialTheme.typography.labelLarge)
                                if (expanded) {
                                    Text(
                                        text = entry.content.take(4000),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace,
                                    )
                                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                        TextButton(
                                            onClick = {
                                                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cb?.setPrimaryClip(ClipData.newPlainText("PureComic Crash Log", entry.content))
                                                onCopied()
                                            },
                                        ) { Text("一键复制") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
        dismissButton = {
            if (logs.isNotEmpty()) {
                TextButton(onClick = onClearAll) { Text("清空日志") }
            }
        },
    )
}
