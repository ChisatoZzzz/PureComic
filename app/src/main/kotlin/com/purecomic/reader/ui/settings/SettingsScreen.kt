package com.purecomic.reader.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.ScreenLockPortrait
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.StayCurrentLandscape
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.purecomic.core.domain.model.AppThemeMode
import com.purecomic.reader.BuildConfig
import com.purecomic.reader.ui.common.AdaptiveGridCalculator
import com.purecomic.reader.ui.common.GridColumnPickerDialog
import com.purecomic.reader.ui.common.PureGroupedCard
import com.purecomic.reader.ui.common.PureSegmentedTabs
import com.purecomic.reader.ui.theme.pureColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onOpenWifiTransfer: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    viewModel: SettingsViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = state.preferences
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val pure = MaterialTheme.pureColors

    var showExportDialog by remember { mutableStateOf(false) }
    var pendingExportPassphrase by remember { mutableStateOf<String?>(null) }
    var pendingImportRawJson by remember { mutableStateOf<String?>(null) }
    var showWebDavDialog by remember { mutableStateOf(false) }
    var showCrashLogsDialog by remember { mutableStateOf(false) }
    var showGridPickerLandscape by remember { mutableStateOf<Boolean?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            viewModel.onIntent(SettingsUiIntent.ExportBackupJson(pendingExportPassphrase, uri.toString()))
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val raw = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    }.getOrNull()
                }
                if (raw.isNullOrBlank()) {
                    snackbarHostState.showSnackbar("无法读取所选备份文件")
                } else {
                    pendingImportRawJson = raw
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is SettingsUiEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.text)
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = { Text("设置", style = MaterialTheme.typography.titleLarge) },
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
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
            if (state.isWorking) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(999.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            }

            SettingsOverviewCard(
                favoritesCount = state.favoritesCount,
                enabledSourcesCount = state.enabledSourcesCount,
                offlineCacheBytes = state.offlineCacheBytes,
                onOpenDownloads = onOpenDownloads,
            )

            SettingsSectionHeader("外观与布局")
            val themeModes = listOf(AppThemeMode.SYSTEM, AppThemeMode.LIGHT, AppThemeMode.DARK)
            PureGroupedCard {
                PureSegmentedTabs(
                    tabs = listOf("跟随系统", "浅色", "深色"),
                    selectedIndex = themeModes.indexOf(prefs.themeMode).coerceAtLeast(0),
                    onSelect = { idx -> viewModel.onIntent(SettingsUiIntent.SetThemeMode(themeModes[idx])) },
                    modifier = Modifier.padding(10.dp),
                )
                SettingsRowDivider()
                SettingsActionRow(
                    icon = Icons.Outlined.GridView,
                    iconTint = pure.brandText,
                    iconBg = pure.brandSoft,
                    title = "竖屏网格列数",
                    subtitle = "发现与书架竖屏显示列数",
                    trailingText = AdaptiveGridCalculator.columnSettingLabel(prefs.gridColumnsPortrait),
                    onClick = { showGridPickerLandscape = false },
                )
                SettingsRowDivider()
                SettingsActionRow(
                    icon = Icons.Outlined.StayCurrentLandscape,
                    iconTint = pure.info,
                    iconBg = pure.infoSoft,
                    title = "横屏网格列数",
                    subtitle = "平板与横屏显示列数",
                    trailingText = AdaptiveGridCalculator.columnSettingLabel(prefs.gridColumnsLandscape),
                    onClick = { showGridPickerLandscape = true },
                )
            }

            SettingsSectionHeader("隐私与安全")
            PureGroupedCard {
                SettingsSwitchRow(
                    icon = Icons.Outlined.VisibilityOff,
                    iconTint = pure.danger,
                    iconBg = pure.dangerSoft,
                    title = "无痕阅读模式",
                    subtitle = "开启后拦截阅读进度、时长与历史写入",
                    checked = prefs.incognitoMode,
                    onCheckedChange = { viewModel.onIntent(SettingsUiIntent.SetIncognitoMode(it)) },
                )
                SettingsRowDivider()
                SettingsSwitchRow(
                    icon = Icons.Outlined.ScreenLockPortrait,
                    iconTint = pure.purple,
                    iconBg = pure.purpleSoft,
                    title = "后台隐私遮罩",
                    subtitle = "挂载 FLAG_SECURE 防止最近任务卡片截屏泄露",
                    checked = prefs.privacyScreenEnabled,
                    onCheckedChange = { viewModel.onIntent(SettingsUiIntent.SetPrivacyScreen(it)) },
                )
                SettingsRowDivider()
                SettingsSwitchRow(
                    icon = Icons.Outlined.Fingerprint,
                    iconTint = pure.brandText,
                    iconBg = pure.brandSoft,
                    title = "应用锁",
                    subtitle = "从后台返回时触发指纹 / 面容 / 锁屏验证",
                    checked = prefs.appLockEnabled,
                    onCheckedChange = { viewModel.onIntent(SettingsUiIntent.SetAppLockEnabled(it)) },
                )
            }

            SettingsSectionHeader("离线下载与本地传书")
            PureGroupedCard {
                SettingsSwitchRow(
                    icon = Icons.Outlined.Wifi,
                    iconTint = pure.info,
                    iconBg = pure.infoSoft,
                    title = "仅 Wi-Fi 下载",
                    subtitle = "移动网络下自动暂停下载队列",
                    checked = prefs.wifiOnlyDownload,
                    onCheckedChange = { viewModel.onIntent(SettingsUiIntent.SetWifiOnlyDownload(it)) },
                )
                SettingsRowDivider()
                SettingsChipRow(
                    icon = Icons.Outlined.Speed,
                    iconTint = pure.info,
                    iconBg = pure.infoSoft,
                    title = "下载并发数",
                    options = listOf(1, 2, 3, 4),
                    selected = prefs.downloadConcurrency,
                    labelOf = { "$it" },
                    onSelect = { viewModel.onIntent(SettingsUiIntent.SetDownloadConcurrency(it)) },
                )
                SettingsRowDivider()
                SettingsActionRow(
                    icon = Icons.Outlined.Download,
                    iconTint = pure.success,
                    iconBg = pure.successSoft,
                    title = "离线下载管理",
                    subtitle = "查看队列进度、重试失败页、清理本地缓存",
                    trailingText = formatStorageSize(state.offlineCacheBytes),
                    onClick = onOpenDownloads,
                )
                SettingsRowDivider()
                SettingsActionRow(
                    icon = Icons.Outlined.WifiTethering,
                    iconTint = pure.brandText,
                    iconBg = pure.brandSoft,
                    title = "Wi-Fi 传书",
                    subtitle = "局域网浏览器拖拽上传 ZIP / CBZ 到书架",
                    onClick = onOpenWifiTransfer,
                )
            }

            SettingsSectionHeader("备份与 WebDAV 同步")
            PureGroupedCard {
                SettingsActionRow(
                    icon = Icons.Outlined.Save,
                    iconTint = pure.brandText,
                    iconBg = pure.brandSoft,
                    title = "导出本地备份",
                    subtitle = "导出书架 / 进度 / 规则 / 偏好（可选 AES-GCM 加密）",
                    onClick = { showExportDialog = true },
                )
                SettingsRowDivider()
                SettingsActionRow(
                    icon = Icons.Outlined.FolderOpen,
                    iconTint = pure.info,
                    iconBg = pure.infoSoft,
                    title = "恢复本地备份",
                    subtitle = "自动识别明文与加密 JSON，支持合并或覆盖",
                    onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                )
                SettingsRowDivider()
                SettingsActionRow(
                    icon = Icons.Outlined.CloudUpload,
                    iconTint = pure.purple,
                    iconBg = pure.purpleSoft,
                    title = "WebDAV 云备份同步",
                    subtitle = if (prefs.webDavUrl.isBlank()) "未配置服务器" else prefs.webDavUrl,
                    onClick = { showWebDavDialog = true },
                )
            }

            SettingsSectionHeader("网络与搜索")
            PureGroupedCard {
                SettingsSwitchRow(
                    icon = Icons.Outlined.Shield,
                    iconTint = pure.info,
                    iconBg = pure.infoSoft,
                    title = "全局 CF 优选 DNS 加速",
                    subtitle = "按图源 cfDomains / cfIps 自动探测优选节点",
                    checked = prefs.cfAccelGlobalEnabled,
                    onCheckedChange = { viewModel.onIntent(SettingsUiIntent.SetCfAccelGlobal(it)) },
                )
                SettingsRowDivider()
                SettingsSwitchRow(
                    icon = Icons.Outlined.Dns,
                    iconTint = pure.success,
                    iconBg = pure.successSoft,
                    title = "DoH 加密 DNS 兜底",
                    subtitle = "系统 DNS 失败时自动回退阿里 / 腾讯 DoH",
                    checked = prefs.dohFallbackEnabled,
                    onCheckedChange = { viewModel.onIntent(SettingsUiIntent.SetDohFallback(it)) },
                )
                SettingsRowDivider()
                SettingsChipRow(
                    icon = Icons.Outlined.Search,
                    iconTint = pure.brandText,
                    iconBg = pure.brandSoft,
                    title = "搜索并发数",
                    options = listOf(2, 4, 6, 8),
                    selected = prefs.searchConcurrency,
                    labelOf = { "$it" },
                    onSelect = { viewModel.onIntent(SettingsUiIntent.SetSearchConcurrency(it)) },
                )
            }

            SettingsSectionHeader("诊断与日志")
            PureGroupedCard {
                SettingsActionRow(
                    icon = Icons.Outlined.BugReport,
                    iconTint = pure.warning,
                    iconBg = pure.warningSoft,
                    title = "本地崩溃日志",
                    subtitle = "仅保存在本机，零网络上传",
                    trailingText = "${state.crashLogs.size} 份",
                    onClick = {
                        viewModel.onIntent(SettingsUiIntent.RefreshCrashLogs)
                        showCrashLogsDialog = true
                    },
                )
            }

            Text(
                text = "PureComic v${BuildConfig.VERSION_NAME} · 零广告 · 零遥测 · 纯 JVM/Kotlin",
                style = MaterialTheme.typography.labelSmall,
                color = pure.textTertiary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            )
            }
        }
    }

    if (showExportDialog) {
        ExportBackupDialog(
            onDismiss = { showExportDialog = false },
            onConfirm = { pass ->
                showExportDialog = false
                pendingExportPassphrase = pass
                exportLauncher.launch("purecomic_backup.json")
            },
        )
    }

    pendingImportRawJson?.let { rawJson ->
        val encrypted = remember(rawJson) { viewModel.isEncryptedBackup(rawJson) }
        ImportBackupDialog(
            isEncrypted = encrypted,
            onDismiss = { pendingImportRawJson = null },
            onConfirm = { pass, overwrite ->
                pendingImportRawJson = null
                viewModel.onIntent(SettingsUiIntent.ImportBackupJson(rawJson, pass, overwrite))
            },
        )
    }

    if (showWebDavDialog) {
        WebDavConfigDialog(
            initialUrl = prefs.webDavUrl,
            initialUsername = prefs.webDavUsername,
            initialPassword = prefs.webDavPassword,
            onDismiss = { showWebDavDialog = false },
            onSave = { url, user, pass -> viewModel.onIntent(SettingsUiIntent.SaveWebDavConfig(url, user, pass)) },
            onTest = { url, user, pass -> viewModel.onIntent(SettingsUiIntent.TestWebDav(url, user, pass)) },
            onUpload = { url, user, pass, bpass ->
                viewModel.onIntent(SettingsUiIntent.UploadWebDavBackup(url, user, pass, bpass))
            },
            onRestore = { url, user, pass, bpass, overwrite ->
                viewModel.onIntent(SettingsUiIntent.RestoreWebDavBackup(url, user, pass, bpass, overwrite))
            },
        )
    }

    if (showCrashLogsDialog) {
        CrashLogDialog(
            logs = state.crashLogs,
            onDismiss = { showCrashLogsDialog = false },
            onClearAll = { viewModel.onIntent(SettingsUiIntent.ClearCrashLogs) },
            onCopied = { scope.launch { snackbarHostState.showSnackbar("已复制崩溃日志") } },
        )
    }

    showGridPickerLandscape?.let { isLandscape ->
        GridColumnPickerDialog(
            isLandscape = isLandscape,
            currentSetting = if (isLandscape) prefs.gridColumnsLandscape else prefs.gridColumnsPortrait,
            autoResolvedColumns = null,
            onSelect = { cols ->
                viewModel.onIntent(
                    if (isLandscape) SettingsUiIntent.SetGridColumnsLandscape(cols)
                    else SettingsUiIntent.SetGridColumnsPortrait(cols),
                )
            },
            onDismiss = { showGridPickerLandscape = null },
        )
    }
}
