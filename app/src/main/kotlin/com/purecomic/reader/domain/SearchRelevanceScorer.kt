package com.purecomic.reader.domain

enum class SearchRelevanceTier(val priority: Int) {
    EXACT(0),
    CONTAINS(1),
    TOKEN_OR_AUTHOR(2),
    BROAD(3),
}

data class RankedSearchResult(
    val visibleGroups: List<AggregatedComic>,
    val hiddenBroadCount: Int,
)

/**
 * 4-tier relevance scorer with multi-source consensus tie-breaking:
 * 1. Tier 1 (EXACT): normalized title == normalized query
 * 2. Tier 2 (CONTAINS): normalized title starts with or contains full query (higher coverage first)
 * 3. Tier 3 (TOKEN_OR_AUTHOR): all whitespace-split tokens match title or author
 * 4. Tier 4 (BROAD): unmatched site results sink to the bottom
 *
 * Within the same tier, multi-source consensus (`entries.size` descending) floats higher.
 */
object SearchRelevanceScorer {

    private data class ScoredGroup(
        val group: AggregatedComic,
        val tier: SearchRelevanceTier,
        val isPrefix: Boolean,
        val coverage: Float,
        val authorContains: Boolean,
        val authorTokensMatched: Boolean,
    )

    fun filterAndRank(
        groups: List<AggregatedComic>,
        query: String,
        filters: SearchFilterOptions = SearchFilterOptions(),
        showAllOverride: Boolean = false,
    ): RankedSearchResult {
        if (groups.isEmpty()) return RankedSearchResult(emptyList(), 0)
        val normQuery = SearchTextNormalizer.normalizeForKey(query)
        val tokens = SearchTextNormalizer.normalizeForTokens(query)
        if (normQuery.isEmpty()) {
            val sorted = groups.sortedWith(
                compareByDescending<AggregatedComic> { it.entries.size }.thenBy { it.displayTitle },
            )
            return RankedSearchResult(sorted, 0)
        }

        val scored = groups.map { group -> scoreGroup(group, normQuery, tokens, filters.authorOnly) }
        val ranked = scored.sortedWith(
            compareBy<ScoredGroup> { it.tier.priority }
                .thenByDescending { it.isPrefix }
                .thenByDescending { it.coverage }
                .thenByDescending { it.group.entries.size }
                .thenBy { it.group.displayTitle },
        )

        val authorFiltered = if (filters.authorOnly) {
            ranked.filter { it.authorContains || it.authorTokensMatched }
        } else {
            ranked
        }

        if (!filters.exactTitleMatch) {
            return RankedSearchResult(
                visibleGroups = authorFiltered.map { it.group },
                hiddenBroadCount = 0,
            )
        }

        val exactMatches = authorFiltered.filter { scoredItem ->
            if (filters.authorOnly) {
                scoredItem.authorContains
            } else {
                scoredItem.tier == SearchRelevanceTier.EXACT || scoredItem.tier == SearchRelevanceTier.CONTAINS
            }
        }
        val hiddenCount = (authorFiltered.size - exactMatches.size).coerceAtLeast(0)
        return if (showAllOverride) {
            RankedSearchResult(
                visibleGroups = authorFiltered.map { it.group },
                hiddenBroadCount = 0,
            )
        } else {
            RankedSearchResult(
                visibleGroups = exactMatches.map { it.group },
                hiddenBroadCount = hiddenCount,
            )
        }
    }

    private fun scoreGroup(
        group: AggregatedComic,
        normQuery: String,
        tokens: List<String>,
        authorOnly: Boolean,
    ): ScoredGroup {
        val candidateTitles = buildList {
            add(group.displayTitle)
            group.entries.forEach { add(it.summary.title) }
        }.distinct()
        val candidateAuthors = buildList {
            if (group.author.isNotBlank()) add(group.author)
            group.entries.forEach { if (it.summary.author.isNotBlank()) add(it.summary.author) }
        }.distinct()

        var authorExact = false
        var authorPrefix = false
        var authorContains = false
        var authorCoverage = 0f
        var authorTokensMatched = false

        for (rawAuthor in candidateAuthors) {
            val normAuthor = SearchTextNormalizer.normalizeForKey(rawAuthor)
            if (normAuthor.isEmpty()) continue
            if (normAuthor == normQuery) {
                authorExact = true
                authorPrefix = true
                authorContains = true
                authorCoverage = 1f
            } else if (normAuthor.contains(normQuery)) {
                authorContains = true
                if (normAuthor.startsWith(normQuery)) authorPrefix = true
                authorCoverage = maxOf(authorCoverage, normQuery.length.toFloat() / normAuthor.length.toFloat())
            }
            if (tokens.isNotEmpty() && tokens.all { normAuthor.contains(it) }) {
                authorTokensMatched = true
            }
        }

        if (authorOnly) {
            val tier = when {
                authorExact -> SearchRelevanceTier.EXACT
                authorContains -> SearchRelevanceTier.CONTAINS
                authorTokensMatched -> SearchRelevanceTier.TOKEN_OR_AUTHOR
                else -> SearchRelevanceTier.BROAD
            }
            return ScoredGroup(
                group = group,
                tier = tier,
                isPrefix = authorPrefix,
                coverage = authorCoverage,
                authorContains = authorContains,
                authorTokensMatched = authorTokensMatched,
            )
        }

        var bestTier = SearchRelevanceTier.BROAD
        var bestPrefix = false
        var bestCoverage = 0f

        for (rawTitle in candidateTitles) {
            val normTitle = SearchTextNormalizer.normalizeForKey(rawTitle)
            if (normTitle.isEmpty()) continue
            when {
                normTitle == normQuery -> {
                    bestTier = SearchRelevanceTier.EXACT
                    bestPrefix = true
                    bestCoverage = 1f
                }
                normTitle.contains(normQuery) -> {
                    val cov = normQuery.length.toFloat() / normTitle.length.toFloat()
                    val prefix = normTitle.startsWith(normQuery)
                    if (bestTier.priority > SearchRelevanceTier.CONTAINS.priority) {
                        bestTier = SearchRelevanceTier.CONTAINS
                        bestPrefix = prefix
                        bestCoverage = cov
                    } else if (bestTier == SearchRelevanceTier.CONTAINS) {
                        if (prefix && !bestPrefix) {
                            bestPrefix = true
                            bestCoverage = cov
                        } else if (prefix == bestPrefix && cov > bestCoverage) {
                            bestCoverage = cov
                        }
                    }
                }
                tokens.isNotEmpty() && tokens.all { normTitle.contains(it) } -> {
                    if (bestTier.priority > SearchRelevanceTier.TOKEN_OR_AUTHOR.priority) {
                        bestTier = SearchRelevanceTier.TOKEN_OR_AUTHOR
                        bestCoverage = 0f
                    }
                }
            }
        }

        if (bestTier == SearchRelevanceTier.BROAD && (authorContains || authorTokensMatched)) {
            bestTier = SearchRelevanceTier.TOKEN_OR_AUTHOR
            bestCoverage = 0f
        }

        return ScoredGroup(
            group = group,
            tier = bestTier,
            isPrefix = bestPrefix,
            coverage = bestCoverage,
            authorContains = authorContains,
            authorTokensMatched = authorTokensMatched,
        )
    }
}
