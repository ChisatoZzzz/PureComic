package com.purecomic.reader.data

import com.purecomic.core.domain.model.ComicSource
import com.purecomic.core.domain.model.EngineType
import com.purecomic.core.domain.model.SourceRepo
import com.purecomic.core.domain.model.SourceRule
import com.purecomic.core.domain.network.DomainHttpClient
import com.purecomic.core.domain.network.HttpMethod
import com.purecomic.core.domain.network.HttpRequest
import com.purecomic.core.domain.repository.PreferencesRepository
import com.purecomic.core.domain.repository.SourceRuleRepository
import com.purecomic.core.network.dns.CfDnsRule
import com.purecomic.core.network.dns.CustomDns
import com.purecomic.core.ruleengine.registry.SourceRegistry
import com.purecomic.core.ruleengine.zscomic.crypto.SubscriptionDecryptor
import com.purecomic.core.ruleengine.zscomic.crypto.SubscriptionFetchResult
import com.purecomic.core.ruleengine.zscomic.crypto.SubscriptionFetcher
import com.purecomic.core.ruleengine.zscomic.dto.ZsComicRuleDto
import com.purecomic.core.ruleengine.zscomic.dto.ZsRuleJsonParser
import com.purecomic.core.ruleengine.zscomic.sandbox.RhinoSandbox
import com.purecomic.reader.local.LocalComicSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlin.system.measureTimeMillis

data class ImportPreviewItem(
    val sourceId: String,
    val name: String,
    val baseUrl: String,
    val dto: ZsComicRuleDto,
)

data class ImportPreview(
    val added: List<ImportPreviewItem>,
    val updated: List<ImportPreviewItem>,
    val skipped: List<ImportPreviewItem>,
    val repoId: String? = null,
) {
    val totalActionable: Int get() = added.size + updated.size
}

data class ResolvedLoginTarget(
    val loginUrl: String,
    val baseUrl: String?,
    val userAgent: String?,
)

/**
 * Coordinates Room persisted rules with runtime [SourceRegistry] and [CustomDns].
 */
