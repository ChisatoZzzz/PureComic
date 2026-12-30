package com.purecomic.core.data.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "work")
data class WorkEntity(
    @PrimaryKey
    val workId: String,
    val title: String,
    val author: String = "",
    val coverUrl: String = "",
    val isFavorite: Boolean = false,
    val isPinned: Boolean = false,
    val readerModeOverride: String? = null,
    val totalReadSeconds: Long = 0L,
    val createdAt: Long = 0L,
)
