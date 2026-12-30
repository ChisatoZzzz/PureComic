package com.purecomic.core.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import com.purecomic.core.data.db.dao.DownloadTaskDao
import com.purecomic.core.data.db.dao.ReadingProgressDao
import com.purecomic.core.data.db.dao.SourceBindingDao
import com.purecomic.core.data.db.dao.SourceRepoDao
import com.purecomic.core.data.db.dao.SourceRuleDao
import com.purecomic.core.data.db.dao.WorkDao
import com.purecomic.core.data.db.entity.DownloadTaskEntity
import com.purecomic.core.data.db.entity.ReadingProgressEntity
import com.purecomic.core.data.db.entity.SourceBindingEntity
import com.purecomic.core.data.db.entity.SourceRepoEntity
import com.purecomic.core.data.db.entity.SourceRuleEntity
import com.purecomic.core.data.db.entity.WorkEntity

@Database(
    entities = [
        WorkEntity::class,
        SourceBindingEntity::class,
        ReadingProgressEntity::class,
        SourceRuleEntity::class,
        SourceRepoEntity::class,
        DownloadTaskEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class PureComicDatabase : RoomDatabase() {
    abstract fun workDao(): WorkDao
    abstract fun sourceBindingDao(): SourceBindingDao
    abstract fun readingProgressDao(): ReadingProgressDao
    abstract fun sourceRuleDao(): SourceRuleDao
    abstract fun sourceRepoDao(): SourceRepoDao
    abstract fun downloadTaskDao(): DownloadTaskDao

    companion object {
        const val DATABASE_NAME = "purecomic.db"
    }
}
