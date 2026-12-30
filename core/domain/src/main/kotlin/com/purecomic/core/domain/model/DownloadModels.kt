package com.purecomic.core.domain.model

enum class DownloadStatus {
    PENDING,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    PARTIAL_FAILED,
    FAILED,
}

data class DownloadTask(
    val taskId: String,
    val workId: String,
    val chapterId: String,
    val status: DownloadStatus,
    val downloadedPages: Int = 0,
    val totalPages: Int = 0,
    val failedPages: List<Int> = emptyList(),
    val localDirPath: String = "",
)
