package com.purecomic.core.ruleengine.zscomic

import com.purecomic.core.domain.error.NetworkException
import com.purecomic.core.domain.model.CategoryTab
import com.purecomic.core.domain.model.Chapter
import com.purecomic.core.domain.model.ComicDetail
import com.purecomic.core.domain.model.ComicSource
import com.purecomic.core.domain.model.ComicSummary
import com.purecomic.core.domain.model.EngineType
import com.purecomic.core.domain.model.PageImage
import com.purecomic.core.domain.model.PagedResult
import com.purecomic.core.domain.model.ShuntRoute
import com.purecomic.core.domain.model.SourceCapabilities
import com.purecomic.core.domain.network.DomainHttpClient
import com.purecomic.core.domain.network.HttpResponse
import com.purecomic.core.ruleengine.diagnostics.ChapterDiagnosticSummarizer
import com.purecomic.core.ruleengine.diagnostics.RequestTrace
import com.purecomic.core.ruleengine.diagnostics.TraceableComicSource
import com.purecomic.core.ruleengine.zscomic.dsl.DslPipeline
import com.purecomic.core.ruleengine.zscomic.dsl.JsonExtractor
import com.purecomic.core.ruleengine.zscomic.dsl.UrlTemplateEvaluator
import com.purecomic.core.ruleengine.zscomic.dto.ZsComicRuleDto
import com.purecomic.core.ruleengine.zscomic.dto.ZsRuleJsonParser
import com.purecomic.core.ruleengine.zscomic.sandbox.RhinoSandbox
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.util.concurrent.ConcurrentHashMap

