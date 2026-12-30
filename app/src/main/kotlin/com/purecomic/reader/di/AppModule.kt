package com.purecomic.reader.di

import com.purecomic.core.domain.error.CloudflareChallengeException
import com.purecomic.core.domain.model.ComicSource
import com.purecomic.core.ruleengine.diagnostics.SourceHealthChecker
import com.purecomic.core.ruleengine.registry.SourceRegistry
import com.purecomic.core.ruleengine.zscomic.crypto.SubscriptionDecryptor
import com.purecomic.core.ruleengine.zscomic.crypto.SubscriptionFetcher
import com.purecomic.core.ruleengine.zscomic.sandbox.RhinoSandbox
import com.purecomic.feature.reader.engine.ReaderCfHandler
import com.purecomic.feature.reader.engine.ReaderOfflineChapterProvider
import com.purecomic.feature.reader.engine.ReaderSourceProvider
import com.purecomic.reader.data.SourceRuntimeManager
import com.purecomic.reader.domain.AggregateSearchUseCase
import com.purecomic.reader.download.DownloadManager
import com.purecomic.reader.local.LocalComicManager
import com.purecomic.reader.local.LocalComicSource
import com.purecomic.reader.security.AppLockManager
import com.purecomic.reader.ui.bookshelf.BookshelfViewModel
import com.purecomic.reader.ui.cf.CloudflareChallengeCoordinator
import com.purecomic.reader.ui.detail.DetailViewModel
import com.purecomic.reader.ui.discover.DiscoverViewModel
import com.purecomic.reader.ui.downloads.DownloadsViewModel
import com.purecomic.reader.ui.search.SearchViewModel
import com.purecomic.reader.ui.settings.SettingsViewModel
import com.purecomic.reader.ui.sources.DiagnosticsViewModel
import com.purecomic.reader.ui.sources.SourcesViewModel
import com.purecomic.reader.ui.wifi.WifiTransferViewModel
import java.io.File
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val appModule = module {
    single { SourceRegistry() }
    single { RhinoSandbox() }
    single { SubscriptionDecryptor() }
    single { SubscriptionFetcher(get(), get()) }
    single { SourceHealthChecker(get()) }
    single { CloudflareChallengeCoordinator() }
    single { AggregateSearchUseCase() }
    single { LocalComicSource(File(androidContext().filesDir, "local_comics")) }
    single { LocalComicManager(androidContext(), get(), get(), get()) }
    single { AppLockManager(androidContext(), get()) }
    single {
        SourceRuntimeManager(
            sourceRuleRepository = get(),
            preferencesRepository = get(),
            sourceRegistry = get(),
            customDns = get(),
            httpClient = get(),
            decryptor = get(),
            fetcher = get(),
            sandbox = get(),
            localComicSource = get(),
        )
    }
    single {
        val runtimeManager = get<SourceRuntimeManager>()
        DownloadManager(
            context = androidContext(),
            downloadRepository = get(),
            preferencesRepository = get(),
            sourceProvider = { sid -> runtimeManager.getSource(sid) },
            okHttpClient = get(),
        )
    }
    single<ReaderOfflineChapterProvider> { get<DownloadManager>() }
    single<ReaderSourceProvider> {
        val runtimeManager = get<SourceRuntimeManager>()
        object : ReaderSourceProvider {
            override fun getSource(sourceId: String): ComicSource? = runtimeManager.getSource(sourceId)
        }
    }
    single<ReaderCfHandler> {
        val coordinator = get<CloudflareChallengeCoordinator>()
        object : ReaderCfHandler {
            override suspend fun <T> runWithCfRetry(block: suspend () -> T): T = coordinator.runWithCfRetry(block)
            override suspend fun requestVerification(challenge: CloudflareChallengeException): Boolean =
                coordinator.requestVerification(challenge)
        }
    }

    viewModel {
        SettingsViewModel(
            context = androidContext(),
            preferencesRepository = get(),
            runtimeManager = get(),
            appLockManager = get(),
            backupService = get(),
            webDavClient = get(),
            workRepository = get(),
            sourceRuleRepository = get(),
            downloadRepository = get(),
            downloadManager = get(),
        )
    }
    viewModel { SourcesViewModel(get(), get(), get(), get()) }
    viewModel { (sourceId: String) -> DiagnosticsViewModel(sourceId, get(), get(), get()) }
    viewModel { DiscoverViewModel(get(), get(), get(), get()) }
    viewModel { SearchViewModel(get(), get(), get(), get()) }
    viewModel { (sourceId: String, comicId: String, title: String) ->
        DetailViewModel(sourceId, comicId, title, get(), get(), get(), get(), get(), get(), get(), get(), get())
    }
    viewModel { BookshelfViewModel(get(), get(), get(), get(), get()) }
    viewModel { DownloadsViewModel(get(), get()) }
    viewModel { WifiTransferViewModel(get()) }
}
