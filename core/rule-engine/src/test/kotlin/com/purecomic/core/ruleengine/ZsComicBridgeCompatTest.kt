package com.purecomic.core.ruleengine

import com.purecomic.core.ruleengine.zscomic.sandbox.RhinoSandbox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ZsComicBridgeCompatTest {

    private val sandbox = RhinoSandbox(defaultTimeoutMs = 3_000L)

    @Test
    fun trimSupportsWhitespaceAndCustomCharacters() {
        val ws = sandbox.eval("zscomic.trim('  MangaBZ  ')", emptyMap())
        assertEquals("MangaBZ", ws)

        val slashes = sandbox.eval("zscomic.trim('/comic/12345/', '/')", emptyMap())
        assertEquals("comic/12345", slashes)

        val nullSafe = sandbox.eval("zscomic.trim(null) + '|' + zscomic.trim(undefined, '/')", emptyMap())
        assertEquals("|", nullSafe)
    }

    @Test
    fun replaceRegexSubstringAndMatchListWorkInsideRhino() {
        val replaced = sandbox.eval("zscomic.replace('a-b-c', '-', '_')", emptyMap())
        assertEquals("a_b_c", replaced)

        val regexReplaced = sandbox.eval("zscomic.replaceByRegex('ch12_p34', '\\\\d+', 'X')", emptyMap())
        assertEquals("chX_pX", regexReplaced)

        val sub = sandbox.eval("zscomic.substring('abcdef', 1, 4)", emptyMap())
        assertEquals("bcd", sub)

        val subTail = sandbox.eval("zscomic.substring('abcdef', 2)", emptyMap())
        assertEquals("cdef", subTail)

        val matched = sandbox.eval("zscomic.matchList('(\\\\d+)', 'a10 b20 c30', 1, 1)", emptyMap())
        assertEquals("20", matched)

        val matchedLast = sandbox.eval("zscomic.matchList('(\\\\d+)', 'a10 b20 c30', 1, -1)", emptyMap())
        assertEquals("30", matchedLast)
    }

    @Test
    fun unicodeAndUrlEncodeWorkInsideRhino() {
        val decoded = sandbox.eval("zscomic.unicodeToCn('\\\\u6f2b\\\\u753b')", emptyMap())
        assertEquals("漫画", decoded)

        val encoded = sandbox.eval("zscomic.urlEncode('海贼 王', 'UTF-8')", emptyMap())
        assertEquals("%E6%B5%B7%E8%B4%BC+%E7%8E%8B", encoded)
    }

    @Test
    fun des3RoundTripAndMd5VariantsWorkInsideRhino() {
        val cipher = sandbox.eval("zscomic.des3EncodeCBC('PureComic', '123456789012345678901234', '12345678')", emptyMap())
        assertTrue(cipher.isNotBlank())
        val plain = sandbox.eval(
            "zscomic.des3DecodeCBC(c, '123456789012345678901234', '12345678')",
            mapOf("c" to cipher),
        )
        assertEquals("PureComic", plain)

        val md532L = sandbox.eval("zscomic.md532Lower('abc')", emptyMap())
        assertEquals("900150983cd24fb0d6963f7d28e17f72", md532L)
        assertEquals("900150983CD24FB0D6963F7D28E17F72", sandbox.eval("zscomic.md532Upper('abc')", emptyMap()))
        assertEquals("3cd24fb0d6963f7d", sandbox.eval("zscomic.md516Lower('abc')", emptyMap()))
        assertEquals("3CD24FB0D6963F7D", sandbox.eval("zscomic.md516Upper('abc')", emptyMap()))

        val salted = sandbox.eval("zscomic.md532Lower('ab', 'c')", emptyMap())
        assertEquals(md532L, salted)
    }

    @Test
    fun dateTimeFormattingAndNullToleranceWorkInsideRhino() {
        val nowDate = sandbox.eval("zscomic.getCurrentDateTime('yyyy-MM-dd')", emptyMap())
        assertTrue(Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(nowDate))

        val converted = sandbox.eval(
            "zscomic.dateTimeFormat('2026-12-21 18:00:00', 'yyyy-MM-dd HH:mm:ss', 'yyyy/MM/dd')",
            emptyMap(),
        )
        assertEquals("2026/12/21", converted)

        val safeNulls = sandbox.eval(
            "zscomic.replace(null, 'a', 'b') + '|' + zscomic.substring(null, 0, 3) + '|' + zscomic.urlEncode(undefined)",
            emptyMap(),
        )
        assertEquals("||", safeNulls)
    }
}
