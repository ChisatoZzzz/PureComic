package com.purecomic.core.data.di

import androidx.room.Room
import androidx.room.withTransaction
import com.purecomic.core.data.backup.BackupCrypto
import com.purecomic.core.data.backup.BackupService
import com.purecomic.core.data.datastore.UserPreferencesDataStore
import com.purecomic.core.data.db.PureComicDatabase
import com.purecomic.core.data.repository.RoomDownloadRepository
import com.purecomic.core.data.repository.RoomReadingProgressRepository
import com.purecomic.core.data.repository.RoomSourceBindingRepository
import com.purecomic.core.data.repository.RoomSourceRepoRepository
import com.purecomic.core.data.repository.RoomSourceRuleRepository
import com.purecomic.core.data.repository.RoomWorkRepository
import com.purecomic.core.domain.repository.DownloadRepository
import com.purecomic.core.domain.repository.PreferencesRepository
import com.purecomic.core.domain.repository.ReadingProgressRepository
import com.purecomic.core.domain.repository.SourceBindingRepository
import com.purecomic.core.domain.repository.SourceRepoRepository
import com.purecomic.core.domain.repository.SourceRuleRepository
import com.purecomic.core.domain.repository.WorkRepository
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val dataModule = module {
    single {
        Room.databaseBuilder(
            androidContext(),
            PureComicDatabase::class.java,
            PureComicDatabase.DATABASE_NAME,
        ).build()
    }

    single { get<PureComicDatabase>().workDao() }
    single { get<PureComicDatabase>().sourceBindingDao() }
    single { get<PureComicDatabase>().readingProgressDao() }
    single { get<PureComicDatabase>().sourceRuleDao() }
    single { get<PureComicDatabase>().sourceRepoDao() }
    single { get<PureComicDatabase>().downloadTaskDao() }

    single<PreferencesRepository> { UserPreferencesDataStore(androidContext()) }
    single<WorkRepository> { RoomWorkRepository(get(), get()) }
    single<SourceBindingRepository> {
        val db = get<PureComicDatabase>()
        RoomSourceBindingRepository(
            dao = get(),
            workDao = get(),
            runInTransaction = { block -> db.withTransaction { block() } },
        )
    }
    single<ReadingProgressRepository> {
        val db = get<PureComicDatabase>()
        RoomReadingProgressRepository(
            dao = get(),
            workDao = get(),
            preferencesRepository = get(),
            runInTransaction = { block -> db.withTransaction { block() } },
        )
    }
    single<SourceRuleRepository> { RoomSourceRuleRepository(get()) }
    single<SourceRepoRepository> { RoomSourceRepoRepository(get()) }
    single<DownloadRepository> { RoomDownloadRepository(get()) }
    single { BackupCrypto() }
    single { BackupService(get(), get(), get()) }
}
