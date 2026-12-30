package com.purecomic.core.data.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "source_repo")
data class SourceRepoEntity(
    @PrimaryKey
    val repoId: String,
    val name: String,
    val url: String,
    val mirrorUrlsJson: String = "[]",
    val autoUpdate: Boolean = false,
    val lastSyncedAt: Long = 0L,
)
