package com.purecomic.core.ruleengine

import com.purecomic.core.domain.network.HttpResponse
import com.purecomic.core.ruleengine.zscomic.ZsComicAdapter
import com.purecomic.core.ruleengine.zscomic.dsl.UrlTemplateEvaluator
import com.purecomic.core.ruleengine.zscomic.dto.ZsComicRuleDto
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class UrlTemplateEvaluatorTest {

    private val evaluator = UrlTemplateEvaluator()

    @Test
    fun expandsNestedPageVariableInsideCategoryUrl() {
        val req = evaluator.evaluate(
            ruleExpression = "@get:https://www.comic-a.example{{categoryUrl}}@header:{\"Referer\":\"https://www.comic-a.example\"}",
            baseUrl = "https://m.comic-a.example",
            ruleHeaders = mapOf("Referer" to "https://m.comic-a.example"),
            variables = mapOf(
                "categoryUrl" to "/manhua-list-s2-p{{page}}/",
                "page" to "1",
            ),
        )
        assertEquals("https://www.comic-a.example/manhua-list-s2-p1/", req.url)
        assertFalse(req.url.contains("{{page}}"))
        assertEquals("https://www.comic-a.example", req.headers["Referer"])
    }

    @Test
    fun expandsMultiPassNestedInlineJsWithNumericPage() {
        val req = evaluator.evaluate(
            ruleExpression = "@get:https://www.example.com{{categoryUrl}}",
            baseUrl = "https://www.example.com",
            variables = mapOf(
                "categoryUrl" to "/list?p={{<zsjs>return page + 1;</zsjs>}}",
                "page" to "1",
            ),
        )
        assertEquals("https://www.example.com/list?p=2", req.url)
    }

    @Test
    fun supportsBlankCategoryUrlAndBareJsonListPath() = runTest {
        val jsonBody = """
            {"data":{"list":[{"id":"101","title":"JSON漫画","cover":"https://img.example/1.jpg"}]}}
        """.trimIndent()
        val mockHttp = MockHttpClient { req ->
            HttpResponse(req.url, 200, body = jsonBody)
        }
        val rule = ZsComicRuleDto(
            sourceId = 500,
            sourceName = "JSON测试源",
            baseUrl = "https://api.example",
            categoryList = """[{"categoryUrl":"/api/cat?p={{page}}","name":"更新"}]""",
            categoryUrl = "",
            parseCategoryList = "@json:data.list",
            parseCategoryCid = "@json:id",
            parseCategoryTitle = "@json:title",
            parseCategoryCover = "@json:cover",
        )
        val adapter = ZsComicAdapter(rule, mockHttp)
        val result = adapter.getCategoryComics(adapter.getCategories().first().url, page = 3)
        assertEquals("https://api.example/api/cat?p=3", mockHttp.recordedRequests.single().url)
        assertEquals(1, result.items.size)
        assertEquals("101", result.items.first().id)
        assertEquals("JSON漫画", result.items.first().title)
    }

    @Test
    fun unescapesLegacyDoublePercentSequences() {
        val req = evaluator.evaluate(
            ruleExpression = "@get:https://api.example/search?filter=%%2a&tag=%%E5%%85%%BD&p={{page}}",
            baseUrl = "https://api.example",
            variables = mapOf("page" to "2"),
        )
        assertEquals("https://api.example/search?filter=%2a&tag=%E5%85%BD&p=2", req.url)
    }

    @Test
    fun switchesMobileRuleUaToDesktopForWwwTargetUnlessOverriddenLocally() {
        val mobileUa = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 Chrome/130.0.0.0 Mobile Safari/537.36"
        val switched = evaluator.evaluate(
            ruleExpression = "@get:https://www.comic-a.example/list",
            baseUrl = "https://m.comic-a.example",
            ruleHeaders = mapOf("User-Agent" to mobileUa),
        )
        val switchedUa = switched.headers["User-Agent"].orEmpty()
        assertFalse("Expected desktop UA without Mobile token, got: $switchedUa", switchedUa.contains("Mobile"))
        assertFalse("Expected desktop UA without Android token, got: $switchedUa", switchedUa.contains("Android"))

        val explicitLocal = evaluator.evaluate(
            ruleExpression = "@get:https://www.comic-a.example/list@header:{\"User-Agent\":\"CustomMobileUA/1.0\"}",
            baseUrl = "https://m.comic-a.example",
            ruleHeaders = mapOf("User-Agent" to mobileUa),
        )
        assertEquals("CustomMobileUA/1.0", explicitLocal.headers["User-Agent"])
    }
}
