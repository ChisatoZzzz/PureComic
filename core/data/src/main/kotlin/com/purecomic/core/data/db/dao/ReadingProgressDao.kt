package com.purecomic.core.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.purecomic.core.data.db.entity.ReadingProgressEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ReadingProgressDao {
    @Query("SELECT * FROM reading_progress WHERE workId = :workId LIMIT 1")
    fun observeProgress(workId: String): Flow<ReadingProgressEntity?>

    @Query("SELECT * FROM reading_progress ORDER BY updatedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<ReadingProgressEntity>>

    @Query("SELECT * FROM reading_progress WHERE workId = :workId LIMIT 1")
    suspend fun getProgress(workId: String): ReadingProgressEntity?

    @Upsert
    suspend fun upsert(progress: ReadingProgressEntity)

    @Query("SELECT * FROM reading_progress")
    suspend fun getAllOnce(): List<ReadingProgressEntity>

    @Query("DELETE FROM reading_progress")
    suspend fun deleteAll()

    @Query("DELETE FROM reading_progress WHERE workId = :workId")
    suspend fun deleteProgress(workId: String)
}