class SourceRuntimeManager(
    private val sourceRuleRepository: SourceRuleRepository,
    private val preferencesRepository: PreferencesRepository,
    private val sourceRegistry: SourceRegistry,
    private val customDns: CustomDns,
    private val httpClient: DomainHttpClient,
    private val decryptor: SubscriptionDecryptor,
    private val fetcher: SubscriptionFetcher,
    private val sandbox: RhinoSandbox = RhinoSandbox(),
    private val localComicSource: LocalComicSource? = null,
) {
    suspend fun syncFromDatabase() {
        val prefs = preferencesRepository.preferences.first()
        customDns.setGlobalEnabled(prefs.cfAccelGlobalEnabled)
        customDns.setDohEnabled(prefs.dohFallbackEnabled)
        val rules = sourceRuleRepository.observeAll().first()
        applyRulesToRuntime(rules)
    }

    fun applyRulesToRuntime(rules: List<SourceRule>) {
        sourceRegistry.clear()
        localComicSource?.let { sourceRegistry.register(it) }
        val dnsRules = mutableListOf<CfDnsRule>()
        rules.forEach { rule ->
            if (!rule.isEnabled) return@forEach
            if (rule.engineType != EngineType.ZSCOMIC) return@forEach
            val dto = runCatching {
                ZsRuleJsonParser.parseRules(rule.rawPayloadJson).firstOrNull()
            }.getOrNull() ?: return@forEach
            val adapter = sourceRegistry.registerZsComicRule(dto, httpClient, sandbox)
            val domains = parseStringOrArray(dto.cfDomains)
            val ips = parseStringOrArray(dto.cfIps)
            if (domains.isNotEmpty() && ips.isNotEmpty()) {
                dnsRules.add(
                    CfDnsRule(
                        sourceId = adapter.id,
                        enabled = rule.cfAccelEnabled,
                        domains = domains,
                        ips = ips,
                    ),
                )
            }
        }
        customDns.replaceAllRules(dnsRules)
    }

    fun getEnabledSources(): List<ComicSource> = sourceRegistry.getAll()

    fun getSource(sourceId: String): ComicSource? = sourceRegistry.get(sourceId)

    suspend fun resolveLoginTarget(sourceId: String): ResolvedLoginTarget? {
        val rule = sourceRuleRepository.getById(sourceId) ?: return null
        val dto = runCatching {
            ZsRuleJsonParser.parseRules(rule.rawPayloadJson).firstOrNull()
        }.getOrNull() ?: return null
        val baseUrl = dto.baseUrl.trim().takeIf { it.isNotEmpty() }
        val loginUrl = dto.loginUrl.trim().ifBlank { baseUrl.orEmpty() }
        if (loginUrl.isEmpty()) return null
        val userAgent = ZsRuleJsonParser.parseHeaders(dto.headers)
            .entries
            .firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
            ?.value
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        return ResolvedLoginTarget(
            loginUrl = loginUrl,
            baseUrl = baseUrl,
            userAgent = userAgent,
        )
    }

    suspend fun setGlobalCfAccel(enabled: Boolean) {
        customDns.setGlobalEnabled(enabled)
        preferencesRepository.update { it.copy(cfAccelGlobalEnabled = enabled) }
    }

    suspend fun setDohFallback(enabled: Boolean) {
        customDns.setDohEnabled(enabled)
        preferencesRepository.update { it.copy(dohFallbackEnabled = enabled) }
    }

    suspend fun previewImport(incoming: List<ZsComicRuleDto>, repoId: String? = null): ImportPreview {
        val existing = sourceRuleRepository.observeAll().first().associateBy { it.sourceId }
        val added = mutableListOf<ImportPreviewItem>()
        val updated = mutableListOf<ImportPreviewItem>()
        val skipped = mutableListOf<ImportPreviewItem>()

        incoming.forEach { dto ->
            val sid = "zscomic_${dto.sourceId}"
            val item = ImportPreviewItem(
                sourceId = sid,
                name = dto.sourceName.ifBlank { sid },
                baseUrl = dto.baseUrl,
                dto = dto,
            )
            val encoded = ZsRuleJsonParser.json.encodeToString(ZsRuleJsonParser.json.encodeToJsonElement(dto))
            val prev = existing[sid]
            when {
                prev == null -> added.add(item)
                prev.rawPayloadJson != encoded -> updated.add(item)
                else -> skipped.add(item)
            }
        }
        return ImportPreview(added, updated, skipped, repoId)
    }

    suspend fun commitImport(preview: ImportPreview) {
        val existing = sourceRuleRepository.observeAll().first().associateBy { it.sourceId }
        val toUpsert = (preview.added + preview.updated).map { item ->
            val prev = existing[item.sourceId]
            val encoded = ZsRuleJsonParser.json.encodeToString(ZsRuleJsonParser.json.encodeToJsonElement(item.dto))
            SourceRule(
                sourceId = item.sourceId,
                engineType = EngineType.ZSCOMIC,
                name = item.name,
                repoId = preview.repoId ?: prev?.repoId,
                group = item.dto.group,
                rawPayloadJson = encoded,
                isEnabled = prev?.isEnabled ?: true,
                cfAccelEnabled = prev?.cfAccelEnabled ?: item.dto.cfCdn,
                latencyMs = prev?.latencyMs,
            )
        }
        if (toUpsert.isNotEmpty()) {
            sourceRuleRepository.upsertAll(toUpsert)
        }
        syncFromDatabase()
    }

    suspend fun fetchRepoRules(
        repo: SourceRepo,
        key: String?,
        iv: String?,
        plaintextOnly: Boolean,
    ): SubscriptionFetchResult {
        return if (plaintextOnly) {
            val response = httpClient.execute(HttpRequest(url = repo.url))
            check(response.isSuccessful) { "HTTP ${response.statusCode}" }
            val rules = ZsRuleJsonParser.parseRules(response.body)
            SubscriptionFetchResult(repo.url, response.body, rules, emptyList())
        } else {
            fetcher.fetch(
                primaryUrl = repo.url,
                mirrorUrls = repo.mirrorUrls,
                key = key?.takeIf { it.isNotBlank() },
                iv = iv?.takeIf { it.isNotBlank() },
            )
        }
    }

    fun parseLocalRules(rawPayload: String, key: String?, iv: String?): List<ZsComicRuleDto> =
        decryptor.decryptRules(
            rawPayload = rawPayload,
            key = key?.takeIf { it.isNotBlank() },
            iv = iv?.takeIf { it.isNotBlank() },
        )

    suspend fun updateRuleJson(sourceId: String, rawJson: String) {
        val dto = ZsRuleJsonParser.parseRules(rawJson).firstOrNull()
            ?: error("规则 JSON 为空或格式不正确")
        val existing = sourceRuleRepository.getById(sourceId)
        val encoded = ZsRuleJsonParser.json.encodeToString(ZsRuleJsonParser.json.encodeToJsonElement(dto))
        sourceRuleRepository.upsertAll(
            listOf(
                SourceRule(
                    sourceId = sourceId,
                    engineType = EngineType.ZSCOMIC,
                    name = dto.sourceName.ifBlank { existing?.name ?: sourceId },
                    repoId = existing?.repoId,
                    group = dto.group,
                    rawPayloadJson = encoded,
                    isEnabled = existing?.isEnabled ?: true,
                    cfAccelEnabled = existing?.cfAccelEnabled ?: dto.cfCdn,
                    latencyMs = existing?.latencyMs,
                ),
            ),
        )
        syncFromDatabase()
    }

    suspend fun measureLatency(sourceId: String): Long? {
        val rule = sourceRuleRepository.getById(sourceId) ?: return null
        val dto = runCatching {
            ZsRuleJsonParser.parseRules(rule.rawPayloadJson).firstOrNull()
        }.getOrNull() ?: return null
        val targetUrl = dto.baseUrl.trim()
        if (targetUrl.isEmpty()) return null
        val headers = ZsRuleJsonParser.parseHeaders(dto.headers)

        val elapsed = withTimeoutOrNull(LATENCY_TIMEOUT_MS) {
            runCatching {
                measureTimeMillis {
                    httpClient.execute(
                        HttpRequest(
                            url = targetUrl,
                            method = HttpMethod.HEAD,
                            headers = headers,
                            sourceId = sourceId,
                        ),
                    )
                }
            }.getOrNull()
        }
        sourceRuleRepository.updateLatency(sourceId, elapsed)
        return elapsed
    }

    private fun parseStringOrArray(element: JsonElement?): List<String> = when (element) {
        null -> emptyList()
        is JsonArray -> element.mapNotNull { item ->
            (item as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        }
        is JsonPrimitive -> element.contentOrNull
            ?.split(',', ';', '\n')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
        else -> emptyList()
    }

    companion object {
        const val LATENCY_TIMEOUT_MS = 3_000L
    }
}
