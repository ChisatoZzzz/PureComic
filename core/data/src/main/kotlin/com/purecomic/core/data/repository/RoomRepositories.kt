package com.purecomic.core.data.repository

import com.purecomic.core.data.db.dao.DownloadTaskDao
import com.purecomic.core.data.db.dao.ReadingProgressDao
import com.purecomic.core.data.db.dao.SourceBindingDao
import com.purecomic.core.data.db.dao.SourceRepoDao
import com.purecomic.core.data.db.dao.SourceRuleDao
import com.purecomic.core.data.db.dao.WorkDao
import com.purecomic.core.domain.model.DownloadStatus
import com.purecomic.core.domain.model.DownloadTask
import com.purecomic.core.domain.model.ReaderMode
import com.purecomic.core.domain.model.ReadingProgress
import com.purecomic.core.domain.model.SourceBinding
import com.purecomic.core.domain.model.SourceRepo
import com.purecomic.core.domain.model.SourceRule
import com.purecomic.core.domain.model.Work
import com.purecomic.core.domain.repository.DownloadRepository
import com.purecomic.core.domain.repository.PreferencesRepository
import com.purecomic.core.domain.repository.ReadingProgressRepository
import com.purecomic.core.domain.repository.SourceBindingRepository
import com.purecomic.core.domain.repository.SourceRepoRepository
import com.purecomic.core.domain.repository.SourceRuleRepository
import com.purecomic.core.domain.repository.WorkRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class RoomWorkRepository(
    private val dao: WorkDao,
    private val preferencesRepository: PreferencesRepository,
) : WorkRepository {
    override fun observeFavorites(): Flow<List<Work>> = dao.observeFavorites().map { list -> list.map { it.toDomain() } }
    override fun observeAll(): Flow<List<Work>> = dao.observeAll().map { list -> list.map { it.toDomain() } }
    override suspend fun getById(workId: String): Work? = dao.getById(workId)?.toDomain()
    override suspend fun upsert(work: Work) = dao.upsert(work.toEntity())
    override suspend fun setFavorite(workId: String, isFavorite: Boolean) = dao.setFavorite(workId, isFavorite)
    override suspend fun setPinned(workId: String, isPinned: Boolean) = dao.setPinned(workId, isPinned)
    override suspend fun updateReaderModeOverride(workId: String, mode: ReaderMode?) =
        dao.updateReaderModeOverride(workId, mode?.name)
    override suspend fun addReadSeconds(workId: String, deltaSeconds: Long) {
        if (deltaSeconds <= 0L || preferencesRepository.preferences.first().incognitoMode) return
        dao.addReadSeconds(workId, deltaSeconds)
    }
    override suspend fun delete(workId: String) = dao.delete(workId)
}

class RoomSourceBindingRepository(
    private val dao: SourceBindingDao,
    private val workDao: WorkDao,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { it() },
) : SourceBindingRepository {
    override fun observeByWorkId(workId: String): Flow<List<SourceBinding>> =
        dao.observeByWorkId(workId).map { list -> list.map { it.toDomain() } }
    override suspend fun getActiveBinding(workId: String): SourceBinding? = dao.getActiveBinding(workId)?.toDomain()
    override suspend fun findByRemote(sourceId: String, remoteComicId: String): SourceBinding? =
        dao.findByRemote(sourceId, remoteComicId)?.toDomain()
    override suspend fun upsert(binding: SourceBinding) {
        if (binding.workId.isBlank()) return
        runInTransaction {
            if (workDao.getById(binding.workId) != null) {
                dao.upsert(binding.toEntity())
            }
        }
    }
    override suspend fun setActiveBinding(workId: String, bindingId: String) = dao.setActiveBinding(workId, bindingId)
    override suspend fun deleteByWorkId(workId: String) = dao.deleteByWorkId(workId)
}

class RoomReadingProgressRepository(
    private val dao: ReadingProgressDao,
    private val workDao: WorkDao,
    private val preferencesRepository: PreferencesRepository,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { it() },
) : ReadingProgressRepository {
    override fun observeProgress(workId: String): Flow<ReadingProgress?> =
        dao.observeProgress(workId).map { it?.toDomain() }
    override fun observeRecent(limit: Int): Flow<List<ReadingProgress>> =
        dao.observeRecent(limit).map { list -> list.map { it.toDomain() } }
    override suspend fun getProgress(workId: String): ReadingProgress? = dao.getProgress(workId)?.toDomain()
    override suspend fun saveProgress(progress: ReadingProgress) {
        if (progress.workId.isBlank() || preferencesRepository.preferences.first().incognitoMode) return
        runInTransaction {
            if (workDao.getById(progress.workId) != null) {
                dao.upsert(progress.toEntity())
            }
        }
    }
    override suspend fun deleteProgress(workId: String) = dao.deleteProgress(workId)
}

class RoomSourceRuleRepository(private val dao: SourceRuleDao) : SourceRuleRepository {
    override fun observeAll(): Flow<List<SourceRule>> = dao.observeAll().map { list -> list.map { it.toDomain() } }
    override fun observeEnabled(): Flow<List<SourceRule>> = dao.observeEnabled().map { list -> list.map { it.toDomain() } }
    override suspend fun getById(sourceId: String): SourceRule? = dao.getById(sourceId)?.toDomain()
    override suspend fun upsertAll(rules: List<SourceRule>) = dao.upsertAll(rules.map { it.toEntity() })
    override suspend fun setEnabled(sourceId: String, isEnabled: Boolean) = dao.setEnabled(sourceId, isEnabled)
    override suspend fun setCfAccelEnabled(sourceId: String, enabled: Boolean) = dao.setCfAccelEnabled(sourceId, enabled)
    override suspend fun updateLatency(sourceId: String, latencyMs: Long?) = dao.updateLatency(sourceId, latencyMs)
    override suspend fun delete(sourceId: String) = dao.delete(sourceId)
}

class RoomSourceRepoRepository(private val dao: SourceRepoDao) : SourceRepoRepository {
    override fun observeAll(): Flow<List<SourceRepo>> = dao.observeAll().map { list -> list.map { it.toDomain() } }
    override suspend fun getById(repoId: String): SourceRepo? = dao.getById(repoId)?.toDomain()
    override suspend fun upsert(repo: SourceRepo) = dao.upsert(repo.toEntity())
    override suspend fun delete(repoId: String) = dao.delete(repoId)
}

class RoomDownloadRepository(private val dao: DownloadTaskDao) : DownloadRepository {
    override fun observeAll(): Flow<List<DownloadTask>> = dao.observeAll().map { list -> list.map { it.toDomain() } }
    override fun observeByWorkId(workId: String): Flow<List<DownloadTask>> =
        dao.observeByWorkId(workId).map { list -> list.map { it.toDomain() } }
    override suspend fun getById(taskId: String): DownloadTask? = dao.getById(taskId)?.toDomain()
    override suspend fun upsert(task: DownloadTask) = dao.upsert(task.toEntity())
    override suspend fun updateStatus(taskId: String, status: DownloadStatus) = dao.updateStatus(taskId, status.name)
    override suspend fun delete(taskId: String) = dao.delete(taskId)
    override suspend fun deleteByWorkId(workId: String) = dao.deleteByWorkId(workId)
}
