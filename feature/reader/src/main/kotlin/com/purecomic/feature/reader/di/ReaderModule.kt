package com.purecomic.feature.reader.di

import com.purecomic.feature.reader.engine.CoilReaderImagePrefetcher
import com.purecomic.feature.reader.engine.ReaderImagePrefetcher
import com.purecomic.feature.reader.engine.ReaderLaunchArgs
import com.purecomic.feature.reader.engine.ReaderViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val readerModule = module {
    single<ReaderImagePrefetcher> { CoilReaderImagePrefetcher(androidContext(), get()) }
    viewModel { (args: ReaderLaunchArgs) ->
        ReaderViewModel(
            args = args,
            sourceProvider = get(),
            cfHandler = get(),
            prefetcher = get(),
            workRepository = get(),
            progressRepository = get(),
            preferencesRepository = get(),
            offlineChapterProvider = getOrNull(),
        )
    }
}
