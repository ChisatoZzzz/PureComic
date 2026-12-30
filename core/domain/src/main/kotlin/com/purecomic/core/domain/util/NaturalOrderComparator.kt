package com.purecomic.core.domain.util

/**
 * Natural (numeric-aware) string comparator so values such as "2.jpg" and "第2话"
 * sort before "10.jpg" and "第10话" without overflowing fixed-width integers.
 */
object NaturalOrderComparator : Comparator<String> {
    override fun compare(a: String, b: String): Int {
        var ia = 0
        var ib = 0
        val lenA = a.length
        val lenB = b.length

        while (ia < lenA && ib < lenB) {
            val ca = a[ia]
            val cb = b[ib]
            if (ca.isAsciiDigit() && cb.isAsciiDigit()) {
                val startA = ia
                val startB = ib
                while (ia < lenA && a[ia].isAsciiDigit()) ia++
                while (ib < lenB && b[ib].isAsciiDigit()) ib++

                var nonZeroA = startA
                while (nonZeroA < ia && a[nonZeroA] == '0') nonZeroA++
                var nonZeroB = startB
                while (nonZeroB < ib && b[nonZeroB] == '0') nonZeroB++

                val sigLenA = ia - nonZeroA
                val sigLenB = ib - nonZeroB
                if (sigLenA != sigLenB) return sigLenA - sigLenB

                for (k in 0 until sigLenA) {
                    val da = a[nonZeroA + k]
                    val db = b[nonZeroB + k]
                    if (da != db) return da - db
                }

                // Equal numeric value: prefer shorter raw representation (e.g. "2" before "02").
                val rawLenDiff = (ia - startA) - (ib - startB)
                if (rawLenDiff != 0) return rawLenDiff
            } else {
                val lowerA = ca.lowercaseChar()
                val lowerB = cb.lowercaseChar()
                if (lowerA != lowerB) return lowerA - lowerB
                ia++
                ib++
            }
        }
        val remDiff = (lenA - ia) - (lenB - ib)
        if (remDiff != 0) return remDiff
        return a.compareTo(b)
    }

    private fun Char.isAsciiDigit(): Boolean = this in '0'..'9'
}
