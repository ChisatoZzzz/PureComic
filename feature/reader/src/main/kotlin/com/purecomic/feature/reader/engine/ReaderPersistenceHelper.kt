package com.purecomic.feature.reader.engine

import com.purecomic.core.domain.model.ReadingProgress
import com.purecomic.core.domain.model.Work
import com.purecomic.core.domain.repository.ReadingProgressRepository
import com.purecomic.core.domain.repository.WorkRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Handles debounced persistence of [ReadingProgress] and active reading duration
 * while strictly honoring incognito mode and guarding parent `work` row existence.
 */
internal class ReaderPersistenceHelper(
    private val scope: CoroutineScope,
    private val workRepository: WorkRepository,
    private val progressRepository: ReadingProgressRepository,
    private val debounceMs: Long,
    private val clockMillis: () -> Long,
    private val stateProvider: () -> ReaderUiState,
) {
    private var saveDebounceJob: Job? = null
    private var sessionActiveStartMs: Long? = null
    private var hasUnsavedProgress = false

    fun markSessionActive() {
        if (sessionActiveStartMs == null) sessionActiveStartMs = clockMillis()
    }

    fun startSession() {
        sessionActiveStartMs = clockMillis()
    }

    fun markDirty() {
        hasUnsavedProgress = true
    }

    suspend fun ensureParentWorkExists(title: String, author: String, coverUrl: String) {
        val s = stateProvider()
        if (s.preferences.incognitoMode || s.workId.isBlank()) return
        try {
            if (workRepository.getById(s.workId) == null) {
                workRepository.upsert(
                    Work(
                        workId = s.workId,
                        title = title.ifBlank { s.comicId },
                        author = author,
                        coverUrl = coverUrl,
                        createdAt = clockMillis(),
                    ),
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            // Non-fatal fallback; repository guards prevent FK crashes on subsequent saves.
        }
    }

    fun scheduleDebouncedSave() {
        saveDebounceJob?.cancel()
        saveDebounceJob = scope.launch {
            delay(debounceMs)
            persistNow()
        }
    }

    fun flushNow() {
        saveDebounceJob?.cancel()
        saveDebounceJob = null
        scope.launch(NonCancellable) { persistNow() }
    }

    private suspend fun persistNow() {
        val s = stateProvider()
        val now = clockMillis()
        val elapsedSec = sessionActiveStartMs?.let { ((now - it) / 1_000L).coerceAtLeast(0L) } ?: 0L
        sessionActiveStartMs = now
        if (s.preferences.incognitoMode || s.workId.isBlank()) {
            hasUnsavedProgress = false
            return
        }
        try {
            if (elapsedSec > 0L) workRepository.addReadSeconds(s.workId, elapsedSec)
            if (s.currentChapterIndex >= 0 || hasUnsavedProgress) {
                progressRepository.saveProgress(
                    ReadingProgress(
                        workId = s.workId,
                        chapterIndex = s.currentChapterIndex.coerceAtLeast(0),
                        chapterTitleNormalized = ChapterTitleNormalizer.normalize(s.currentChapterTitle),
                        pageIndex = s.currentPageIndex,
                        updatedAt = now,
                    ),
                )
                hasUnsavedProgress = false
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            // Guard exit/background flush races from crashing the main thread.
        }
    }
}
