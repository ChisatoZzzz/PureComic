package com.purecomic.reader.ui.discover

object DiscoverSourceSelector {
    fun resolveSelectedSourceId(
        options: List<DiscoverSourceOption>,
        currentSelectedId: String?,
        persistedSourceId: String?,
    ): String? {
        if (options.isEmpty()) return null
        if (!currentSelectedId.isNullOrBlank() && options.any { it.id == currentSelectedId }) {
            return currentSelectedId
        }
        if (!persistedSourceId.isNullOrBlank() && options.any { it.id == persistedSourceId }) {
            return persistedSourceId
        }
        return options.first().id
    }
}
