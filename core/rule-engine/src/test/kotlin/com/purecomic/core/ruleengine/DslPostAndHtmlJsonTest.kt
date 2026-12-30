package com.purecomic.core.ruleengine

import com.purecomic.core.domain.network.DomainHttpClient
import com.purecomic.core.domain.network.HttpMethod
import com.purecomic.core.domain.network.HttpRequest
import com.purecomic.core.domain.network.HttpResponse
import com.purecomic.core.ruleengine.zscomic.ZsComicAdapter
import com.purecomic.core.ruleengine.zscomic.dsl.DslPipeline
import com.purecomic.core.ruleengine.zscomic.dsl.UrlTemplateEvaluator
import com.purecomic.core.ruleengine.zscomic.dto.ZsComicRuleDto
import kotlinx.coroutines.runBlocking
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DslPostAndHtmlJsonTest {

    private val evaluator = UrlTemplateEvaluator()
    private val dsl = DslPipeline()

    @Test
    fun postWithFormBodyStripsBodyFromUrlEncodesSpacesAndSetsFormContentType() {
        val req = evaluator.evaluate(
            ruleExpression = "@post:/pager.ashx?d={{<zsjs>return 'Mon Dec 21';</zsjs>}}@body:t=3&pageindex={{page}}&title={{key}}",
            baseUrl = "https://comic-mock.example",
            variables = mapOf("page" to "2", "key" to "海贼 王"),
        )
        assertEquals(HttpMethod.POST, req.method)
        assertEquals("https://comic-mock.example/pager.ashx?d=Mon%20Dec%2021", req.url)
        assertEquals("t=3&pageindex=2&title=%E6%B5%B7%E8%B4%BC%20%E7%8E%8B", req.body)
        assertEquals("application/x-www-form-urlencoded; charset=utf-8", req.contentType)
    }

    @Test
    fun postWithJsonBodyEscapesQueryAndInfersJsonContentType() {
        val req = evaluator.evaluate(
            ruleExpression = """@post:/api/search@body:{"keyword":"{{key}}","page":{{page}}}""",
            baseUrl = "https://comic-mock.example",
            variables = mapOf("page" to "1", "key" to """a"b\c"""),
        )
        assertEquals(HttpMethod.POST, req.method)
        assertEquals("https://comic-mock.example/api/search", req.url)
        assertEquals("""{"keyword":"a\"b\\c","page":1}""", req.body)
        assertEquals("application/json; charset=utf-8", req.contentType)
    }

    @Test
    fun orBranchesInheritCssAndJsonModeWhenPrefixOmitted() {
        val html = Jsoup.parse("""<div><img class="page" data-src="" src="https://img.example/1.jpg" /></div>""")
        val elements = dsl.extractHtmlElements(html, "@css:img[x-ref]@or:img.page")
        assertEquals(1, elements.size)
        val src = dsl.extractHtmlField(elements.first(), "@css:img@data-src@or:img@src", "imgurl")
        assertEquals("https://img.example/1.jpg", src)

        val json = """{"cover":"https://img.example/cover.jpg"}"""
        assertEquals(
            "https://img.example/cover.jpg",
            dsl.extractJsonField(json, "@json:$.image@or:$.cover", "cover"),
        )
    }

    @Test
    fun htmlResponseExecutesJsonZsjsChapterListAndDetailMetaFallback() = runBlocking {
        val htmlDetail = """
            <html>
              <head>
                <meta property="og:title" content="MockTitle - SITE" />
              </head>
              <body>
                <script>
                  const state = { chapters: [{"id":"101","title":"第1话"},{"id":"102","title":"第2话"}] };
                </script>
              </body>
            </html>
        """.trimIndent()
        val adapter = ZsComicAdapter(
            rule = ZsComicRuleDto(
                sourceId = 9001,
                sourceName = "MockHtmlJson",
                baseUrl = "https://mock-site.example",
                infoUrl = "@get:/cn/comics/{{cid}}",
                parseInfoTitle = """@css:h1@text<zsjs>var t=String(zsdata.title||"").trim();if(t)return t;var m=String(zshtml||"").match(/og:title"\s+content="([^"]+)"/i);return m?m[1].replace(/\s*-\s*SITE$/,""):"";</zsjs>""",
                parseChapterList = """@json:$<zsjs>var m=String(zshtml||"").match(/chapters\s*:\s*(\[[\s\S]*?\])/);return m?m[1]:"[]";</zsjs>""",
                parseChapterPath = "@json:$.id",
                parseChapterTitle = "@json:$.title",
            ),
            httpClient = object : DomainHttpClient {
                override suspend fun execute(request: HttpRequest): HttpResponse =
                    HttpResponse(request.url, 200, body = htmlDetail)
            },
        )
        val detail = adapter.getDetail("42")
        assertEquals("MockTitle", detail.title)
        assertEquals(2, detail.chapters.size)
        assertEquals("101", detail.chapters[0].path)
        assertEquals("第2话", detail.chapters[1].title)
    }

    @Test
    fun reversePreservedOnJsonListScriptAndJsonShorthandWithoutDollarWorks() {
        val jsonBody = """{"items":["a","b","c"]}"""
        val reversed = dsl.extractJsonList(
            jsonText = jsonBody,
            rule = """@reverse:@json:$<zsjs>return JSON.stringify(JSON.parse(zshtml).items);</zsjs>""",
        )
        assertEquals(listOf("c", "b", "a"), reversed)

        val images = dsl.extractImageList(
            responseBody = """<script>var pics=["https://img.example/1.png","https://img.example/2.png"];</script>""",
            parseImageListRule = """@json:<zsjs>var m=zscomic.match("var pics=(\\[.*?\\]);",zshtml,1);return m;</zsjs>""",
            parseImageUrlRule = "@json:$",
        )
        assertEquals(listOf("https://img.example/1.png", "https://img.example/2.png"), images)
        assertTrue(dsl.usesJsonPipeline("""@json:<zsjs>return "[]";</zsjs>"""))
    }

    @Test
    fun singleLeadingSlashTemplateCollapsesDoubleSlashFromVariable() {
        val req = evaluator.evaluate(
            ruleExpression = "@get:/{{path}}",
            baseUrl = "https://comic-mock.example",
            variables = mapOf("path" to "/thread_comic/123/456"),
        )
        assertEquals("https://comic-mock.example/thread_comic/123/456", req.url)

        val protoRelative = evaluator.evaluate(
            ruleExpression = "@get://cdn-mock.example/image/1.jpg",
            baseUrl = "https://comic-mock.example",
        )
        assertEquals("https://cdn-mock.example/image/1.jpg", protoRelative.url)
    }

    @Test
    fun parseInfoCid1AndCid2DoNotOverwriteOriginalComicId() = runBlocking {
        val requestedUrls = mutableListOf<String>()
        val adapter = ZsComicAdapter(
            rule = ZsComicRuleDto(
                sourceId = 9002,
                sourceName = "MockCid2Key",
                baseUrl = "https://mock-copy.example",
                infoUrl = "@get:/comic/{{cid}}",
                parseInfoCid2 = """@css:h1@text<zsjs>return "secret_aes_key";</zsjs>""",
                parseInfoTitle = "@css:h1@text",
                chapterUrl = "@get:/comicdetail/{{cid}}/chapters",
                parseChapterList = "@json:$.items",
                parseChapterPath = "@json:$.id",
                parseChapterTitle = "@json:$.title",
            ),
            httpClient = object : DomainHttpClient {
                override suspend fun execute(request: HttpRequest): HttpResponse {
                    requestedUrls.add(request.url)
                    return if (request.url.endsWith("/chapters")) {
                        HttpResponse(request.url, 200, body = """{"items":[{"id":"ch1","title":"第1话"}]}""")
                    } else {
                        HttpResponse(request.url, 200, body = "<html><body><h1>Demo</h1></body></html>")
                    }
                }
            },
        )
        val detail = adapter.getDetail("one-piece")
        assertEquals("one-piece", detail.id)
        assertEquals(1, detail.chapters.size)
        assertEquals("https://mock-copy.example/comicdetail/one-piece/chapters", requestedUrls[1])
    }

    @Test
    fun parseImageListScriptReceivesTopLevelCidAndPathVariables() = runBlocking {
        val adapter = ZsComicAdapter(
            rule = ZsComicRuleDto(
                sourceId = 9003,
                sourceName = "MockImgVars",
                baseUrl = "https://mock-img.example",
                imageUrl = "@get:/comic/{{cid}}/chapter/{{path}}",
                parseImageList = """@json:$<zsjs>return JSON.stringify(["https://cdn.example/"+cid+"/"+path+"/1.jpg"]);</zsjs>""",
                parseImageUrl = "@json:$",
            ),
            httpClient = object : DomainHttpClient {
                override suspend fun execute(request: HttpRequest): HttpResponse =
                    HttpResponse(request.url, 200, body = "<html><body>ok</body></html>")
            },
        )
        val images = adapter.getChapterImages("demo-comic", "ch-01")
        assertEquals(1, images.size)
        assertEquals("https://cdn.example/demo-comic/ch-01/1.jpg", images.first().url)
    }
}
