package com.purecomic.core.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

@Entity(
    tableName = "reading_progress",
    foreignKeys = [
        ForeignKey(
            entity = WorkEntity::class,
            parentColumns = ["workId"],
            childColumns = ["workId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class ReadingProgressEntity(
    @PrimaryKey
    val workId: String,
    val chapterIndex: Int,
    val chapterTitleNormalized: String,
    val pageIndex: Int,
    val pageOffsetRatio: Float = 0f,
    val updatedAt: Long = 0L,
)
