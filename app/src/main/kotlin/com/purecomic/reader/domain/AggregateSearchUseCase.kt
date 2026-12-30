package com.purecomic.reader.domain

import com.purecomic.core.domain.error.CloudflareChallengeException
import com.purecomic.core.domain.model.ComicSource
import com.purecomic.core.domain.model.ComicSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

data class SourceSearchEntry(
    val sourceId: String,
    val sourceName: String,
    val summary: ComicSummary,
)

data class AggregatedComic(
    val normalizedTitle: String,
    val displayTitle: String,
    val coverUrl: String,
    val author: String,
    val latestUpdate: String,
    val entries: List<SourceSearchEntry>,
)

enum class SourceSearchStatus {
    PENDING,
    RUNNING,
    SUCCESS,
    FAILED,
    CF_REQUIRED,
}

data class SourceSearchProgress(
    val sourceId: String,
    val sourceName: String,
    val status: SourceSearchStatus,
    val resultCount: Int = 0,
    val errorMessage: String? = null,
    val cfChallenge: CloudflareChallengeException? = null,
)

data class SearchFilterOptions(
    val exactTitleMatch: Boolean = false,
    val authorOnly: Boolean = false,
)

/**
 * Pure Kotlin concurrent multi-source search use case.
 * Aggregates results across sources by normalized title while isolating per-source failures.
 */
class AggregateSearchUseCase {

    suspend fun searchAll(
        query: String,
        sources: List<ComicSource>,
        concurrency: Int = 4,
        page: Int = 1,
        filters: SearchFilterOptions = SearchFilterOptions(),
        onProgress: (SourceSearchProgress) -> Unit = {},
        onPartialResults: (List<AggregatedComic>) -> Unit = {},
    ): List<AggregatedComic> = coroutineScope {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty() || sources.isEmpty()) return@coroutineScope emptyList()

        val semaphore = Semaphore(concurrency.coerceIn(1, 8))
        val collectedLock = Any()
        val collectedEntries = mutableListOf<SourceSearchEntry>()

        sources.forEach { source ->
            onProgress(SourceSearchProgress(source.id, source.name, SourceSearchStatus.PENDING))
        }

        val deferreds = sources.map { source ->
            async {
                semaphore.withPermit {
                    onProgress(SourceSearchProgress(source.id, source.name, SourceSearchStatus.RUNNING))
                    try {
                        val paged = source.search(cleanQuery, page)
                        val filtered = applyFilters(paged.items, cleanQuery, filters)
                        val entries = filtered.map { summary ->
                            SourceSearchEntry(source.id, source.name, summary)
                        }
                        val snapshot = synchronized(collectedLock) {
                            collectedEntries.addAll(entries)
                            aggregateEntries(collectedEntries)
                        }
                        onProgress(
                            SourceSearchProgress(
                                sourceId = source.id,
                                sourceName = source.name,
                                status = SourceSearchStatus.SUCCESS,
                                resultCount = entries.size,
                            ),
                        )
                        onPartialResults(snapshot)
                        entries
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (cf: CloudflareChallengeException) {
                        onProgress(
                            SourceSearchProgress(
                                sourceId = source.id,
                                sourceName = source.name,
                                status = SourceSearchStatus.CF_REQUIRED,
                                errorMessage = "需要 Cloudflare 验证",
                                cfChallenge = cf,
                            ),
                        )
                        emptyList()
                    } catch (e: Exception) {
                        onProgress(
                            SourceSearchProgress(
                                sourceId = source.id,
                                sourceName = source.name,
                                status = SourceSearchStatus.FAILED,
                                errorMessage = e.message ?: e::class.simpleName,
                            ),
                        )
                        emptyList()
                    }
                }
            }
        }

        deferreds.awaitAll()
        synchronized(collectedLock) { aggregateEntries(collectedEntries) }
    }

    suspend fun searchSingleSource(
        query: String,
        source: ComicSource,
        page: Int = 1,
        filters: SearchFilterOptions = SearchFilterOptions(),
    ): Pair<SourceSearchProgress, List<SourceSearchEntry>> {
        val cleanQuery = query.trim()
        return try {
            val paged = source.search(cleanQuery, page)
            val filtered = applyFilters(paged.items, cleanQuery, filters)
            val entries = filtered.map { SourceSearchEntry(source.id, source.name, it) }
            SourceSearchProgress(
                sourceId = source.id,
                sourceName = source.name,
                status = SourceSearchStatus.SUCCESS,
                resultCount = entries.size,
            ) to entries
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (cf: CloudflareChallengeException) {
            SourceSearchProgress(
                sourceId = source.id,
                sourceName = source.name,
                status = SourceSearchStatus.CF_REQUIRED,
                errorMessage = "需要 Cloudflare 验证",
                cfChallenge = cf,
            ) to emptyList()
        } catch (e: Exception) {
            SourceSearchProgress(
                sourceId = source.id,
                sourceName = source.name,
                status = SourceSearchStatus.FAILED,
                errorMessage = e.message ?: e::class.simpleName,
            ) to emptyList()
        }
    }

    fun mergeEntries(
        existing: List<AggregatedComic>,
        sourceId: String,
        newEntries: List<SourceSearchEntry>,
    ): List<AggregatedComic> {
        val flat = existing.flatMap { it.entries }.filterNot { it.sourceId == sourceId } + newEntries
        return aggregateEntries(flat)
    }

    fun aggregateEntries(entries: List<SourceSearchEntry>): List<AggregatedComic> {
        if (entries.isEmpty()) return emptyList()
        return entries
            .groupBy { normalizeTitle(it.summary.title) }
            .map { (normalized, group) ->
                val deduped = group.distinctBy { "${it.sourceId}|${it.summary.id}" }
                val primary = deduped.firstOrNull { it.summary.coverUrl.isNotBlank() }?.summary
                    ?: deduped.first().summary
                AggregatedComic(
                    normalizedTitle = normalized,
                    displayTitle = primary.title,
                    coverUrl = primary.coverUrl,
                    author = deduped.firstOrNull { it.summary.author.isNotBlank() }?.summary?.author.orEmpty(),
                    latestUpdate = deduped.firstOrNull { it.summary.latestUpdate.isNotBlank() }?.summary?.latestUpdate.orEmpty(),
                    entries = deduped,
                )
            }
            .sortedByDescending { it.entries.size }
    }

    private fun applyFilters(
        items: List<ComicSummary>,
        query: String,
        filters: SearchFilterOptions,
    ): List<ComicSummary> {
        val normQuery = normalizeTitle(query)
        return items.filter { item ->
            val matchExact = if (filters.exactTitleMatch) {
                normalizeTitle(item.title) == normQuery
            } else {
                true
            }
            val matchAuthor = if (filters.authorOnly) {
                normalizeTitle(item.author).contains(normQuery)
            } else {
                true
            }
            matchExact && matchAuthor
        }
    }

    companion object {
        fun normalizeTitle(title: String): String =
            SearchTextNormalizer.normalizeForKey(title)
    }
}
