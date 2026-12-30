package com.purecomic.core.ruleengine

import com.purecomic.core.ruleengine.zscomic.dto.ZsRuleJsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZsComicSampleDeserializationTest {

    @Test
    fun deserializesBothSampleRulesWithAllFieldsAndDefaults() {
        val rawJson = loadSampleRedactedJson()
        val rules = ZsRuleJsonParser.parseRules(rawJson)

        assertEquals(2, rules.size)

        val dmw = rules[0]
        assertEquals(77, dmw.sourceId)
        assertEquals("示例图源A", dmw.sourceName)
        assertEquals(5, dmw.sourceType)
        assertEquals("https://m.comic-a.example", dmw.baseUrl)
        assertEquals("1", dmw.group)
        assertTrue(dmw.recommend)
        assertFalse(dmw.internetRestrictions)
        // Missing shunt fields default cleanly to empty string.
        assertEquals("", dmw.shuntUrl)
        assertEquals("", dmw.shuntList)
        assertEquals("", dmw.shuntInfo)

        val dmwHeaders = ZsRuleJsonParser.parseHeaders(dmw.headers)
        assertEquals("https://m.comic-a.example", dmwHeaders["Referer"])
        assertTrue(dmwHeaders["User-Agent"].orEmpty().contains("Chrome/95"))

        val dmwCategories = ZsRuleJsonParser.parseCategoryList(dmw.categoryList)
        assertEquals(19, dmwCategories.size)
        assertEquals("最近更新", dmwCategories.first().name)
        assertEquals("/manhua-list-s2-p{{page}}/", dmwCategories.first().url)

        val lmh = rules[1]
        assertEquals(89, lmh.sourceId)
        assertEquals("示例图源B", lmh.sourceName)
        assertEquals(101, lmh.sourceType)
        assertEquals("https://m.comic-b.example", lmh.baseUrl)
        assertEquals("1", lmh.group)
        assertTrue(lmh.parseImageList.contains("<REDACTED_AES_KEY_HEX>"))

        val lmhHeaders = ZsRuleJsonParser.parseHeaders(lmh.headers)
        assertEquals("https://m.comic-b.example/", lmhHeaders["Referer"])
        assertTrue(lmhHeaders["User-Agent"].orEmpty().contains("Chrome/136"))

        val lmhCategories = ZsRuleJsonParser.parseCategoryList(lmh.categoryList)
        assertEquals(9, lmhCategories.size)
        assertEquals("最近更新", lmhCategories.first().name)
        assertEquals("/custom/update", lmhCategories.first().url)
    }

    @Test
    fun parsesExtendedOptionalFieldsAndUnknownKeys() {
        val json = """
            [
              {
                "sourceId": 999,
                "sourceName": "扩展源",
                "baseUrl": "https://ext.example",
                "group": "2",
                "cfCdn": true,
                "cfDomains": ["a.example", "b.example"],
                "cfIps": ["1.2.3.4"],
                "isxz": true,
                "sourceVersion": 3,
                "updateTime": "2026-12-21",
                "unknownFutureField": "should-be-ignored"
              }
            ]
        """.trimIndent()
        val rule = ZsRuleJsonParser.parseRules(json).single()
        assertEquals(999, rule.sourceId)
        assertTrue(rule.cfCdn)
        assertNotNull(rule.cfDomains)
        assertNotNull(rule.cfIps)
        assertTrue(rule.isxz)
        assertEquals(3, rule.sourceVersion)
        assertEquals("2026-12-21", rule.updateTime)
    }

    @Test
    fun degradesGracefullyOnMalformedHeadersAndCategories() {
        assertEquals(emptyMap<String, String>(), ZsRuleJsonParser.parseHeaders(""))
        assertEquals(emptyMap<String, String>(), ZsRuleJsonParser.parseHeaders("{not-valid-json"))
        assertEquals(emptyList<Any>(), ZsRuleJsonParser.parseCategoryList(""))
        assertEquals(emptyList<Any>(), ZsRuleJsonParser.parseCategoryList("[{broken"))

        val partial = ZsRuleJsonParser.parseCategoryList(
            """[{"categoryUrl":"/ok","name":"有效"},{"categoryUrl":"","name":"缺URL"},{"name":"缺字段"}]""",
        )
        assertEquals(1, partial.size)
        assertEquals("有效", partial.first().name)
        assertNull(ZsRuleJsonParser.parseRules("[]").firstOrNull())
    }
}
