package com.purecomic.core.ruleengine

import com.purecomic.core.domain.network.HttpResponse
import com.purecomic.core.ruleengine.zscomic.ZsComicAdapter
import com.purecomic.core.ruleengine.zscomic.dsl.CssExtractor
import com.purecomic.core.ruleengine.zscomic.dsl.DslPipeline
import com.purecomic.core.ruleengine.zscomic.dsl.JsonExtractor
import com.purecomic.core.ruleengine.zscomic.dto.ZsComicRuleDto
import com.purecomic.core.ruleengine.zscomic.dto.ZsRuleJsonParser
import kotlinx.coroutines.test.runTest
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class DslPipelineTest {

    companion object {
        @JvmStatic
        @BeforeClass
        fun setUpCrypto() {
            TestCryptoProvider.ensureBouncyCastleRegistered()
        }
    }

    private val dsl = DslPipeline()

    @Test
    fun supportsAndOrReverseChapterCombination() {
        val html = """
            <div id="chapter-items">
              <div class="comics-chapters"><a href="/c1">第1话</a></div>
              <div class="comics-chapters"><a href="/c2">第2话</a></div>
            </div>
            <div id="chapters_other_list">
              <div class="comics-chapters"><a href="/c3">第3话</a></div>
            </div>
        """.trimIndent()
        val rule = "@reverse:@css:#chapter-items > div.comics-chapters@and:@css:#chapters_other_list > div.comics-chapters@or:@css:div.comics-chapters__item"
        val doc = Jsoup.parse(html)
        val elements = dsl.extractHtmlElements(doc, rule)
        assertEquals(listOf("第3话", "第2话", "第1话"), elements.map { it.text() })

        val fallbackHtml = """
            <div class="comics-chapters__item"><a href="/f1">回退1</a></div>
            <div class="comics-chapters__item"><a href="/f2">回退2</a></div>
        """.trimIndent()
        val fallbackElements = dsl.extractHtmlElements(Jsoup.parse(fallbackHtml), rule)
        assertEquals(listOf("回退1", "回退2"), fallbackElements.map { it.text() })
    }

    @Test
    fun supportsCssToJsonChainJsonBracketNormalizationAndBareCssAttr() = runTest {
        assertEquals("$[0]", JsonExtractor.normalizePath("$.[0]"))
        assertEquals("$[0].name", JsonExtractor.normalizePath("$.[0].name"))

        val anchor = Jsoup.parse("""<a href="/comic/42" data-id="42">示例标题</a>""").selectFirst("a")!!
        assertEquals("/comic/42", CssExtractor.extractValue(anchor, "href"))
        assertEquals("42", CssExtractor.extractValue(anchor, "data-id"))

        val categoryHtml = """
            <div class="exemptComic-box" list='[{"path_word":"demo-a","name":"测试甲","cover":"https://img.example/a.jpg"},{"path_word":"demo-b","name":"测试乙","cover":"https://img.example/b.jpg"}]'></div>
        """.trimIndent()
        val mockHttp = MockHttpClient { req -> HttpResponse(req.url, 200, body = categoryHtml) }
        val rule = ZsComicRuleDto(
            sourceId = 601,
            sourceName = "链式提取测试源",
            baseUrl = "https://mock-copy.example",
            categoryList = """[{"categoryUrl":"/comics","name":"全部"}]""",
            categoryUrl = "@get:{{categoryUrl}}",
            parseCategoryList = "@css:div.exemptComic-box@list@json:$",
            parseCategoryCid = "@json:path_word",
            parseCategoryTitle = "@json:name",
            parseCategoryCover = "@json:cover",
        )
        val adapter = ZsComicAdapter(rule, mockHttp)
        val result = adapter.getCategoryComics("/comics", page = 1)
        assertEquals(2, result.items.size)
        assertEquals("demo-a", result.items[0].id)
        assertEquals("测试乙", result.items[1].title)
    }

    @Test
    fun parsesHeadersWithIntegerBooleanAndNullValues() {
        val parsed = ZsRuleJsonParser.parseHeaders("""{"Referer":"https://mock.example","Dnts":3,"Mobile":false,"Empty":null}""")
        assertEquals("https://mock.example", parsed["Referer"])
        assertEquals("3", parsed["Dnts"])
        assertEquals("false", parsed["Mobile"])
        assertFalse(parsed.containsKey("Empty"))
    }

    @Test
    fun sharesZsDataCidAcrossSearchFields() = runTest {
        val searchHtml = """
            <ul>
              <li><a href="/book/8899/">共享ID漫画</a></li>
            </ul>
        """.trimIndent()
        val mockHttp = MockHttpClient { req -> HttpResponse(req.url, 200, body = searchHtml) }
        val rule = ZsComicRuleDto(
            sourceId = 602,
            sourceName = "共享zsdata测试",
            baseUrl = "https://mock-shared.example",
            searchUrl = "@get:/search?k={{key}}",
            searchInfoList = "@css:ul > li",
            searchInfoCid = "@css:a@href<zsjs>return zscomic.splitHref(cid, 1);</zsjs>",
            searchInfoTitle = "@css:a@text",
            searchInfoCover = "@css:a@href<zsjs>return 'https://img.mock-shared.example/' + zsdata.cid + '.jpg';</zsjs>",
        )
        val adapter = ZsComicAdapter(rule, mockHttp)
        val items = adapter.search("test", 1).items
        assertEquals(1, items.size)
        assertEquals("8899", items.first().id)
        assertEquals("https://img.mock-shared.example/8899.jpg", items.first().coverUrl)
    }

    @Test
    fun injectsComicCid2AndHandlesStaticCommaSeparatedShuntList() = runTest {
        val syntheticKey = "test_key_16bytes"
        val syntheticIv = "test_iv__16bytes"
        val plainJson = """["https://cdn.mock.example/p1.webp","https://cdn.mock.example/p2.webp"]"""
        val cipher = Cipher.getInstance("AES/CBC/PKCS7Padding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(syntheticKey.toByteArray(StandardCharsets.UTF_8), "AES"),
            IvParameterSpec(syntheticIv.toByteArray(StandardCharsets.UTF_8)),
        )
        val cipherHex = cipher.doFinal(plainJson.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

        val mockHttp = MockHttpClient { req ->
            when {
                req.url.contains("/detail/") -> HttpResponse(
                    req.url,
                    200,
                    body = """{"data":{"slug":"book-slug","secret_key":"$syntheticKey","title":"注入测试"}}""",
                )
                req.url.contains("/chapters/") -> HttpResponse(
                    req.url,
                    200,
                    body = """{"data":{"list":[{"uuid":"ch-01","name":"第1话"}]}}""",
                )
                req.url.contains("/images/") -> HttpResponse(
                    req.url,
                    200,
                    body = """{"results":{"payload":"$cipherHex"}}""",
                )
                else -> HttpResponse(req.url, 404, body = "")
            }
        }

        val rule = ZsComicRuleDto(
            sourceId = 603,
            sourceName = "Comic对象注入测试",
            baseUrl = "https://mock-comic.example",
            infoUrl = "@get:/detail/{{cid}}",
            parseInfoCid1 = "@json:data.slug",
            parseInfoCid2 = "@json:data.secret_key",
            parseInfoTitle = "@json:data.title",
            chapterUrl = "@get:/chapters/{{cid}}?tag={{<zsjs>return comic.cid2.slice(0,4);</zsjs>}}",
            parseChapterList = "@json:data.list",
            parseChapterPath = "@json:uuid<zsjs>return path + '_' + comic.cid2.length;</zsjs>",
            parseChapterTitle = "@json:name",
            imageUrl = "@get:/images/{{cid}}/{{path}}",
            parseImageList = "@json:results.payload<zsjs>var b64 = zscomic.hexStringToBase64String(imglist); return zscomic.aesDecryptCBCPKCS7IV(b64, comic.cid2, '$syntheticIv');</zsjs>",
            parseImageUrl = "@json:$",
            shuntUrl = "@get:/unused/{{cid}}",
            shuntList = "https://mirror1.mock.example,https://mirror2.mock.example",
        )

        val adapter = ZsComicAdapter(rule, mockHttp)
        assertFalse("Static mirror shuntList should not trigger dynamic shunt fetching", adapter.capabilities.supportsShunt)
        assertEquals(2, adapter.availableMirrors.size)
        assertEquals("https://mirror1.mock.example", adapter.availableMirrors[0].url)

        val detail = adapter.getDetail("book-slug")
        assertEquals("book-slug", detail.id)
        assertEquals(1, detail.chapters.size)
        assertEquals("ch-01_16", detail.chapters.first().path)
        assertTrue(mockHttp.recordedRequests.any { it.url.contains("/chapters/book-slug?tag=test") })

        val images = adapter.getChapterImages(detail.id, detail.chapters.first().path)
        assertEquals(
            listOf("https://cdn.mock.example/p1.webp", "https://cdn.mock.example/p2.webp"),
            images.map { it.url },
        )
    }

    @Test
    fun parsesZaiManhuaStyleJsonDetailWithEmptyChapterUrlAndIntegerChapterIds() = runTest {
        val standardBody = "\uFEFF" + """
            {
              "errno": 0,
              "data": {
                "data": {
                  "title": "JSON详情样本A",
                  "cover": "https://img.mock.example/cover.jpg",
                  "description": "简介文本",
                  "chapters": [
                    {
                      "title": "连载",
                      "data": [
                        {"chapter_id": 145678, "chapter_title": "第1话"},
                        {"chapter_id": 145679, "chapter_title": "第2话"}
                      ]
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        val fallbackBody = """
            {
              "errno": 0,
              "data": {
                "data": {
                  "title": "JSON详情空首组样本",
                  "chapters": [
                    {"title": "单行本", "data": []},
                    {"title": "连载", "data": [{"chapter_id": 9001, "chapter_title": "第10话"}]}
                  ]
                }
              }
            }
        """.trimIndent()

        val rule = ZsComicRuleDto(
            sourceId = 604,
            sourceName = "JSON详情源MockA",
            baseUrl = "https://mock-zmh.example",
            infoUrl = "@get:/detail/{{cid}}.json",
            parseInfoTitle = "@json:$.data.data.title",
            parseInfoCover = "@json:$.data.data.cover",
            parseInfoIntro = "@json:$.data.data.description",
            chapterUrl = "",
            parseChapterList = "@json:$.data.data.chapters[0].data",
            parseChapterPath = "@json:$.chapter_id",
            parseChapterTitle = "@json:$.chapter_title",
        )

        val mockHttp1 = MockHttpClient { req -> HttpResponse(req.url, 200, body = standardBody) }
        val detail1 = ZsComicAdapter(rule, mockHttp1).getDetail("123")
        assertEquals(1, mockHttp1.recordedRequests.size)
        assertEquals("JSON详情样本A", detail1.title)
        assertEquals(listOf("145678", "145679"), detail1.chapters.map { it.path })
        assertEquals(listOf("第1话", "第2话"), detail1.chapters.map { it.title })

        val mockHttp2 = MockHttpClient { req -> HttpResponse(req.url, 200, body = fallbackBody) }
        val detail2 = ZsComicAdapter(rule, mockHttp2).getDetail("456")
        assertEquals(1, detail2.chapters.size)
        assertEquals("9001", detail2.chapters.first().path)
        assertEquals("第10话", detail2.chapters.first().title)
    }

    @Test
    fun parsesShenManhuaStyleJsonDetailWithEmptyChapterUrl() = runTest {
        val body = """
            {
              "status": 0,
              "data": {
                "comic_name": "JSON详情样本B",
                "comic_chapter": [
                  {"chapter_id": 2001, "chapter_name": "序章"},
                  {"chapter_id": 2002, "chapter_name": "第1话"}
                ]
              }
            }
        """.trimIndent()
        val mockHttp = MockHttpClient { req -> HttpResponse(req.url, 200, body = body) }
        val rule = ZsComicRuleDto(
            sourceId = 605,
            sourceName = "JSON详情源MockB",
            baseUrl = "https://mock-smh.example",
            infoUrl = "@get:/comic/{{cid}}",
            parseInfoTitle = "@json:$.data.comic_name",
            chapterUrl = "",
            parseChapterList = "@json:$.data.comic_chapter",
            parseChapterPath = "@json:$.chapter_id",
            parseChapterTitle = "@json:$.chapter_name",
        )
        val detail = ZsComicAdapter(rule, mockHttp).getDetail("88")
        assertEquals(1, mockHttp.recordedRequests.size)
        assertEquals("JSON详情样本B", detail.title)
        assertEquals(listOf("2001", "2002"), detail.chapters.map { it.path })
        assertEquals(listOf("序章", "第1话"), detail.chapters.map { it.title })
    }
}
