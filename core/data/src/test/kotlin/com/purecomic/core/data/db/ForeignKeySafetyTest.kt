package com.purecomic.core.data.db

import com.purecomic.core.data.db.dao.ReadingProgressDao
import com.purecomic.core.data.db.dao.SourceBindingDao
import com.purecomic.core.data.db.dao.WorkDao
import com.purecomic.core.data.db.entity.ReadingProgressEntity
import com.purecomic.core.data.db.entity.SourceBindingEntity
import com.purecomic.core.data.db.entity.WorkEntity
import com.purecomic.core.data.repository.RoomReadingProgressRepository
import com.purecomic.core.data.repository.RoomSourceBindingRepository
import com.purecomic.core.data.repository.RoomWorkRepository
import com.purecomic.core.domain.model.ReadingProgress
import com.purecomic.core.domain.model.SourceBinding
import com.purecomic.core.domain.model.UserPreferences
import com.purecomic.core.domain.model.Work
import com.purecomic.core.domain.repository.PreferencesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Verifies foreign-key integrity (SQLITE_CONSTRAINT_FOREIGNKEY / code 787) across
 * Work, ReadingProgress, and SourceBinding repositories using strict FK-enforcing fake DAOs.
 */
class ForeignKeySafetyTest {

    private class StrictFakeDb {
        val works = LinkedHashMap<String, WorkEntity>()
        val progress = LinkedHashMap<String, ReadingProgressEntity>()
        val bindings = LinkedHashMap<String, SourceBindingEntity>()
        private val worksFlow = MutableStateFlow<List<WorkEntity>>(emptyList())

        val workDao = object : WorkDao {
            override fun observeFavorites(): Flow<List<WorkEntity>> =
                worksFlow.map { list -> list.filter { it.isFavorite } }

            override fun observeAll(): Flow<List<WorkEntity>> = worksFlow

            override suspend fun getById(workId: String): WorkEntity? = works[workId]

            // Mirrors Room @Upsert (no REPLACE delete+insert cascade wipe).
            override suspend fun upsert(work: WorkEntity) {
                works[work.workId] = work
                worksFlow.value = works.values.toList()
            }

            override suspend fun setFavorite(workId: String, isFavorite: Boolean) {
                works[workId]?.let { works[workId] = it.copy(isFavorite = isFavorite) }
            }

            override suspend fun setPinned(workId: String, isPinned: Boolean) {
                works[workId]?.let { works[workId] = it.copy(isPinned = isPinned) }
            }

            override suspend fun updateReaderModeOverride(workId: String, mode: String?) {
                works[workId]?.let { works[workId] = it.copy(readerModeOverride = mode) }
            }

            override suspend fun addReadSeconds(workId: String, deltaSeconds: Long) {
                works[workId]?.let { works[workId] = it.copy(totalReadSeconds = it.totalReadSeconds + deltaSeconds) }
            }

            override suspend fun getAllOnce(): List<WorkEntity> = works.values.toList()

            override suspend fun deleteAll() {
                works.clear()
                progress.clear()
                bindings.clear()
            }

            override suspend fun delete(workId: String) {
                works.remove(workId)
                // ON DELETE CASCADE
                progress.remove(workId)
                bindings.entries.removeAll { it.value.workId == workId }
            }
        }

        val progressDao = object : ReadingProgressDao {
            override fun observeProgress(workId: String): Flow<ReadingProgressEntity?> =
                MutableStateFlow(progress[workId])

            override fun observeRecent(limit: Int): Flow<List<ReadingProgressEntity>> =
                MutableStateFlow(progress.values.sortedByDescending { it.updatedAt }.take(limit))

            override suspend fun getProgress(workId: String): ReadingProgressEntity? = progress[workId]

            override suspend fun upsert(progress: ReadingProgressEntity) {
                if (progress.workId !in works) {
                    throw IllegalStateException("FOREIGN KEY constraint failed (code 787 SQLITE_CONSTRAINT_FOREIGNKEY)")
                }
                this@StrictFakeDb.progress[progress.workId] = progress
            }

            override suspend fun getAllOnce(): List<ReadingProgressEntity> = progress.values.toList()

            override suspend fun deleteAll() {
                progress.clear()
            }

            override suspend fun deleteProgress(workId: String) {
                progress.remove(workId)
            }
        }

        val bindingDao = object : SourceBindingDao {
            override fun observeByWorkId(workId: String): Flow<List<SourceBindingEntity>> =
                MutableStateFlow(bindings.values.filter { it.workId == workId })

            override suspend fun getActiveBinding(workId: String): SourceBindingEntity? =
                bindings.values.firstOrNull { it.workId == workId && it.isActive }

            override suspend fun findByRemote(sourceId: String, remoteComicId: String): SourceBindingEntity? =
                bindings.values.firstOrNull { it.sourceId == sourceId && it.remoteComicId == remoteComicId }

            override suspend fun upsert(binding: SourceBindingEntity) {
                if (binding.workId !in works) {
                    throw IllegalStateException("FOREIGN KEY constraint failed (code 787 SQLITE_CONSTRAINT_FOREIGNKEY)")
                }
                bindings[binding.bindingId] = binding
            }

            override suspend fun deactivateAllForWork(workId: String) {
                bindings.replaceAll { _, v -> if (v.workId == workId) v.copy(isActive = false) else v }
            }

            override suspend fun activateBinding(workId: String, bindingId: String) {
                bindings[bindingId]?.takeIf { it.workId == workId }?.let {
                    bindings[bindingId] = it.copy(isActive = true)
                }
            }

            override suspend fun getAllOnce(): List<SourceBindingEntity> = bindings.values.toList()

            override suspend fun deleteAll() {
                bindings.clear()
            }

            override suspend fun deleteByWorkId(workId: String) {
                bindings.entries.removeAll { it.value.workId == workId }
            }
        }
    }

