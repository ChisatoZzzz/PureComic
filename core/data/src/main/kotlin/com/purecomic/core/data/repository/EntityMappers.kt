package com.purecomic.core.data.repository

import com.purecomic.core.data.db.entity.DownloadTaskEntity
import com.purecomic.core.data.db.entity.ReadingProgressEntity
import com.purecomic.core.data.db.entity.SourceBindingEntity
import com.purecomic.core.data.db.entity.SourceRepoEntity
import com.purecomic.core.data.db.entity.SourceRuleEntity
import com.purecomic.core.data.db.entity.WorkEntity
import com.purecomic.core.domain.model.DownloadStatus
import com.purecomic.core.domain.model.DownloadTask
import com.purecomic.core.domain.model.EngineType
import com.purecomic.core.domain.model.ReaderMode
import com.purecomic.core.domain.model.ReadingProgress
import com.purecomic.core.domain.model.SourceBinding
import com.purecomic.core.domain.model.SourceRepo
import com.purecomic.core.domain.model.SourceRule
import com.purecomic.core.domain.model.Work
import kotlinx.serialization.json.Json

internal val dataJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

internal fun WorkEntity.toDomain(): Work = Work(
    workId = workId,
    title = title,
    author = author,
    coverUrl = coverUrl,
    isFavorite = isFavorite,
    isPinned = isPinned,
    readerModeOverride = readerModeOverride?.let { name -> ReaderMode.entries.firstOrNull { it.name == name } },
    totalReadSeconds = totalReadSeconds,
    createdAt = createdAt,
)

internal fun Work.toEntity(): WorkEntity = WorkEntity(
    workId = workId,
    title = title,
    author = author,
    coverUrl = coverUrl,
    isFavorite = isFavorite,
    isPinned = isPinned,
    readerModeOverride = readerModeOverride?.name,
    totalReadSeconds = totalReadSeconds,
    createdAt = createdAt,
)

internal fun SourceBindingEntity.toDomain(): SourceBinding = SourceBinding(
    bindingId = bindingId,
    workId = workId,
    sourceId = sourceId,
    remoteComicId = remoteComicId,
    isActive = isActive,
    lastChapterTitle = lastChapterTitle,
    updatedAt = updatedAt,
)

internal fun SourceBinding.toEntity(): SourceBindingEntity = SourceBindingEntity(
    bindingId = bindingId,
    workId = workId,
    sourceId = sourceId,
    remoteComicId = remoteComicId,
    isActive = isActive,
    lastChapterTitle = lastChapterTitle,
    updatedAt = updatedAt,
)

internal fun ReadingProgressEntity.toDomain(): ReadingProgress = ReadingProgress(
    workId = workId,
    chapterIndex = chapterIndex,
    chapterTitleNormalized = chapterTitleNormalized,
    pageIndex = pageIndex,
    pageOffsetRatio = pageOffsetRatio,
    updatedAt = updatedAt,
)

internal fun ReadingProgress.toEntity(): ReadingProgressEntity = ReadingProgressEntity(
    workId = workId,
    chapterIndex = chapterIndex,
    chapterTitleNormalized = chapterTitleNormalized,
    pageIndex = pageIndex,
    pageOffsetRatio = pageOffsetRatio,
    updatedAt = updatedAt,
)

internal fun SourceRuleEntity.toDomain(): SourceRule = SourceRule(
    sourceId = sourceId,
    engineType = EngineType.entries.firstOrNull { it.name == engineType } ?: EngineType.ZSCOMIC,
    name = name,
    repoId = repoId,
    group = group,
    rawPayloadJson = rawPayloadJson,
    isEnabled = isEnabled,
    cfAccelEnabled = cfAccelEnabled,
    latencyMs = latencyMs,
)

internal fun SourceRule.toEntity(): SourceRuleEntity = SourceRuleEntity(
    sourceId = sourceId,
    engineType = engineType.name,
    name = name,
    repoId = repoId,
    group = group,
    rawPayloadJson = rawPayloadJson,
    isEnabled = isEnabled,
    cfAccelEnabled = cfAccelEnabled,
    latencyMs = latencyMs,
)

internal fun SourceRepoEntity.toDomain(): SourceRepo = SourceRepo(
    repoId = repoId,
    name = name,
    url = url,
    mirrorUrls = runCatching { dataJson.decodeFromString<List<String>>(mirrorUrlsJson) }.getOrDefault(emptyList()),
    autoUpdate = autoUpdate,
    lastSyncedAt = lastSyncedAt,
)

internal fun SourceRepo.toEntity(): SourceRepoEntity = SourceRepoEntity(
    repoId = repoId,
    name = name,
    url = url,
    mirrorUrlsJson = dataJson.encodeToString(mirrorUrls),
    autoUpdate = autoUpdate,
    lastSyncedAt = lastSyncedAt,
)

internal fun DownloadTaskEntity.toDomain(): DownloadTask = DownloadTask(
    taskId = taskId,
    workId = workId,
    chapterId = chapterId,
    status = DownloadStatus.entries.firstOrNull { it.name == status } ?: DownloadStatus.PENDING,
    downloadedPages = downloadedPages,
    totalPages = totalPages,
    failedPages = runCatching { dataJson.decodeFromString<List<Int>>(failedPagesJson) }.getOrDefault(emptyList()),
    localDirPath = localDirPath,
)

internal fun DownloadTask.toEntity(): DownloadTaskEntity = DownloadTaskEntity(
    taskId = taskId,
    workId = workId,
    chapterId = chapterId,
    status = status.name,
    downloadedPages = downloadedPages,
    totalPages = totalPages,
    failedPagesJson = dataJson.encodeToString(failedPages),
    localDirPath = localDirPath,
)
