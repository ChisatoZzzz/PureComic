package com.purecomic.core.domain.repository

import com.purecomic.core.domain.model.DownloadStatus
import com.purecomic.core.domain.model.DownloadTask
import com.purecomic.core.domain.model.ReaderMode
import com.purecomic.core.domain.model.ReadingProgress
import com.purecomic.core.domain.model.SourceBinding
import com.purecomic.core.domain.model.SourceRepo
import com.purecomic.core.domain.model.SourceRule
import com.purecomic.core.domain.model.UserPreferences
import com.purecomic.core.domain.model.Work
import kotlinx.coroutines.flow.Flow

interface WorkRepository {
    fun observeFavorites(): Flow<List<Work>>
    fun observeAll(): Flow<List<Work>>
    suspend fun getById(workId: String): Work?
    suspend fun upsert(work: Work)
    suspend fun setFavorite(workId: String, isFavorite: Boolean)
    suspend fun setPinned(workId: String, isPinned: Boolean)
    suspend fun updateReaderModeOverride(workId: String, mode: ReaderMode?)
    suspend fun addReadSeconds(workId: String, deltaSeconds: Long)
    suspend fun delete(workId: String)
}

interface SourceBindingRepository {
    fun observeByWorkId(workId: String): Flow<List<SourceBinding>>
    suspend fun getActiveBinding(workId: String): SourceBinding?
    suspend fun findByRemote(sourceId: String, remoteComicId: String): SourceBinding?
    suspend fun upsert(binding: SourceBinding)
    suspend fun setActiveBinding(workId: String, bindingId: String)
    suspend fun deleteByWorkId(workId: String)
}

interface ReadingProgressRepository {
    fun observeProgress(workId: String): Flow<ReadingProgress?>
    fun observeRecent(limit: Int): Flow<List<ReadingProgress>>
    suspend fun getProgress(workId: String): ReadingProgress?
    suspend fun saveProgress(progress: ReadingProgress)
    suspend fun deleteProgress(workId: String)
}

interface SourceRuleRepository {
    fun observeAll(): Flow<List<SourceRule>>
    fun observeEnabled(): Flow<List<SourceRule>>
    suspend fun getById(sourceId: String): SourceRule?
    suspend fun upsertAll(rules: List<SourceRule>)
    suspend fun setEnabled(sourceId: String, isEnabled: Boolean)
    suspend fun setCfAccelEnabled(sourceId: String, enabled: Boolean)
    suspend fun updateLatency(sourceId: String, latencyMs: Long?)
    suspend fun delete(sourceId: String)
}

interface SourceRepoRepository {
    fun observeAll(): Flow<List<SourceRepo>>
    suspend fun getById(repoId: String): SourceRepo?
    suspend fun upsert(repo: SourceRepo)
    suspend fun delete(repoId: String)
}

interface DownloadRepository {
    fun observeAll(): Flow<List<DownloadTask>>
    fun observeByWorkId(workId: String): Flow<List<DownloadTask>>
    suspend fun getById(taskId: String): DownloadTask?
    suspend fun upsert(task: DownloadTask)
    suspend fun updateStatus(taskId: String, status: DownloadStatus)
    suspend fun delete(taskId: String)
    suspend fun deleteByWorkId(workId: String)
}

interface PreferencesRepository {
    val preferences: Flow<UserPreferences>
    suspend fun update(transform: (UserPreferences) -> UserPreferences)
}