    private class FakePrefsRepo(initial: UserPreferences = UserPreferences()) : PreferencesRepository {
        val flow = MutableStateFlow(initial)
        override val preferences: Flow<UserPreferences> = flow
        override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
            flow.value = transform(flow.value)
        }
    }

    @Test
    fun repeatingWorkUpsertPreservesChildProgressAndBindingWithoutFkError() = runTest {
        val db = StrictFakeDb()
        val prefs = FakePrefsRepo()
        val workRepo = RoomWorkRepository(db.workDao, prefs)
        val progressRepo = RoomReadingProgressRepository(db.progressDao, db.workDao, prefs)
        val bindingRepo = RoomSourceBindingRepository(db.bindingDao, db.workDao)

        workRepo.upsert(Work("s1:100", "海贼王", author = "尾田", isFavorite = false))
        bindingRepo.upsert(SourceBinding("b1", "s1:100", "s1", "100", isActive = true, lastChapterTitle = "第100话"))
        progressRepo.saveProgress(ReadingProgress("s1:100", chapterIndex = 12, chapterTitleNormalized = "第13话", pageIndex = 5))

        // Repeat parent upsert (must NOT trigger REPLACE cascade delete).
        workRepo.upsert(Work("s1:100", "海贼王", author = "尾田荣一郎", isFavorite = true))

        assertEquals("尾田荣一郎", workRepo.getById("s1:100")?.author)
        assertNotNull(progressRepo.getProgress("s1:100"))
        assertEquals(12, progressRepo.getProgress("s1:100")?.chapterIndex)
        assertEquals(5, progressRepo.getProgress("s1:100")?.pageIndex)
        assertNotNull(bindingRepo.getActiveBinding("s1:100"))
    }

    @Test
    fun savingProgressOrBindingForMissingOrDeletedWorkSkipsSafelyWithoutThrowing() = runTest {
        val db = StrictFakeDb()
        val prefs = FakePrefsRepo()
        val workRepo = RoomWorkRepository(db.workDao, prefs)
        val progressRepo = RoomReadingProgressRepository(db.progressDao, db.workDao, prefs)
        val bindingRepo = RoomSourceBindingRepository(db.bindingDao, db.workDao)

        // Missing workId: must skip without throwing code 787.
        progressRepo.saveProgress(ReadingProgress("missing:1", chapterIndex = 0, chapterTitleNormalized = "第1话", pageIndex = 3))
        bindingRepo.upsert(SourceBinding("b_missing", "missing:1", "missing", "1"))
        progressRepo.saveProgress(ReadingProgress("   ", chapterIndex = 0, chapterTitleNormalized = "", pageIndex = 1))

        assertNull(progressRepo.getProgress("missing:1"))
        assertNull(bindingRepo.getActiveBinding("missing:1"))

        // Insert -> save child -> delete parent -> late flush arrives: must not crash.
        workRepo.upsert(Work("s1:200", "火影"))
        progressRepo.saveProgress(ReadingProgress("s1:200", chapterIndex = 2, chapterTitleNormalized = "第3话", pageIndex = 1))
        assertNotNull(progressRepo.getProgress("s1:200"))

        workRepo.delete("s1:200")
        assertNull(progressRepo.getProgress("s1:200"))

        progressRepo.saveProgress(ReadingProgress("s1:200", chapterIndex = 2, chapterTitleNormalized = "第3话", pageIndex = 9))
        bindingRepo.upsert(SourceBinding("b_deleted", "s1:200", "s1", "200"))
        assertNull(progressRepo.getProgress("s1:200"))
        assertNull(bindingRepo.getActiveBinding("s1:200"))
    }

    @Test
    fun incognitoModeSkipsProgressWriteEvenWhenParentWorkExists() = runTest {
        val db = StrictFakeDb()
        val prefs = FakePrefsRepo(UserPreferences(incognitoMode = true))
        val workRepo = RoomWorkRepository(db.workDao, prefs)
        val progressRepo = RoomReadingProgressRepository(db.progressDao, db.workDao, prefs)

        workRepo.upsert(Work("s1:300", "鬼灭之刃"))
        progressRepo.saveProgress(ReadingProgress("s1:300", chapterIndex = 1, chapterTitleNormalized = "第2话", pageIndex = 4))
        assertNull(progressRepo.getProgress("s1:300"))

        // Disable incognito -> normal save succeeds.
        prefs.update { it.copy(incognitoMode = false) }
        progressRepo.saveProgress(ReadingProgress("s1:300", chapterIndex = 1, chapterTitleNormalized = "第2话", pageIndex = 4))
        assertEquals(4, progressRepo.getProgress("s1:300")?.pageIndex)
    }
}
