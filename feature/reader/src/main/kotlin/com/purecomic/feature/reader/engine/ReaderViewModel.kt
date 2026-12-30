package com.purecomic.feature.reader.engine

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.purecomic.core.domain.repository.PreferencesRepository
import com.purecomic.core.domain.repository.ReadingProgressRepository
import com.purecomic.core.domain.repository.WorkRepository

class ReaderViewModel(
    args: ReaderLaunchArgs,
    sourceProvider: ReaderSourceProvider,
    cfHandler: ReaderCfHandler,
    prefetcher: ReaderImagePrefetcher,
    workRepository: WorkRepository,
    progressRepository: ReadingProgressRepository,
    preferencesRepository: PreferencesRepository,
    offlineChapterProvider: ReaderOfflineChapterProvider? = null,
) : ViewModel() {

    private val engine = ReaderEngine(
        args = args,
        scope = viewModelScope,
        sourceProvider = sourceProvider,
        cfHandler = cfHandler,
        prefetcher = prefetcher,
        workRepository = workRepository,
        progressRepository = progressRepository,
        preferencesRepository = preferencesRepository,
        offlineChapterProvider = offlineChapterProvider,
    )

    val uiState = engine.uiState
    val effects = engine.effects

    fun onIntent(intent: ReaderUiIntent) = engine.onIntent(intent)

    override fun onCleared() {
        engine.flushAndCancelPrefetches()
        super.onCleared()
    }
}
