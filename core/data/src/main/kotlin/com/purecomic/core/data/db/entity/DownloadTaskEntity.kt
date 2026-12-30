package com.purecomic.core.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "download_task",
    indices = [
        Index(value = ["workId"]),
    ],
)
data class DownloadTaskEntity(
    @PrimaryKey
    val taskId: String,
    val workId: String,
    val chapterId: String,
    val status: String,
    val downloadedPages: Int = 0,
    val totalPages: Int = 0,
    val failedPagesJson: String = "[]",
    val localDirPath: String = "",
)
