package com.purecomic.core.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "source_binding",
    foreignKeys = [
        ForeignKey(
            entity = WorkEntity::class,
            parentColumns = ["workId"],
            childColumns = ["workId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["workId"]),
        Index(value = ["sourceId", "remoteComicId"], unique = true),
    ],
)
data class SourceBindingEntity(
    @PrimaryKey
    val bindingId: String,
    val workId: String,
    val sourceId: String,
    val remoteComicId: String,
    val isActive: Boolean = true,
    val lastChapterTitle: String = "",
    val updatedAt: Long = 0L,
)
