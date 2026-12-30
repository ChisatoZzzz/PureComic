package com.purecomic.reader.ui.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.purecomic.core.domain.repository.DownloadRepository
import com.purecomic.reader.download.DownloadManager
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class DownloadsViewModel(
    private val downloadRepository: DownloadRepository,
    private val downloadManager: DownloadManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DownloadsUiState())
    val uiState: StateFlow<DownloadsUiState> = _uiState.asStateFlow()

    private val _effects = Channel<DownloadsUiEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    init {
        viewModelScope.launch {
            downloadRepository.observeAll().collect { tasks ->
                val items = tasks.map { task ->
                    val meta = downloadManager.readManifest(task.localDirPath)
                    DownloadDisplayItem(
                        task = task,
                        workTitle = meta?.workTitle?.ifBlank { task.workId } ?: task.workId,
                        chapterTitle = meta?.chapterTitle?.ifBlank { task.chapterId } ?: task.chapterId,
                    )
                }
                _uiState.update {
                    it.copy(
                        items = items,
                        totalSizeBytes = downloadManager.calculateTotalSizeBytes(),
                    )
                }
            }
        }
    }

    fun onIntent(intent: DownloadsUiIntent) {
        viewModelScope.launch {
            when (intent) {
                is DownloadsUiIntent.Pause -> downloadManager.pauseTask(intent.taskId)
                is DownloadsUiIntent.Resume -> downloadManager.resumeTask(intent.taskId)
                is DownloadsUiIntent.RetryFailed -> {
                    downloadManager.retryFailedPages(intent.taskId)
                    _effects.trySend(DownloadsUiEffect.ShowMessage("已加入队列，仅重试失败页"))
                }
                is DownloadsUiIntent.Delete -> {
                    downloadManager.cancelAndDeleteTask(intent.taskId)
                    _effects.trySend(DownloadsUiEffect.ShowMessage("已删除该章节下载"))
                }
                DownloadsUiIntent.ClearAll -> {
                    downloadManager.deleteAllDownloads()
                    _effects.trySend(DownloadsUiEffect.ShowMessage("已清空全部离线下载"))
                }
            }
        }
    }
}
