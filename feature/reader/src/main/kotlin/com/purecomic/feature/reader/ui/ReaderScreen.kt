package com.purecomic.feature.reader.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import com.purecomic.core.domain.model.ReaderBackground
import com.purecomic.core.domain.model.ReaderMode
import com.purecomic.core.domain.model.ReaderOrientation
import com.purecomic.feature.reader.engine.ReaderLaunchArgs
import com.purecomic.feature.reader.engine.ReaderUiEffect
import com.purecomic.feature.reader.engine.ReaderUiIntent
import com.purecomic.feature.reader.engine.ReaderViewModel
import com.purecomic.feature.reader.input.AutoReadController
import com.purecomic.feature.reader.input.WindowKeyEventInterceptor
import com.purecomic.feature.reader.renderer.ReaderPagedRenderer
import com.purecomic.feature.reader.renderer.ReaderWebtoonRenderer
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun ReaderScreen(
    workId: String,
    sourceId: String,
    comicId: String,
    chapterPath: String,
    chapterTitle: String,
    onBack: () -> Unit,
    viewModel: ReaderViewModel = koinViewModel(
        parameters = { parametersOf(ReaderLaunchArgs(workId, sourceId, comicId, chapterPath, chapterTitle)) },
    ),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val webtoonListState = rememberLazyListState()
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val activity = remember(context) { context.findActivity() }

    val handleBack = {
        viewModel.onIntent(ReaderUiIntent.FlushAndExit)
        onBack()
    }

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is ReaderUiEffect.ShowToast -> snackbarHostState.showSnackbar(effect.message)
                is ReaderUiEffect.RequestCfVerify -> Unit // Handled globally via ReaderCfHandler dialog.
                is ReaderUiEffect.SaveImageToGallery -> scope.launch {
                    val loader = SingletonImageLoader.get(context)
                    val res = ReaderImageSaver.saveToGallery(context, loader, effect.url, effect.headers, effect.suggestedName)
                    snackbarHostState.showSnackbar(res.getOrElse { "保存失败：${it.message}" })
                }
            }
        }
    }

    LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        viewModel.onIntent(ReaderUiIntent.OnLifecycleResume)
    }
    LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_PAUSE) {
        viewModel.onIntent(ReaderUiIntent.OnLifecyclePause)
    }

    // Immersive system bars toggle synced with HUD menu visibility.
    LaunchedEffect(state.isMenuVisible, activity) {
        val window = activity?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (state.isMenuVisible) controller.show(WindowInsetsCompat.Type.systemBars())
        else controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    // Keep screen on, brightness, and orientation management.
    LaunchedEffect(state.preferences.keepScreenOn, activity) {
        val window = activity?.window ?: return@LaunchedEffect
        if (state.preferences.keepScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    LaunchedEffect(state.preferences.readerBrightness, activity) {
        val window = activity?.window ?: return@LaunchedEffect
        val lp = window.attributes
        lp.screenBrightness = if (state.preferences.readerBrightness < 0f) {
            WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        } else {
            state.preferences.readerBrightness.coerceIn(0.02f, 1f)
        }
        window.attributes = lp
    }
    LaunchedEffect(state.preferences.readerOrientation, activity) {
        activity ?: return@LaunchedEffect
        activity.requestedOrientation = when (state.preferences.readerOrientation) {
            ReaderOrientation.SYSTEM -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            ReaderOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            ReaderOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }

    DisposableEffect(activity) {
        val originalOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        onDispose {
            activity?.window?.let { window ->
                val controller = WindowCompat.getInsetsController(window, view)
                controller.show(WindowInsetsCompat.Type.systemBars())
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                val lp = window.attributes
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = lp
            }
            activity?.requestedOrientation = originalOrientation
        }
    }

    WindowKeyEventInterceptor(
        activity = activity,
        volumeKeyPagingEnabled = state.preferences.volumeKeyPagingEnabled,
        readerMode = state.activeReaderMode,
        onAction = { viewModel.onIntent(ReaderUiIntent.ExecuteTapAction(it, fromHardwareKey = true)) },
    )

    AutoReadController(
        isAutoReading = state.isAutoReading,
        isMenuVisible = state.isMenuVisible,
        isZoomed = state.isZoomed,
        readerMode = state.activeReaderMode,
        speed = state.preferences.autoReadSpeed,
        continueChapter = state.preferences.autoReadContinueChapter,
        webtoonListState = webtoonListState,
        hasNextChapter = state.hasNextChapter,
        onAutoNextPage = { viewModel.onIntent(ReaderUiIntent.StepPage(1, fromAutoRead = true)) },
        onAutoNextChapter = { viewModel.onIntent(ReaderUiIntent.NextChapter) },
        onPauseAutoRead = { viewModel.onIntent(ReaderUiIntent.PauseAutoRead) },
    )

    val bgColor = when (state.preferences.readerBackground) {
        ReaderBackground.WHITE -> Color.White
        ReaderBackground.SEPIA -> Color(0xFFF4ECD8)
        ReaderBackground.DARK -> Color(0xFF1F1F1F)
        ReaderBackground.AMOLED -> Color.Black
    }

    Box(modifier = Modifier.fillMaxSize().background(bgColor)) {
        when {
            state.isLoadingChapter -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(color = ReaderPalette.BrandDark)
                    Text("正在加载章节...", color = if (bgColor == Color.White || bgColor == Color(0xFFF4ECD8)) Color.Black else Color.White)
                }
            }
            state.errorMessage != null -> Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(state.errorMessage.orEmpty(), color = MaterialTheme.colorScheme.error)
                    Button(onClick = { viewModel.onIntent(ReaderUiIntent.RetryChapter) }) { Text("重试") }
                    Button(onClick = handleBack) { Text("返回") }
                }
            }
            state.activeReaderMode == ReaderMode.WEBTOON -> ReaderWebtoonRenderer(
                webtoonItems = state.webtoonItems,
                currentChapterIndex = state.currentChapterIndex,
                currentChapterPath = state.currentChapterPath,
                chapterJumpNonce = state.chapterJumpNonce,
                pageJumpTarget = state.pageJumpTarget,
                listState = webtoonListState,
                webtoonScrollCompensation = state.webtoonScrollCompensation,
                hasMorePrevChapter = state.hasMoreWebtoonPrev,
                hasMoreNextChapter = state.hasMoreWebtoonNext,
                isLoadingPrevChapter = state.isLoadingPrevChapter,
                isLoadingNextChapter = state.isLoadingNextChapter,
                onWebtoonPositionChanged = { flatIdx, userScrolled ->
                    viewModel.onIntent(ReaderUiIntent.OnWebtoonPositionChanged(flatIdx, userScrolled))
                },
                onClearWebtoonCompensation = { viewModel.onIntent(ReaderUiIntent.ClearWebtoonCompensation) },
                onClearPageJump = { viewModel.onIntent(ReaderUiIntent.ClearPageJump) },
                onTapAction = { viewModel.onIntent(ReaderUiIntent.ExecuteTapAction(it)) },
                onRetryWebtoonPage = { path, pageIdx -> viewModel.onIntent(ReaderUiIntent.RetryWebtoonPage(path, pageIdx)) },
                onZoomChanged = { viewModel.onIntent(ReaderUiIntent.SetZoomed(it)) },
                onUserTouch = { viewModel.onIntent(ReaderUiIntent.PauseAutoRead) },
                onDecodeTargetWidthChanged = { viewModel.onIntent(ReaderUiIntent.UpdateWebtoonDecodeWidth(it)) },
                landscapeWidthPercent = state.preferences.webtoonLandscapeWidthPercent,
                portraitWidthPercent = state.preferences.webtoonPortraitWidthPercent,
            )
            else -> ReaderPagedRenderer(
                chapterPath = state.currentChapterPath,
                pages = state.pages,
                mode = state.activeReaderMode,
                currentPageIndex = state.currentPageIndex,
                pageJumpTarget = state.pageJumpTarget,
                chapterJumpNonce = state.chapterJumpNonce,
                singleTapActions = state.preferences.tapZoneSingleActions,
                longPressActions = state.preferences.tapZoneLongActions,
                onPageChanged = { viewModel.onIntent(ReaderUiIntent.OnPageChanged(it)) },
                onClearPageJump = { viewModel.onIntent(ReaderUiIntent.ClearPageJump) },
                onTapAction = { viewModel.onIntent(ReaderUiIntent.ExecuteTapAction(it)) },
                onRetryPage = { viewModel.onIntent(ReaderUiIntent.RetryPage(it)) },
                onZoomChanged = { viewModel.onIntent(ReaderUiIntent.SetZoomed(it)) },
                onUserTouch = { viewModel.onIntent(ReaderUiIntent.PauseAutoRead) },
            )
        }

        // Non-touch-intercepting warm eye-care overlay.
        if (state.preferences.warmEyeCareEnabled) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFFFFB74D).copy(alpha = state.preferences.warmEyeCareStrength.coerceIn(0f, 1f) * 0.35f)),
            )
        }

        ReaderHudOverlay(state = state, onBack = handleBack, onIntent = viewModel::onIntent)

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (state.isMenuVisible) 172.dp else 44.dp),
        )
    }

    if (state.isTocVisible) ReaderTocBottomSheet(state, viewModel::onIntent)
    if (state.isSettingsVisible) ReaderSettingsBottomSheet(state, viewModel::onIntent)
    if (state.isTapZoneDialogVisible) {
        TapZoneConfigDialog(
            state = state,
            onIntent = viewModel::onIntent,
            onDismiss = { viewModel.onIntent(ReaderUiIntent.SetTapZoneDialogVisible(false)) },
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
