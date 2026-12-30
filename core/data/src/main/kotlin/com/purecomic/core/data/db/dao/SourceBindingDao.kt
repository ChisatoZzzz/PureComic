package com.purecomic.core.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.purecomic.core.data.db.entity.SourceBindingEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SourceBindingDao {
    @Query("SELECT * FROM source_binding WHERE workId = :workId ORDER BY isActive DESC, updatedAt DESC")
    fun observeByWorkId(workId: String): Flow<List<SourceBindingEntity>>

    @Query("SELECT * FROM source_binding WHERE workId = :workId AND isActive = 1 LIMIT 1")
    suspend fun getActiveBinding(workId: String): SourceBindingEntity?

    @Query("SELECT * FROM source_binding WHERE sourceId = :sourceId AND remoteComicId = :remoteComicId LIMIT 1")
    suspend fun findByRemote(sourceId: String, remoteComicId: String): SourceBindingEntity?

    @Upsert
    suspend fun upsert(binding: SourceBindingEntity)

    @Query("UPDATE source_binding SET isActive = 0 WHERE workId = :workId")
    suspend fun deactivateAllForWork(workId: String)

    @Query("UPDATE source_binding SET isActive = 1 WHERE workId = :workId AND bindingId = :bindingId")
    suspend fun activateBinding(workId: String, bindingId: String)

    @Transaction
    suspend fun setActiveBinding(workId: String, bindingId: String) {
        deactivateAllForWork(workId)
        activateBinding(workId, bindingId)
    }

    @Query("SELECT * FROM source_binding")
    suspend fun getAllOnce(): List<SourceBindingEntity>

    @Query("DELETE FROM source_binding")
    suspend fun deleteAll()

    @Query("DELETE FROM source_binding WHERE workId = :workId")
    suspend fun deleteByWorkId(workId: String)
}
