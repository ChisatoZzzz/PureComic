package com.purecomic.core.ruleengine

import com.purecomic.core.domain.network.HttpResponse
import com.purecomic.core.ruleengine.zscomic.ZsComicAdapter
import com.purecomic.core.ruleengine.zscomic.dto.ZsRuleJsonParser
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.BeforeClass
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class LiuManhuaEndToEndTest {

    companion object {
        private const val TEST_KEY_HEX = "00112233445566778899aabbccddeeff"

        @JvmStatic
        @BeforeClass
        fun setUpCrypto() {
            TestCryptoProvider.ensureBouncyCastleRegistered()
        }
    }

    private val rule by lazy {
        val raw = ZsRuleJsonParser.parseRules(loadSampleRedactedJson()).first { it.sourceId == 89 }
        raw.copy(parseImageList = raw.parseImageList.replace("<REDACTED_AES_KEY_HEX>", TEST_KEY_HEX))
    }

    @Test
    fun categoryOrFallbackDetailInlineJsAndAesDynamicIvDecryption() = runTest {
        val categoryFallbackHtml = """
            <html><body>
              <li class="comic-item">
                <a href="/comic-88/">
                  <img class="cover" data-src="https://img.comic-b.example/cat88.jpg" />
                </a>
                <p class="comic-name">回退漫画</p>
                <p class="comic-tip">热度 999</p>
              </li>
            </body></html>
        """.trimIndent()

        val detailHtml = """
            <html><body>
              <div class="cy_title"><h1>示例作品B</h1></div>
              <div class="cy_xinxi"><span>作者乙</span><span>完结</span></div>
              <img class="pic" src="https://img.comic-b.example/d88.jpg" />
              <p id="comic-description">作品描述</p>
              <div class="cy_zhangjie_top"><p><font>2026-12-21</font></p></div>
              <ul>
                <li class="chapter-item"><a href="/comic-88/ch-200.html">第2话</a></li>
                <li class="chapter-item"><a href="/comic-88/ch-100.html">第1话</a></li>
              </ul>
            </body></html>
        """.trimIndent()

        val plainJson = """{"images":["https://s1.cdn-b.example/p/1.jpg","https://s2.cdn-b.example/p/2.jpg"]}"""
        val dynamicIv = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16)
        val keyBytes = ByteArray(TEST_KEY_HEX.length / 2) { i ->
            TEST_KEY_HEX.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        val cipher = Cipher.getInstance("AES/CBC/PKCS7Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(dynamicIv))
        val encrypted = cipher.doFinal(plainJson.toByteArray(StandardCharsets.UTF_8))
        val paramsEncoded = Base64.getUrlEncoder().withoutPadding().encodeToString(dynamicIv + encrypted)
        val imagePageHtml = """<html><body><script>var params = '$paramsEncoded';</script></body></html>"""

        val mockHttp = MockHttpClient { req ->
            when (req.url) {
                "https://m.comic-b.example/custom/update" -> HttpResponse(req.url, 200, body = categoryFallbackHtml)
                "https://www.comic-b.example/comic-88" -> HttpResponse(req.url, 200, body = detailHtml)
                "https://www.comic-b.example/comic-88/ch-100.html" -> HttpResponse(req.url, 200, body = imagePageHtml)
                else -> HttpResponse(req.url, 404)
            }
        }
        val adapter = ZsComicAdapter(rule, mockHttp)

        // Category uses @or: branch 3 (li.comic-item), branch 2 (a:eq(0), img.cover@data-src), branch 3 (p.comic-tip).
        val catResult = adapter.getCategoryComics("/custom/update", page = 1)
        assertEquals(1, catResult.items.size)
        val summary = catResult.items.first()
        assertEquals("comic-88", summary.id)
        assertEquals("回退漫画", summary.title)
        assertEquals("https://img.comic-b.example/cat88.jpg", summary.coverUrl)
        assertEquals("热度 999", summary.latestUpdate)

        // Detail uses embedded {{<zsjs>}} stripping origin/slashes, :eq(0)/:eq(1), and empty-selector @css:@href/@text.
        val detail = adapter.getDetail("https://m.comic-b.example/comic-88/")
        assertEquals("示例作品B", detail.title)
        assertEquals("作者乙", detail.author)
        assertEquals("完结", detail.status)
        assertEquals("2026-12-21", detail.updatedAt)
        assertEquals(2, detail.chapters.size)
        assertEquals("/comic-88/ch-100.html", detail.chapters[0].path)
        assertEquals("第1话", detail.chapters[0].title)

        // Chapter images use dual inline {{<zsjs>}} + splitHref(p, 1) + dynamic IV AES-CBC decryption + CDN rewrite.
        val images = adapter.getChapterImages("https://m.comic-b.example/comic-88/", detail.chapters[0].path)
        assertEquals(2, images.size)
        assertEquals("https://as.cdn-b.example/p/1.jpg", images[0].url)
        assertEquals("https://as.cdn-b.example/p/2.jpg", images[1].url)
    }
}
