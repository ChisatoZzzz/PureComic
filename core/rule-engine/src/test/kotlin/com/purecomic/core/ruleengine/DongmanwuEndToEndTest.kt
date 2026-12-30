package com.purecomic.core.ruleengine

import com.purecomic.core.domain.network.HttpResponse
import com.purecomic.core.ruleengine.zscomic.ZsComicAdapter
import com.purecomic.core.ruleengine.zscomic.dto.ZsRuleJsonParser
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DongmanwuEndToEndTest {

    private val rule by lazy {
        ZsRuleJsonParser.parseRules(loadSampleRedactedJson()).first { it.sourceId == 77 }
    }

    @Test
    fun searchAndCategoryFlowWithHeaderOverrideAndStyleRegex() = runTest {
        val searchHtml = """
            <html><body>
              <ul class="book-list">
                <li>
                  <div class="book-list-cover">
                    <a href="/m12345" title="示例冒险">
                      <img class="book-list-cover-img" src="https://img.comic-a.example/c1.jpg" />
                    </a>
                  </div>
                  <span class="book-list-info-bottom-right-font">第100话</span>
                </li>
              </ul>
            </body></html>
        """.trimIndent()

        val categoryHtml = """
            <html><body>
              <ul class="mh-list">
                <li>
                  <div class="mh-item">
                    <p class="mh-cover" style="background-image: url(https://img.comic-a.example/cat1.jpg)"></p>
                    <div><h2 class="title"><a href="/m67890/">分类漫画</a></h2></div>
                    <p class="author">作者甲</p>
                    <div class="mh-item-detali"><p class="chapter">更新至12话</p></div>
                  </div>
                </li>
              </ul>
            </body></html>
        """.trimIndent()

        val mockHttp = MockHttpClient { req ->
            when {
                req.url.contains("/search?") -> HttpResponse(req.url, 200, body = searchHtml)
                req.url.contains("/manhua-list-s2-p2/") -> HttpResponse(req.url, 200, body = categoryHtml)
                else -> HttpResponse(req.url, 404)
            }
        }
        val adapter = ZsComicAdapter(rule, mockHttp)

        val searchResult = adapter.search("海贼", page = 1)
        assertEquals(1, searchResult.items.size)
        val item = searchResult.items.first()
        assertEquals("m12345", item.id)
        assertEquals("示例冒险", item.title)
        assertEquals("https://img.comic-a.example/c1.jpg", item.coverUrl)
        assertEquals("第100话", item.latestUpdate)
        assertEquals(
            "https://m.comic-a.example/search?title=%E6%B5%B7%E8%B4%BC&language=1&page=1",
            mockHttp.recordedRequests[0].url,
        )
        assertEquals("https://m.comic-a.example", mockHttp.recordedRequests[0].headers["Referer"])

        val categories = adapter.getCategories()
        val catResult = adapter.getCategoryComics(categories.first().url, page = 2)
        assertEquals(1, catResult.items.size)
        assertEquals("m67890", catResult.items.first().id)
        assertEquals("分类漫画", catResult.items.first().title)
        assertEquals("https://img.comic-a.example/cat1.jpg", catResult.items.first().coverUrl)
        assertEquals("作者甲", catResult.items.first().author)
        assertEquals("更新至12话", catResult.items.first().latestUpdate)
        // Local @header: must override rule-level Referer header.
        assertEquals("https://www.comic-a.example", mockHttp.recordedRequests[1].headers["Referer"])
    }

    @Test
    fun detailChapterReverseFallbackAndEvalDecryptImages() = runTest {
        val detailPrimaryHtml = """
            <html><body>
              <p class="detail-main-info-title">示例作品A</p>
              <div class="detail-main-cover"><img src="https://img.comic-a.example/detail.jpg" /></div>
              <p class="detail-desc">精彩简介</p>
              <p class="detail-main-info-author"><a>作者A</a></p>
              <span class="detail-list-title-1">连载中</span>
              <span class="detail-list-title-3">2026-12-20</span>
              <ul class="detail-list-2">
                <li><a href="/ch-2/">第2话</a></li>
                <li><a href="/ch-1/">第1话</a></li>
              </ul>
            </body></html>
        """.trimIndent()

        val detailFallbackHtml = """
            <html><body>
              <p class="detail-main-info-title">回退作品</p>
              <ul class="detail-list-1">
                <li><a href="/fb-2/">回退第2话</a></li>
                <li><a href="/fb-1/">回退第1话</a></li>
              </ul>
            </body></html>
        """.trimIndent()

        // Authentic Dean Edwards packed eval(...) defining `var newImgs = [...]`.
        val packedJs = "eval(function(p,a,c,k,e,d){e=function(c){return c};" +
            "if(!''.replace(/^/,String)){while(c--){d[c]=k[c]||c}k=[function(e){return d[e]}];" +
            "e=function(){return'\\\\w+'};c=1};while(c--){if(k[c]){" +
            "p=p.replace(new RegExp('\\\\b'+e(c)+'\\\\b','g'),k[c])}}return p}" +
            "('0 1=[\\'2://3.4-5.6/7/8.9\\',\\'2://3.4-5.6/7/10.9\\'];',11,11," +
            "'var|newImgs|https|img|comic|a|example|ch1|001|jpg|002'.split('|'),0,{}))"
        val chapterHtml = "<html><head><script>$packedJs</script></head><body></body></html>"

        val mockHttp = MockHttpClient { req ->
            when (req.url) {
                "https://m.comic-a.example/m12345" -> HttpResponse(req.url, 200, body = detailPrimaryHtml)
                "https://m.comic-a.example/m99999" -> HttpResponse(req.url, 200, body = detailFallbackHtml)
                "https://m.comic-a.example/ch-1" -> HttpResponse(req.url, 200, body = chapterHtml)
                else -> HttpResponse(req.url, 404)
            }
        }
        val adapter = ZsComicAdapter(rule, mockHttp)

        val detail = adapter.getDetail("m12345")
        assertEquals("示例作品A", detail.title)
        assertEquals("作者A", detail.author)
        assertEquals("连载中", detail.status)
        assertEquals(2, detail.chapters.size)
        // @reverse: puts 第1话 before 第2话.
        assertEquals("ch-1", detail.chapters[0].path)
        assertEquals("第1话", detail.chapters[0].title)
        assertEquals("ch-2", detail.chapters[1].path)

        val fallbackDetail = adapter.getDetail("m99999")
        assertEquals(2, fallbackDetail.chapters.size)
        assertEquals("fb-1", fallbackDetail.chapters[0].path)
        assertEquals("回退第1话", fallbackDetail.chapters[0].title)

        val images = adapter.getChapterImages("m12345", "ch-1")
        assertEquals(2, images.size)
        assertEquals("https://img.comic-a.example/ch1/001.jpg", images[0].url)
        assertEquals("https://img.comic-a.example/ch1/002.jpg", images[1].url)
        assertTrue(images.all { it.headers["Referer"] == "https://m.comic-a.example" })
    }

    @Test
    fun evalDecryptHandlesDirtySameLineTrailingScriptAndMultilineParens() = runTest {
        val packedJs = "eval(function(p,a,c,k,e,d){e=function(c){return c};" +
            "if(!''.replace(/^/,String)){while(c--){d[c]=k[c]||c}k=[function(e){return d[e]}];" +
            "e=function(){return'\\\\w+'};c=1};while(c--){if(k[c]){" +
            "p=p.replace(new RegExp('\\\\b'+e(c)+'\\\\b','g'),k[c])}}return p}" +
            "('0 1=[\\'2://3.4-5.6/7/8.9\\',\\'2://3.4-5.6/7/10.9\\'];',11,11," +
            "'var|newImgs|https|img|comic|a|example|ch9|001|jpg|002'.split('|'),0,{}))"
        val dirtyHtml = """
            <html><head>
            <script>$packedJs</script><script>var a="foo)";</script>
            <script>console.log("another)");</script>
            </head><body></body></html>
        """.trimIndent()

        val mockHttp = MockHttpClient { req -> HttpResponse(req.url, 200, body = dirtyHtml) }
        val adapter = ZsComicAdapter(rule, mockHttp)
        val images = adapter.getChapterImages("m12345", "ch-9")
        assertEquals(2, images.size)
        assertEquals("https://img.comic-a.example/ch9/001.jpg", images[0].url)
        assertEquals("https://img.comic-a.example/ch9/002.jpg", images[1].url)
    }
}
