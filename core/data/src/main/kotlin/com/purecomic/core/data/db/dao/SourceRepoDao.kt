package com.purecomic.core.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.purecomic.core.data.db.entity.SourceRepoEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SourceRepoDao {
    @Query("SELECT * FROM source_repo ORDER BY name ASC")
    fun observeAll(): Flow<List<SourceRepoEntity>>

    @Query("SELECT * FROM source_repo WHERE repoId = :repoId LIMIT 1")
    suspend fun getById(repoId: String): SourceRepoEntity?

    @Upsert
    suspend fun upsert(repo: SourceRepoEntity)

    @Query("SELECT * FROM source_repo ORDER BY name ASC")
    suspend fun getAllOnce(): List<SourceRepoEntity>

    @Query("DELETE FROM source_repo")
    suspend fun deleteAll()

    @Query("DELETE FROM source_repo WHERE repoId = :repoId")
    suspend fun delete(repoId: String)
}
