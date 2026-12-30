package com.purecomic.core.domain.model

import com.purecomic.core.domain.error.CloudflareChallengeException

enum class DiagnosticStepType {
    CATEGORIES,
    SEARCH,
    DETAIL,
    CHAPTERS,
    FIRST_IMAGE,
}

data class DiagnosticStepResult(
    val step: DiagnosticStepType,
    val passed: Boolean,
    val durationMs: Long,
    val requestUrl: String = "",
    val httpStatusCode: Int? = null,
    val responseSnippet: String = "",
    val errorMessage: String? = null,
    val stackTrace: String? = null,
    val cfChallenge: CloudflareChallengeException? = null,
)

data class DiagnosticReport(
    val sourceId: String,
    val sourceName: String,
    val steps: List<DiagnosticStepResult>,
    val completedAt: Long,
) {
    val allPassed: Boolean get() = steps.isNotEmpty() && steps.all { it.passed }
}
