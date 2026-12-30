package com.purecomic.core.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.purecomic.core.data.db.entity.DownloadTaskEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadTaskDao {
    @Query("SELECT * FROM download_task ORDER BY taskId ASC")
    fun observeAll(): Flow<List<DownloadTaskEntity>>

    @Query("SELECT * FROM download_task WHERE workId = :workId ORDER BY chapterId ASC")
    fun observeByWorkId(workId: String): Flow<List<DownloadTaskEntity>>

    @Query("SELECT * FROM download_task WHERE taskId = :taskId LIMIT 1")
    suspend fun getById(taskId: String): DownloadTaskEntity?

    @Upsert
    suspend fun upsert(task: DownloadTaskEntity)

    @Query("UPDATE download_task SET status = :status WHERE taskId = :taskId")
    suspend fun updateStatus(taskId: String, status: String)

    @Query("DELETE FROM download_task WHERE taskId = :taskId")
    suspend fun delete(taskId: String)

    @Query("DELETE FROM download_task WHERE workId = :workId")
    suspend fun deleteByWorkId(workId: String)
}
