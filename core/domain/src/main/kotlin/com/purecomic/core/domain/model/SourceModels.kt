package com.purecomic.core.domain.model

data class SourceRule(
    val sourceId: String,
    val engineType: EngineType,
    val name: String,
    val repoId: String? = null,
    val group: String = "",
    val rawPayloadJson: String,
    val isEnabled: Boolean = true,
    val cfAccelEnabled: Boolean = false,
    val latencyMs: Long? = null,
)

data class SourceRepo(
    val repoId: String,
    val name: String,
    val url: String,
    val mirrorUrls: List<String> = emptyList(),
    val autoUpdate: Boolean = false,
    val lastSyncedAt: Long = 0L,
)
