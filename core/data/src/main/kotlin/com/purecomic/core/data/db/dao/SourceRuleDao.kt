package com.purecomic.core.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.purecomic.core.data.db.entity.SourceRuleEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SourceRuleDao {
    @Query("SELECT * FROM source_rule ORDER BY `group` ASC, name ASC")
    fun observeAll(): Flow<List<SourceRuleEntity>>

    @Query("SELECT * FROM source_rule WHERE isEnabled = 1 ORDER BY `group` ASC, name ASC")
    fun observeEnabled(): Flow<List<SourceRuleEntity>>

    @Query("SELECT * FROM source_rule WHERE sourceId = :sourceId LIMIT 1")
    suspend fun getById(sourceId: String): SourceRuleEntity?

    @Upsert
    suspend fun upsertAll(rules: List<SourceRuleEntity>)

    @Query("UPDATE source_rule SET isEnabled = :isEnabled WHERE sourceId = :sourceId")
    suspend fun setEnabled(sourceId: String, isEnabled: Boolean)

    @Query("UPDATE source_rule SET cfAccelEnabled = :enabled WHERE sourceId = :sourceId")
    suspend fun setCfAccelEnabled(sourceId: String, enabled: Boolean)

    @Query("UPDATE source_rule SET latencyMs = :latencyMs WHERE sourceId = :sourceId")
    suspend fun updateLatency(sourceId: String, latencyMs: Long?)

    @Query("SELECT * FROM source_rule ORDER BY `group` ASC, name ASC")
    suspend fun getAllOnce(): List<SourceRuleEntity>

    @Query("DELETE FROM source_rule")
    suspend fun deleteAll()

    @Query("DELETE FROM source_rule WHERE sourceId = :sourceId")
    suspend fun delete(sourceId: String)
}
