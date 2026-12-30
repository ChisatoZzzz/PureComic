package com.purecomic.core.domain.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NaturalOrderComparatorTest {

    @Test
    fun sortsNumericFilenamesNaturally() {
        val input = listOf("10.jpg", "2.jpg", "1.jpg", "20.jpg", "02.jpg", "11.jpg")
        val sorted = input.sortedWith(NaturalOrderComparator)
        assertEquals(listOf("1.jpg", "2.jpg", "02.jpg", "10.jpg", "11.jpg", "20.jpg"), sorted)
    }

    @Test
    fun sortsChineseChapterTitlesNaturally() {
        val input = listOf("第10话", "第2话", "第1话", "第100话", "第9话", "第20话")
        val sorted = input.sortedWith(NaturalOrderComparator)
        assertEquals(listOf("第1话", "第2话", "第9话", "第10话", "第20话", "第100话"), sorted)
    }

    @Test
    fun sortsMultiSegmentAndVeryLargeNumbersSafely() {
        val input = listOf("ch2_p10.png", "ch10_p1.png", "ch2_p2.png", "ch1_p1.png")
        assertEquals(
            listOf("ch1_p1.png", "ch2_p2.png", "ch2_p10.png", "ch10_p1.png"),
            input.sortedWith(NaturalOrderComparator),
        )
        assertTrue(NaturalOrderComparator.compare("9999999999999999999999", "10000000000000000000000") < 0)
    }
}