class ZsComicAdapter(
    val rule: ZsComicRuleDto,
    private val httpClient: DomainHttpClient,
    sandbox: RhinoSandbox = RhinoSandbox(),
) : ComicSource, TraceableComicSource {

    @Volatile
    override var lastRequestTrace: RequestTrace? = null
        private set

    @Volatile
    override var lastChapterDiagnostic: String? = null
        private set

    override fun clearLastRequestTrace() {
        lastRequestTrace = null
        lastChapterDiagnostic = null
    }

    private val urlEvaluator = UrlTemplateEvaluator(sandbox)
    private val dsl = DslPipeline(sandbox)
    private val ruleHeaders: Map<String, String> = ZsRuleJsonParser.parseHeaders(rule.headers)
    private val cachedCategories: List<CategoryTab> = ZsRuleJsonParser.parseCategoryList(rule.categoryList)
    private val comicMetaCache = ConcurrentHashMap<String, Map<String, String>>()

    /** Static comma-separated mirror URLs parsed when `shuntList` holds domain mirrors instead of selectors. */
    val availableMirrors: List<ShuntRoute> = parseStaticMirrorShunts(rule.shuntList)
    private val hasDynamicShunt: Boolean =
        rule.shuntUrl.isNotBlank() && rule.shuntList.isNotBlank() && availableMirrors.isEmpty()

    override val id: String = "zscomic_${rule.sourceId}"
    override val name: String = rule.sourceName.ifBlank { "自定义图源 #${rule.sourceId}" }
    override val engineType: EngineType = EngineType.ZSCOMIC
    override val capabilities: SourceCapabilities = SourceCapabilities(
        supportsCategories = cachedCategories.isNotEmpty(),
        supportsShunt = hasDynamicShunt,
        supportsLogin = rule.loginUrl.isNotBlank(),
        supportsLazyImage = rule.lazyUrl.isNotBlank() && rule.parseLazy.isNotBlank(),
    )

    override suspend fun getCategories(): List<CategoryTab> = cachedCategories

    override suspend fun getCategoryComics(categoryUrl: String, page: Int): PagedResult<ComicSummary> {
        val template = rule.categoryUrl.ifBlank { "@get:{{categoryUrl}}" }
        val response = fetch(
            template,
            mapOf("categoryUrl" to categoryUrl, "page" to page.toString()),
        )
        val items = parseComicList(
            body = response.body,
            listRule = rule.parseCategoryList,
            cidRule = rule.parseCategoryCid,
            titleRule = rule.parseCategoryTitle,
            coverRule = rule.parseCategoryCover,
            authorRule = rule.parseCategoryAuthor,
            updateRule = rule.parseCategoryUpdate,
        )
        return PagedResult(items = items, page = page, hasNextPage = items.isNotEmpty())
    }

    override suspend fun search(query: String, page: Int): PagedResult<ComicSummary> {
        if (rule.searchUrl.isBlank()) return PagedResult(emptyList(), page, false)
        val response = fetch(
            rule.searchUrl,
            mapOf("key" to query, "page" to page.toString()),
        )
        val items = parseComicList(
            body = response.body,
            listRule = rule.searchInfoList,
            cidRule = rule.searchInfoCid,
            titleRule = rule.searchInfoTitle,
            coverRule = rule.searchInfoCover,
            authorRule = rule.searchInfoAuthor,
            updateRule = rule.searchInfoUpdate,
        )
        return PagedResult(items = items, page = page, hasNextPage = items.isNotEmpty())
    }

    override suspend fun getDetail(comicId: String): ComicDetail {
        val response = fetch(rule.infoUrl, mapOf("cid" to comicId))
        val isJson = JsonExtractor.looksLikeJson(response.body)
        val doc = if (isJson) null else Jsoup.parse(response.body, response.url)
        val detailZsData = LinkedHashMap<String, Any?>().apply {
            put("cid", comicId)
            put("zshtml", response.body)
        }

        fun field(expr: String, fieldName: String): String {
            if (expr.isBlank()) return ""
            return if (isJson || dsl.usesJsonPipeline(expr)) {
                dsl.extractJsonField(response.body, expr, fieldName, detailZsData)
            } else {
                dsl.extractHtmlField(doc!!, expr, fieldName, detailZsData)
            }
        }

        // Evaluate strictly in order so later fields can read earlier values from zsdata.
        // Preserve original comicId as `cid` because ZSComic rules reuse cid1/cid2 for
        // auxiliary metadata (AES keys, internal mid, or tokens) rather than replacing the ID.
        val cid1 = field(rule.parseInfoCid1, "cid1").also { detailZsData["cid1"] = it }
        val cid2 = field(rule.parseInfoCid2, "cid2").also { detailZsData["cid2"] = it }
        val resolvedCid = comicId
        detailZsData["cid"] = resolvedCid

        val title = field(rule.parseInfoTitle, "title").also { detailZsData["title"] = it }
        val cover = field(rule.parseInfoCover, "cover").also { detailZsData["cover"] = it }
        val author = field(rule.parseInfoAuthor, "author").also { detailZsData["author"] = it }
        val updatedAt = field(rule.parseInfoUpdate, "update").also { detailZsData["update"] = it }
        val status = field(rule.parseInfoStatus, "status").also { detailZsData["status"] = it }
        val intro = field(rule.parseInfoIntro, "intro").also { detailZsData["intro"] = it }

        val comicObj = mapOf(
            "cid" to resolvedCid,
            "cid1" to cid1,
            "cid2" to cid2,
            "title" to title,
        )
        comicMetaCache[comicId] = comicObj
        comicMetaCache[resolvedCid] = comicObj
        val comicVars = mapOf<String, Any?>(
            "comic" to comicObj,
            "cid" to resolvedCid,
            "cid1" to cid1,
            "cid2" to cid2,
            "title" to title,
        )

        val chapterBody = if (rule.chapterUrl.isNotBlank()) {
            fetch(
                template = rule.chapterUrl,
                variables = mapOf("cid" to resolvedCid, "cid1" to cid1, "cid2" to cid2),
                extraScriptVars = comicVars + mapOf("zshtml" to response.body),
            ).body
        } else {
            response.body
        }

        var chapters = parseChapters(chapterBody, comicVars)
        val shunts = if (capabilities.supportsShunt) parseShunts(resolvedCid, comicVars) else emptyList()
        if (chapters.isEmpty() && shunts.isNotEmpty()) {
            chapters = getShuntChapters(resolvedCid, shunts.first().url)
        }
        lastChapterDiagnostic = if (chapters.isEmpty()) {
            ChapterDiagnosticSummarizer.summarizeEmptyChapters(
                chapterUrlRule = rule.chapterUrl,
                chapterListRule = rule.parseChapterList.ifBlank { rule.parseChapterList1 },
                body = chapterBody,
            )
        } else {
            null
        }

        return ComicDetail(
            id = resolvedCid,
            sourceId = id,
            title = title,
            coverUrl = resolveMediaUrl(cover),
            author = author,
            intro = intro,
            status = status,
            updatedAt = updatedAt,
            chapters = chapters,
            shunts = shunts,
        )
    }

    override suspend fun getShuntChapters(comicId: String, shuntUrl: String): List<Chapter> {
        if (shuntUrl.isBlank()) return emptyList()
        val comicObj = comicMetaCache[comicId] ?: emptyComicObj(comicId)
        val comicVars = mapOf<String, Any?>("comic" to comicObj)
        return runCatching {
            val chaptersResp = fetch(
                template = shuntUrl,
                variables = mapOf(
                    "cid" to comicId,
                    "cid1" to comicObj["cid1"].orEmpty(),
                    "cid2" to comicObj["cid2"].orEmpty(),
                ),
                extraScriptVars = comicVars,
            )
            parseChapters(chaptersResp.body, comicVars)
        }.getOrDefault(emptyList())
    }

    override suspend fun getChapterImages(comicId: String, chapterPath: String): List<PageImage> {
        val comicObj = comicMetaCache[comicId] ?: emptyComicObj(comicId)
        val comicVars = mapOf<String, Any?>(
            "comic" to comicObj,
            "cid" to comicId,
            "cid1" to comicObj["cid1"].orEmpty(),
            "cid2" to comicObj["cid2"].orEmpty(),
            "title" to comicObj["title"].orEmpty(),
            "path" to chapterPath,
        )
        val response = fetch(
            template = rule.imageUrl,
            variables = mapOf(
                "cid" to comicId,
                "path" to chapterPath,
                "cid1" to comicObj["cid1"].orEmpty(),
                "cid2" to comicObj["cid2"].orEmpty(),
            ),
            extraScriptVars = comicVars,
        )
        val rawUrls = dsl.extractImageList(response.body, rule.parseImageList, rule.parseImageUrl, comicVars)
            .ifEmpty {
                if (rule.parseImageList1.isNotBlank()) {
                    dsl.extractImageList(response.body, rule.parseImageList1, rule.parseImageUrl, comicVars)
                } else {
                    emptyList()
                }
            }

        val headers = getImageHeaders(rawUrls.firstOrNull().orEmpty())
        val isLazy = capabilities.supportsLazyImage
        return rawUrls.mapIndexed { index, rawUrl ->
            PageImage(
                index = index,
                url = resolveMediaUrl(rawUrl),
                isLazy = isLazy,
                headers = headers,
            )
        }
    }

    override suspend fun resolveLazyImage(lazyUrl: String): String {
        if (!capabilities.supportsLazyImage || lazyUrl.isBlank()) return lazyUrl
        val response = fetch(rule.lazyUrl, mapOf("path" to lazyUrl, "url" to lazyUrl))
        val lazyVars = mapOf<String, Any?>("imgurl" to lazyUrl, "zshtml" to response.body)
        val extracted = if (dsl.usesJsonPipeline(rule.parseLazy) || JsonExtractor.looksLikeJson(response.body)) {
            dsl.extractJsonField(response.body, rule.parseLazy, "url", lazyVars)
        } else {
            val doc = Jsoup.parse(response.body, response.url)
            dsl.extractHtmlField(doc, rule.parseLazy, "url", lazyVars)
        }
        return resolveMediaUrl(extracted.ifBlank { lazyUrl })
    }

    override suspend fun getImageHeaders(imageUrl: String): Map<String, String> = ruleHeaders

    private suspend fun fetch(
        template: String,
        variables: Map<String, String>,
        extraScriptVars: Map<String, Any?> = emptyMap(),
    ): HttpResponse {
        val request = urlEvaluator.evaluate(
            ruleExpression = template,
            baseUrl = rule.baseUrl,
            ruleHeaders = ruleHeaders,
            variables = variables,
            extraScriptVars = extraScriptVars,
        ).copy(sourceId = id)
        lastRequestTrace = RequestTrace(url = request.url)
        val response = try {
            httpClient.execute(request)
        } catch (e: Exception) {
            val status = (e as? NetworkException)?.statusCode
            val executedUrl = (e as? NetworkException)?.url?.ifBlank { request.url } ?: request.url
            lastRequestTrace = RequestTrace(
                url = executedUrl,
                statusCode = status,
                bodyPreview = "",
            )
            throw e
        }
        lastRequestTrace = RequestTrace(
            url = response.url.ifBlank { request.url },
            statusCode = response.statusCode,
            bodyPreview = response.body.take(240),
        )
        if (!response.isSuccessful) {
            throw NetworkException(
                url = response.url.ifBlank { request.url },
                statusCode = response.statusCode,
                message = "Source $id request failed with HTTP ${response.statusCode}",
            )
        }
        return response
    }

    private fun parseComicList(
        body: String,
        listRule: String,
        cidRule: String,
        titleRule: String,
        coverRule: String,
        authorRule: String,
        updateRule: String,
    ): List<ComicSummary> {
        if (listRule.isBlank()) return emptyList()
        if (dsl.hasCssJsonBranch(listRule)) {
            val doc = Jsoup.parse(body, rule.baseUrl)
            val jsonItems = dsl.extractCssJsonList(doc, listRule)
            if (jsonItems.isNotEmpty()) {
                return jsonItems.mapNotNull { itemJson ->
                    parseJsonSummary(itemJson, cidRule, titleRule, coverRule, authorRule, updateRule)
                }
            }
        }
        val useJson = dsl.usesJsonPipeline(listRule) ||
            (!listRule.trimStart().startsWith("@css:", ignoreCase = true) && JsonExtractor.looksLikeJson(body))
        return if (useJson) {
            dsl.extractJsonList(body, listRule, mapOf("zshtml" to body)).mapNotNull { itemJson ->
                parseJsonSummary(itemJson, cidRule, titleRule, coverRule, authorRule, updateRule)
            }
        } else {
            val doc = Jsoup.parse(body, rule.baseUrl)
            dsl.extractHtmlElements(doc, listRule).mapNotNull { element ->
                parseHtmlSummary(element, cidRule, titleRule, coverRule, authorRule, updateRule)
            }
        }
    }

    private fun parseJsonSummary(
        itemJson: String,
        cidRule: String,
        titleRule: String,
        coverRule: String,
        authorRule: String,
        updateRule: String,
    ): ComicSummary? {
        val zsData = LinkedHashMap<String, Any?>()
        val cid = dsl.extractJsonField(itemJson, cidRule, "cid", zsData).also { zsData["cid"] = it }
        val title = dsl.extractJsonField(itemJson, titleRule, "title", zsData).also { zsData["title"] = it }
        if (cid.isBlank() && title.isBlank()) return null
        val cover = dsl.extractJsonField(itemJson, coverRule, "cover", zsData).also { zsData["cover"] = it }
        val author = dsl.extractJsonField(itemJson, authorRule, "author", zsData).also { zsData["author"] = it }
        val update = dsl.extractJsonField(itemJson, updateRule, "update", zsData).also { zsData["update"] = it }
        return ComicSummary(
            id = cid,
            sourceId = id,
            title = title,
            coverUrl = resolveMediaUrl(cover),
            author = author,
            latestUpdate = update,
        )
    }

    private fun parseHtmlSummary(
        element: Element,
        cidRule: String,
        titleRule: String,
        coverRule: String,
        authorRule: String,
        updateRule: String,
    ): ComicSummary? {
        val zsData = LinkedHashMap<String, Any?>()
        val cid = dsl.extractHtmlField(element, cidRule, "cid", zsData).also { zsData["cid"] = it }
        val title = dsl.extractHtmlField(element, titleRule, "title", zsData).also { zsData["title"] = it }
        if (cid.isBlank() && title.isBlank()) return null
        val cover = dsl.extractHtmlField(element, coverRule, "cover", zsData).also { zsData["cover"] = it }
        val author = dsl.extractHtmlField(element, authorRule, "author", zsData).also { zsData["author"] = it }
        val update = dsl.extractHtmlField(element, updateRule, "update", zsData).also { zsData["update"] = it }
        return ComicSummary(
            id = cid,
            sourceId = id,
            title = title,
            coverUrl = resolveMediaUrl(cover),
            author = author,
            latestUpdate = update,
        )
    }

    private fun parseChapters(body: String, extraVars: Map<String, Any?>): List<Chapter> {
        val listRules = listOf(rule.parseChapterList, rule.parseChapterList1).filter { it.isNotBlank() }
        for (listRule in listRules) {
            val parsed = parseChaptersWithRule(body, listRule, extraVars)
            if (parsed.isNotEmpty()) return parsed
        }
        return emptyList()
    }

    private fun parseChaptersWithRule(
        body: String,
        listRule: String,
        extraVars: Map<String, Any?>,
    ): List<Chapter> {
        if (dsl.hasCssJsonBranch(listRule)) {
            val doc = Jsoup.parse(body, rule.baseUrl)
            val jsonItems = dsl.extractCssJsonList(doc, listRule)
            if (jsonItems.isNotEmpty()) {
                return jsonItems.mapIndexedNotNull { index, itemJson ->
                    val path = dsl.extractJsonField(itemJson, rule.parseChapterPath, "path", extraVars)
                    val title = dsl.extractJsonField(itemJson, rule.parseChapterTitle, "title", extraVars)
                    if (path.isBlank()) null else Chapter(id = path, title = title, path = path, orderIndex = index)
                }
            }
        }
        val useJson = dsl.usesJsonPipeline(listRule) ||
            (!listRule.trimStart().startsWith("@css:", ignoreCase = true) && JsonExtractor.looksLikeJson(body))
        val varsWithHtml = if (extraVars.containsKey("zshtml")) extraVars else extraVars + ("zshtml" to body)
        return if (useJson) {
            dsl.extractJsonList(body, listRule, varsWithHtml).mapIndexedNotNull { index, itemJson ->
                val path = dsl.extractJsonField(itemJson, rule.parseChapterPath, "path", varsWithHtml)
                val title = dsl.extractJsonField(itemJson, rule.parseChapterTitle, "title", varsWithHtml)
                if (path.isBlank()) null else Chapter(id = path, title = title, path = path, orderIndex = index)
            }
        } else {
            val doc = Jsoup.parse(body, rule.baseUrl)
            dsl.extractHtmlElements(doc, listRule).mapIndexedNotNull { index, el ->
                val path = dsl.extractHtmlField(el, rule.parseChapterPath, "path", varsWithHtml)
                val title = dsl.extractHtmlField(el, rule.parseChapterTitle, "title", varsWithHtml)
                if (path.isBlank()) null else Chapter(id = path, title = title, path = path, orderIndex = index)
            }
        }
    }

    private suspend fun parseShunts(cid: String, extraVars: Map<String, Any?>): List<ShuntRoute> =
        runCatching {
            val shuntResp = fetch(rule.shuntUrl, mapOf("cid" to cid), extraScriptVars = extraVars)
            val doc = Jsoup.parse(shuntResp.body, shuntResp.url)
            dsl.extractHtmlElements(doc, rule.shuntList).mapIndexedNotNull { idx, routeEl ->
                val path = if (rule.shuntInfo.isNotBlank()) {
                    dsl.extractHtmlField(routeEl, rule.shuntInfo, "shunt", extraVars)
                } else {
                    routeEl.attr("href")
                }
                if (path.isBlank()) return@mapIndexedNotNull null
                val name = routeEl.text().trim().ifBlank { "线路 ${idx + 1}" }
                ShuntRoute(name = name, url = resolveMediaUrl(path))
            }
        }.getOrDefault(emptyList())

    private fun parseStaticMirrorShunts(rawShuntList: String): List<ShuntRoute> {
        val trimmed = rawShuntList.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("@")) return emptyList()
        if (!trimmed.contains("http://", ignoreCase = true) && !trimmed.contains("https://", ignoreCase = true)) {
            return emptyList()
        }
        return trimmed.split(',')
            .map { it.trim() }
            .filter { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
            .mapIndexed { idx, url -> ShuntRoute(name = "备用线路 ${idx + 1}", url = url) }
    }

    private fun emptyComicObj(comicId: String): Map<String, String> = mapOf(
        "cid" to comicId,
        "cid1" to "",
        "cid2" to "",
        "title" to "",
    )

    private fun resolveMediaUrl(rawUrl: String): String =
        if (rawUrl.isBlank()) "" else urlEvaluator.resolveUrl(rule.baseUrl, rawUrl)
}