package com.purecomic.core.data.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "source_rule")
data class SourceRuleEntity(
    @PrimaryKey
    val sourceId: String,
    val engineType: String,
    val name: String,
    val repoId: String? = null,
    val group: String = "",
    val rawPayloadJson: String,
    val isEnabled: Boolean = true,
    val cfAccelEnabled: Boolean = false,
    val latencyMs: Long? = null,
)
