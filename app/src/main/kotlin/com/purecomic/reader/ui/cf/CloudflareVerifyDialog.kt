package com.purecomic.reader.ui.cf

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.purecomic.core.network.cookie.WebViewCookieBridge

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CloudflareVerifyDialog(
    request: CfChallengeRequest,
    cookieBridge: WebViewCookieBridge,
    onDismiss: (verified: Boolean) -> Unit,
) {
    val targetUrl = request.exception.url
    var progress by remember { mutableIntStateOf(0) }
    var statusText by remember { mutableStateOf("正在加载安全验证页面...") }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var finishedOnce by remember { mutableStateOf(false) }

    fun syncAndCompleteIfReady(force: Boolean) {
        if (finishedOnce) return
        val wv = webViewRef ?: return
        val ua = wv.settings.userAgentString.orEmpty()
        val hasClearance = cookieBridge.syncWebViewToOkHttp(targetUrl, ua)
        if (hasClearance || force) {
            finishedOnce = true
            onDismiss(true)
        }
    }

    DisposableEffect(targetUrl) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                destroy()
            }
            webViewRef = null
        }
    }

    Dialog(
        onDismissRequest = { if (!finishedOnce) onDismiss(false) },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.86f),
            shape = MaterialTheme.shapes.large,
            tonalElevation = 6.dp,
        ) {
            Column {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        text = "Cloudflare 安全验证",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (progress in 1..99) {
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                AndroidView(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    factory = { context ->
                        WebView(context).apply {
                            webViewRef = this
                            val cookieManager = CookieManager.getInstance()
                            cookieManager.setAcceptCookie(true)
                            cookieManager.setAcceptThirdPartyCookies(this, true)
                            cookieBridge.syncOkHttpToWebView(targetUrl)

                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            request.exception.userAgent?.takeIf { it.isNotBlank() }?.let { ua ->
                                settings.userAgentString = ua
                            }

                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    progress = newProgress
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    val checkUrl = url ?: targetUrl
                                    val found = cookieBridge.hasCfClearance(checkUrl) ||
                                        cookieBridge.hasCfClearance(targetUrl)
                                    if (found) {
                                        statusText = "已检测到验证凭证，正在同步..."
                                        syncAndCompleteIfReady(force = false)
                                    } else {
                                        statusText = "请完成页面验证；完成后可点“我已完成验证”"
                                    }
                                }
                            }
                            loadUrl(targetUrl)
                        }
                    },
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(onClick = { if (!finishedOnce) onDismiss(false) }) {
                        Text("取消")
                    }
                    OutlinedButton(onClick = { webViewRef?.reload() }) {
                        Text("刷新")
                    }
                    Button(
                        modifier = Modifier.weight(1f),
                        onClick = { syncAndCompleteIfReady(force = true) },
                    ) {
                        Text("我已完成验证")
                    }
                }
            }
        }
    }
}
