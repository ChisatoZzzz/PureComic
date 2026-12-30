package com.purecomic.core.ruleengine.registry

import com.purecomic.core.domain.error.SourceNotFoundException
import com.purecomic.core.domain.model.ComicSource
import com.purecomic.core.domain.network.DomainHttpClient
import com.purecomic.core.ruleengine.zscomic.ZsComicAdapter
import com.purecomic.core.ruleengine.zscomic.dto.ZsComicRuleDto
import com.purecomic.core.ruleengine.zscomic.sandbox.RhinoSandbox
import java.util.concurrent.ConcurrentHashMap

class SourceRegistry {
    private val sources = ConcurrentHashMap<String, ComicSource>()

    fun register(source: ComicSource) {
        sources[source.id] = source
    }

    fun registerZsComicRule(
        rule: ZsComicRuleDto,
        httpClient: DomainHttpClient,
        sandbox: RhinoSandbox = RhinoSandbox(),
    ): ZsComicAdapter = ZsComicAdapter(rule, httpClient, sandbox).also(::register)

    fun registerAll(newSources: Collection<ComicSource>) {
        newSources.forEach { sources[it.id] = it }
    }

    fun unregister(sourceId: String): ComicSource? = sources.remove(sourceId)

    fun get(sourceId: String): ComicSource? = sources[sourceId]

    fun require(sourceId: String): ComicSource =
        sources[sourceId] ?: throw SourceNotFoundException(sourceId)

    fun getAll(): List<ComicSource> = sources.values.toList()

    fun clear() {
        sources.clear()
    }
}
