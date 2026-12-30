package com.purecomic.core.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.purecomic.core.data.db.entity.WorkEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkDao {
    @Query("SELECT * FROM work WHERE isFavorite = 1 ORDER BY isPinned DESC, createdAt DESC")
    fun observeFavorites(): Flow<List<WorkEntity>>

    @Query("SELECT * FROM work ORDER BY isPinned DESC, createdAt DESC")
    fun observeAll(): Flow<List<WorkEntity>>

    @Query("SELECT * FROM work WHERE workId = :workId LIMIT 1")
    suspend fun getById(workId: String): WorkEntity?

    @Upsert
    suspend fun upsert(work: WorkEntity)

    @Query("UPDATE work SET isFavorite = :isFavorite WHERE workId = :workId")
    suspend fun setFavorite(workId: String, isFavorite: Boolean)

    @Query("UPDATE work SET isPinned = :isPinned WHERE workId = :workId")
    suspend fun setPinned(workId: String, isPinned: Boolean)

    @Query("UPDATE work SET readerModeOverride = :mode WHERE workId = :workId")
    suspend fun updateReaderModeOverride(workId: String, mode: String?)

    @Query("UPDATE work SET totalReadSeconds = totalReadSeconds + :deltaSeconds WHERE workId = :workId")
    suspend fun addReadSeconds(workId: String, deltaSeconds: Long)

    @Query("SELECT * FROM work ORDER BY isPinned DESC, createdAt DESC")
    suspend fun getAllOnce(): List<WorkEntity>

    @Query("DELETE FROM work")
    suspend fun deleteAll()

    @Query("DELETE FROM work WHERE workId = :workId")
    suspend fun delete(workId: String)
}
