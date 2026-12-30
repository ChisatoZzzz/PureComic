package com.purecomic.reader.ui.sources

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.purecomic.core.domain.model.DiagnosticStepResult
import com.purecomic.core.domain.model.DiagnosticStepType
import com.purecomic.core.network.cookie.WebViewCookieBridge
import com.purecomic.reader.ui.common.PureErrorBanner
import com.purecomic.reader.ui.common.PureGroupedCard
import com.purecomic.reader.ui.common.PureStatusPill
import com.purecomic.reader.ui.theme.pureColors
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(
    sourceId: String,
    onBack: () -> Unit,
    viewModel: DiagnosticsViewModel = koinViewModel(parameters = { parametersOf(sourceId) }),
    cookieBridge: WebViewCookieBridge = koinInject(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val pure = MaterialTheme.pureColors

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is DiagnosticsUiEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.text)
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = {
                    Text(
                        text = "5 步诊断 · ${state.sourceName}",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.onIntent(DiagnosticsUiIntent.OpenLogin) }) {
                        Icon(Icons.AutoMirrored.Outlined.Login, contentDescription = "登录 / 同步 Cookie")
                    }
                    IconButton(onClick = { viewModel.onIntent(DiagnosticsUiIntent.RunDiagnosis) }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "重新诊断")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 840.dp)
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    modifier = Modifier.weight(1f).height(42.dp),
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(0.5.dp, pure.cardBorder),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Outlined.Search, contentDescription = null, tint = pure.textTertiary, modifier = Modifier.size(16.dp))
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (state.keyword.isEmpty()) {
                                Text("测试搜索词（默认：海贼）", style = MaterialTheme.typography.bodySmall, color = pure.textTertiary)
                            }
                            BasicTextField(
                                value = state.keyword,
                                onValueChange = { viewModel.onIntent(DiagnosticsUiIntent.UpdateKeyword(it)) },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = pure.textPrimary),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                Button(
                    enabled = !state.isRunning,
                    onClick = { viewModel.onIntent(DiagnosticsUiIntent.RunDiagnosis) },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.height(42.dp),
                ) {
                    Text("开始诊断")
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf("海贼", "恋爱", "一").forEach { preset ->
                    FilterChip(
                        selected = state.keyword == preset,
                        onClick = { viewModel.onIntent(DiagnosticsUiIntent.UpdateKeyword(preset)) },
                        label = { Text(preset, style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }

            if (state.isRunning) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(999.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            }

            state.errorMessage?.let { msg ->
                PureErrorBanner(
                    message = msg,
                    onRetry = { viewModel.onIntent(DiagnosticsUiIntent.RunDiagnosis) },
                )
            }

            state.report?.let { report ->
                val passedCount = report.steps.count { it.passed }
                val totalMs = report.steps.sumOf { it.durationMs }
                PureGroupedCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "通过 $passedCount/${report.steps.size} 步",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (report.allPassed) pure.success else pure.danger,
                            )
                            Text(
                                text = "总耗时 ${totalMs}ms",
                                style = MaterialTheme.typography.labelMedium,
                                color = pure.textSecondary,
                            )
                        }
                        PureStatusPill(
                            text = if (report.allPassed) "全部通过" else "存在异常",
                            textColor = if (report.allPassed) pure.success else pure.danger,
                            bgColor = if (report.allPassed) pure.successSoft else pure.dangerSoft,
                            dotColor = if (report.allPassed) pure.success else pure.danger,
                            roundedFull = true,
                        )
                    }
                }

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 20.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    items(report.steps, key = { it.step.name }) { step ->
                        DiagnosticStepCard(
                            step = step,
                            onVerifyCf = {
                                step.cfChallenge?.let {
                                    viewModel.onIntent(DiagnosticsUiIntent.VerifyCloudflareAndRerun(it))
                                }
                            },
                        )
                    }
                }
            }
            }
        }
    }

    state.loginTarget?.let { target ->
        SourceLoginDialog(
            target = target,
            cookieBridge = cookieBridge,
            onSynced = { viewModel.onIntent(DiagnosticsUiIntent.OnLoginSynced(it)) },
            onDismiss = { viewModel.onIntent(DiagnosticsUiIntent.DismissLogin) },
        )
    }
}

@Composable
private fun DiagnosticStepCard(
    step: DiagnosticStepResult,
    onVerifyCf: () -> Unit,
) {
    val pure = MaterialTheme.pureColors
    val accent = if (step.passed) pure.success else pure.danger
    val label = when (step.step) {
        DiagnosticStepType.CATEGORIES -> "1. 分类加载"
        DiagnosticStepType.SEARCH -> "2. 关键词搜索"
        DiagnosticStepType.DETAIL -> "3. 详情抓取"
        DiagnosticStepType.CHAPTERS -> "4. 章节解析"
        DiagnosticStepType.FIRST_IMAGE -> "5. 首章图片探测"
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, pure.cardBorder),
        shadowElevation = if (pure.isDark) 0.dp else 1.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(accent),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = if (step.passed) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = pure.textPrimary,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        PureStatusPill(
                            text = "${step.durationMs}ms",
                            textColor = pure.textSecondary,
                            bgColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                        step.httpStatusCode?.let { code ->
                            PureStatusPill(
                                text = "HTTP $code",
                                textColor = if (code in 200..299) pure.success else pure.danger,
                                bgColor = if (code in 200..299) pure.successSoft else pure.dangerSoft,
                            )
                        }
                    }
                }

                if (step.requestUrl.isNotBlank()) {
                    CodeBox(text = step.requestUrl)
                }

                if (step.passed) {
                    if (step.responseSnippet.isNotBlank()) {
                        Text(
                            text = step.responseSnippet,
                            style = MaterialTheme.typography.bodySmall,
                            color = pure.textSecondary,
                        )
                    }
                } else {
                    step.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = pure.danger,
                        )
                    }
                    val snippet = step.responseSnippet
                    if (snippet.isNotBlank() && snippet != step.errorMessage) {
                        CodeBox(text = snippet)
                    }
                }

                if (step.cfChallenge != null) {
                    OutlinedButton(
                        onClick = onVerifyCf,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Outlined.Shield, contentDescription = null, modifier = Modifier.size(15.dp))
                        Text("  Cloudflare 过盾并重测")
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeBox(text: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                lineHeight = 15.sp,
            ),
            color = MaterialTheme.pureColors.textSecondary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        )
    }
}
