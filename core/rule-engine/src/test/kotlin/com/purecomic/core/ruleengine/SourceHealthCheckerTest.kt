package com.purecomic.core.ruleengine

import com.purecomic.core.domain.model.CategoryTab
import com.purecomic.core.domain.model.Chapter
import com.purecomic.core.domain.model.ComicDetail
import com.purecomic.core.domain.model.ComicSource
import com.purecomic.core.domain.model.ComicSummary
import com.purecomic.core.domain.model.DiagnosticStepType
import com.purecomic.core.domain.model.EngineType
import com.purecomic.core.domain.model.PageImage
import com.purecomic.core.domain.model.PagedResult
import com.purecomic.core.domain.model.SourceCapabilities
import com.purecomic.core.domain.network.HttpMethod
import com.purecomic.core.domain.network.HttpResponse
import com.purecomic.core.ruleengine.diagnostics.SourceHealthChecker
import com.purecomic.core.ruleengine.zscomic.ZsComicAdapter
import com.purecomic.core.ruleengine.zscomic.dto.ZsComicRuleDto
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceHealthCheckerTest {

    private fun stubSource(
        chapters: List<Chapter>,
        images: List<PageImage> = listOf(PageImage(0, "https://cdn.example/p1.jpg?token=secret123")),
    ): ComicSource = object : ComicSource {
        override val id: String = "test_src"
        override val name: String = "Test Source"
        override val engineType: EngineType = EngineType.ZSCOMIC
        override val capabilities: SourceCapabilities = SourceCapabilities(supportsCategories = true)

        override suspend fun getCategories() = listOf(CategoryTab("热门", "/hot"))
        override suspend fun getCategoryComics(categoryUrl: String, page: Int) =
            PagedResult(listOf(ComicSummary("c1", id, "Comic 1", "")), page, false)
        override suspend fun search(query: String, page: Int) =
            PagedResult(listOf(ComicSummary("c1", id, "Comic 1", "")), page, false)
        override suspend fun getDetail(comicId: String) =
            ComicDetail(comicId, id, "Comic 1", "https://cdn.example/cover.jpg", chapters = chapters)
        override suspend fun getChapterImages(comicId: String, chapterPath: String) = images
        override suspend fun getImageHeaders(imageUrl: String) = mapOf("Referer" to "https://src.example")
    }

    @Test
    fun reportsAllFiveStepsGreenWhenImageProbeSucceeds() = runTest {
        val mockHttp = MockHttpClient { req ->
            assertEquals(HttpMethod.HEAD, req.method)
            HttpResponse(
                url = req.url,
                statusCode = 200,
                headers = mapOf("Content-Type" to listOf("image/jpeg")),
            )
        }
        val checker = SourceHealthChecker(mockHttp)
        val report = checker.diagnose(stubSource(listOf(Chapter("ch1", "第1话", "/ch1", 0))))

        assertTrue(report.allPassed)
        assertEquals(5, report.steps.size)
        assertEquals(200, report.steps.last().httpStatusCode)
        // Sensitive token query parameter must be redacted in requestUrl and absent from snippet.
        assertFalse(report.steps.last().requestUrl.contains("secret123"))
        assertTrue(report.steps.last().requestUrl.contains("<REDACTED>"))
        assertFalse(report.steps.last().responseSnippet.contains("secret123"))
    }

    @Test
    fun pinpointsStepFourFailureWhenChaptersEmpty() = runTest {
        val checker = SourceHealthChecker(MockHttpClient { HttpResponse(it.url, 200) })
        val report = checker.diagnose(stubSource(chapters = emptyList()))

        assertFalse(report.allPassed)
        assertEquals(4, report.steps.size)
        assertTrue(report.steps[0].passed)
        assertTrue(report.steps[1].passed)
        assertTrue(report.steps[2].passed)
        assertFalse(report.steps[3].passed)
        assertEquals(DiagnosticStepType.CHAPTERS, report.steps[3].step)
    }

    @Test
    fun pinpointsStepFiveFailureOnNonImageResponseAndFallsBackFrom405() = runTest {
        val mockHttp = MockHttpClient { req ->
            when (req.method) {
                HttpMethod.HEAD -> HttpResponse(req.url, 405)
                HttpMethod.GET -> {
                    assertEquals("bytes=0-0", req.headers["Range"])
                    HttpResponse(
                        url = req.url,
                        statusCode = 206,
                        headers = mapOf("Content-Type" to listOf("text/html; charset=utf-8")),
                    )
                }
                else -> HttpResponse(req.url, 400)
            }
        }
        val checker = SourceHealthChecker(mockHttp)
        val report = checker.diagnose(stubSource(listOf(Chapter("ch1", "第1话", "/ch1", 0))))

        assertFalse(report.allPassed)
        assertEquals(5, report.steps.size)
        assertEquals(DiagnosticStepType.FIRST_IMAGE, report.steps[4].step)
        assertTrue(report.steps[4].errorMessage.orEmpty().contains("Content-Type"))
        assertFalse(report.steps[4].errorMessage.orEmpty().contains("secret123"))
    }

    @Test
    fun stepFourEmptyChaptersIncludesKeyFieldDiagnosticPreview() = runTest {
        val mockHttp = MockHttpClient { req ->
            when {
                req.url.contains("/cat") -> HttpResponse(
                    req.url,
                    200,
                    body = """{"list":[{"id":"1","title":"Demo"}]}""",
                )
                req.url.contains("/search") -> HttpResponse(
                    req.url,
                    200,
                    body = """{"list":[{"id":"1","title":"Demo"}]}""",
                )
                else -> HttpResponse(
                    req.url,
                    200,
                    body = """{"errno":0,"data":{"data":{"title":"Demo","chapters":[],"token":"secret999"}}}""",
                )
            }
        }
        val rule = ZsComicRuleDto(
            sourceId = 606,
            sourceName = "诊断摘要Mock",
            baseUrl = "https://mock-diag.example",
            categoryList = """[{"categoryUrl":"/cat","name":"热门"}]""",
            categoryUrl = "@get:{{categoryUrl}}",
            parseCategoryList = "@json:$.list",
            parseCategoryCid = "@json:$.id",
            parseCategoryTitle = "@json:$.title",
            searchUrl = "@get:/search?k={{key}}",
            searchInfoList = "@json:$.list",
            searchInfoCid = "@json:$.id",
            searchInfoTitle = "@json:$.title",
            infoUrl = "@get:/detail/{{cid}}?token=secret999",
            parseInfoTitle = "@json:$.data.data.title",
            chapterUrl = "",
            parseChapterList = "@json:$.data.data.chapters[0].data",
            parseChapterPath = "@json:$.chapter_id",
            parseChapterTitle = "@json:$.chapter_title",
        )
        val adapter = ZsComicAdapter(rule, mockHttp)
        val report = SourceHealthChecker(mockHttp).diagnose(adapter, "demo")

        assertFalse(report.allPassed)
        val step4 = report.steps[3]
        assertEquals(DiagnosticStepType.CHAPTERS, step4.step)
        assertFalse(step4.passed)
        assertEquals(200, step4.httpStatusCode)
        assertTrue(step4.requestUrl.contains("<REDACTED>"))
        assertTrue("Expected chapters=[] in snippet: ${step4.responseSnippet}", step4.responseSnippet.contains("chapters=[]"))
        assertTrue("Expected data.dataKeys in snippet: ${step4.responseSnippet}", step4.responseSnippet.contains("data.dataKeys="))
        assertFalse(step4.responseSnippet.contains("secret999"))
    }
}
