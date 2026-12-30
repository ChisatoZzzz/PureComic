package com.purecomic.reader.ui.downloads

import com.purecomic.core.domain.model.DownloadTask

data class DownloadDisplayItem(
    val task: DownloadTask,
    val workTitle: String,
    val chapterTitle: String,
)

data class DownloadsUiState(
    val items: List<DownloadDisplayItem> = emptyList(),
    val totalSizeBytes: Long = 0L,
)

sealed interface DownloadsUiIntent {
    data class Pause(val taskId: String) : DownloadsUiIntent
    data class Resume(val taskId: String) : DownloadsUiIntent
    data class RetryFailed(val taskId: String) : DownloadsUiIntent
    data class Delete(val taskId: String) : DownloadsUiIntent
    data object ClearAll : DownloadsUiIntent
}

sealed interface DownloadsUiEffect {
    data class ShowMessage(val text: String) : DownloadsUiEffect
}
