package com.purecomic.core.ruleengine

import com.purecomic.core.domain.error.ScriptSecurityException
import com.purecomic.core.domain.error.ScriptTimeoutException
import com.purecomic.core.ruleengine.zscomic.sandbox.RhinoSandbox
import com.purecomic.core.ruleengine.zscomic.sandbox.ZsComicBridge
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.BeforeClass
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.DESedeKeySpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class RhinoSandboxSecurityTest {

    companion object {
        @JvmStatic
        @BeforeClass
        fun setUpCrypto() {
            TestCryptoProvider.ensureBouncyCastleRegistered()
        }
    }

    private val sandbox = RhinoSandbox(defaultTimeoutMs = 5_000L)

    @Test
    fun blocksDisallowedClassesEvenInsideJsTryCatch() {
        val maliciousScripts = listOf(
            """java.lang.Runtime.getRuntime().exec("ls")""",
            """try { java.lang.Runtime.getRuntime().exec("ls"); } catch(e) { "bypassed"; }""",
            """new java.io.File("/")""",
            """java.lang.System.exit(0)""",
            """new java.lang.ProcessBuilder("ls")""",
            """new java.net.URL("https://evil.example")""",
            """java.lang.Class.forName("java.lang.Runtime")""",
        )

        for (script in maliciousScripts) {
            try {
                sandbox.eval(script)
                fail("Expected ScriptSecurityException for: $script")
            } catch (_: ScriptSecurityException) {
                // Expected
            }
        }
    }

    @Test
    fun blocksMaliciousScriptInsideEvalDecrypt() {
        try {
            sandbox.eval("""zscomic.evalDecrypt('var x = java.lang.Runtime.getRuntime();', 'x')""")
            fail("Expected ScriptSecurityException inside evalDecrypt")
        } catch (_: ScriptSecurityException) {
            // Expected
        }
    }

    @Test
    fun abortsInfiniteLoopWithinShortTimeout() {
        val shortSandbox = RhinoSandbox(defaultTimeoutMs = 300L)
        val scripts = listOf(
            "while(true){}",
            "try { while(true){} } catch(e) { 'escaped'; }",
            """zscomic.evalDecrypt('while(true){}', 'x')""",
        )
        for (script in scripts) {
            val start = System.currentTimeMillis()
            try {
                shortSandbox.eval(script, timeoutMs = 300L)
                fail("Expected ScriptTimeoutException for: $script")
            } catch (_: ScriptTimeoutException) {
                val elapsed = System.currentTimeMillis() - start
                assertTrue("Timeout took too long: ${elapsed}ms", elapsed < 2_000L)
            }
        }
    }

    @Test
    fun bridgeMethodsWorkAccurately() {
        val bridge = ZsComicBridge(sandbox, System.nanoTime() + 5_000_000_000L)

        // splitHref edge cases (single segment, multi segment, full URL, query, .html, negative, OOB)
        assertEquals("m12345", bridge.splitHref("/m12345/", 0))
        assertEquals("chapterId", bridge.splitHref("/comicId/chapterId.html", 1))
        assertEquals("chapterId", bridge.splitHref("/comicId/chapterId.HTML?from=list#top", 1))
        assertEquals("b", bridge.splitHref("https://example.com/a/b/c.htm", 1))
        assertEquals("c", bridge.splitHref("/a/b/c.html", -1))
        assertEquals("", bridge.splitHref("/only/", 3))
        assertEquals("", bridge.splitHref("", 0))

        // match & splitToJson
        assertEquals("https://img.example/a.jpg", bridge.match("url\\((.*?)\\)", "style='url(https://img.example/a.jpg)'", 1))
        assertEquals("[\"a\",\"b\",\"c\"]", bridge.splitToJson("a, b , ,c", ","))
        assertEquals("[]", bridge.splitToJson("", ","))

        // hexToBytes & base64Decode
        assertArrayEquals(byteArrayOf(0x00, 0x11, 0x22, 0x7f.toByte(), 0xff.toByte()), bridge.hexToBytes("0011227fff"))
        val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString("PureComic".toByteArray(StandardCharsets.UTF_8))
        assertEquals("PureComic", bridge.base64Decode(encoded))

        // aesDecryptCBCPKCS7IV
        val key = "1234567890abcdef"
        val iv = "abcdef1234567890"
        val aesCipher = Cipher.getInstance("AES/CBC/PKCS7Padding")
        aesCipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key.toByteArray(), "AES"), IvParameterSpec(iv.toByteArray()))
        val aesB64 = Base64.getEncoder().encodeToString(aesCipher.doFinal("secret-chapter".toByteArray(StandardCharsets.UTF_8)))
        assertEquals("secret-chapter", bridge.aesDecryptCBCPKCS7IV(aesB64, key, iv))

        // des3DecodeCBC
        val key24 = "123456789012345678901234"
        val iv8 = "12345678"
        val des3Key = javax.crypto.SecretKeyFactory.getInstance("DESede")
            .generateSecret(DESedeKeySpec(key24.toByteArray(StandardCharsets.UTF_8)))
        val des3Cipher = Cipher.getInstance("DESede/CBC/PKCS5Padding")
        des3Cipher.init(Cipher.ENCRYPT_MODE, des3Key, IvParameterSpec(iv8.toByteArray(StandardCharsets.UTF_8)))
        val des3B64 = Base64.getEncoder().encodeToString(des3Cipher.doFinal("des3-ok".toByteArray(StandardCharsets.UTF_8)))
        assertEquals("des3-ok", bridge.des3DecodeCBC(des3B64, key24, iv8))

        // dateTimeFormat
        val formatted = bridge.dateTimeFormat(1700000000L, "yyyy")
        assertTrue(formatted.startsWith("2023"))
    }

    @Test
    fun phase36BridgeExtensionsAndEs6PrintSupportWork() {
        val bridge = ZsComicBridge(sandbox, System.nanoTime() + 5_000_000_000L)

        // stampToTimeBySecond / stampToTimeByMillisecond
        assertTrue(bridge.stampToTimeBySecond(1700000000L).startsWith("2023-11-"))
        assertEquals("2023", bridge.stampToTimeBySecond("1700000000", "yyyy"))
        assertTrue(bridge.stampToTimeByMillisecond(1700000000000L).startsWith("2023-11-"))
        assertEquals("2023", bridge.stampToTimeByMillisecond("1700000000000", "yyyy"))
        assertEquals("", bridge.stampToTimeBySecond("invalid"))

        // hexStringToBase64String + aesDecryptCBCPKCS7IV round-trip with synthetic key/iv
        val key = "synthetic_key_16"
        val iv = "synthetic_iv__16"
        val cipher = Cipher.getInstance("AES/CBC/PKCS7Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key.toByteArray(), "AES"), IvParameterSpec(iv.toByteArray()))
        val cipherHex = cipher.doFinal("hex-aes-ok".toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        val b64 = bridge.hexStringToBase64String(cipherHex)
        assertEquals("hex-aes-ok", bridge.aesDecryptCBCPKCS7IV(b64, key, iv))

        // split 2-arg and 3-arg (including negative index)
        assertArrayEquals(arrayOf("a", "b", "c"), bridge.split("a/b/c/", "/"))
        assertEquals("c", bridge.split("a/b/c/", "/", -1))
        assertEquals("b", bridge.split("a/b/c", "/", 1))
        assertEquals("", bridge.split("a/b", "/", 9))

        // matchImgToJson 3-arg, 4-arg filter ("http"), and 4-arg prefix ("https://cdn.example")
        val sampleHtml = """<img src="https://img.example/1.jpg"><img src="/rel/2.jpg"><img src="skip.png">"""
        assertEquals(
            """["https://img.example/1.jpg","/rel/2.jpg","skip.png"]""",
            bridge.matchImgToJson("src=\"([^\"]+)\"", sampleHtml, 1),
        )
        assertEquals(
            """["https://img.example/1.jpg"]""",
            bridge.matchImgToJson("src=\"([^\"]+)\"", sampleHtml, 1, "http"),
        )
        assertEquals(
            """["https://img.example/1.jpg","https://cdn.example/rel/2.jpg","https://cdn.example/skip.png"]""",
            bridge.matchImgToJson("src=\"([^\"]+)\"", sampleHtml, 1, "https://cdn.example"),
        )

        // ES6 startsWith and harmless print()
        val jsResult = sandbox.eval(
            """
            print("debug message", 123);
            var url = "https://comic.example/1.webp";
            return url.startsWith("https://") ? zscomic.split(url, "/", -1) : "bad";
            """.trimIndent(),
        )
        assertEquals("1.webp", jsResult)
    }
}
