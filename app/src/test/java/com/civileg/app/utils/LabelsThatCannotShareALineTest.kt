// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Two dimension strings that cannot fit on one line are drawn on two.
 *
 * On the slab sheet '1896.3' and '138.6' were printed on one dimension line with their anchors 482 mm apart while the
 * first string was 790 mm wide at that height, so they overlapped by 309 mm. Neither box contained the other and the
 * spans they measured did not touch: the question is not whether the spans overlap, it is whether the two STRINGS can
 * share the line, which is their widths against the distance between their anchors. When they cannot, the second goes
 * on the next row - a step in y, not a shorter number, because a sheet that prints 1896 where the number is 1896.3 has
 * started rounding at the reader.
 */
class LabelsThatCannotShareALineTest {

    private fun draw(block: DxfExporter.() -> Unit): String = DxfExporter().renderToString(DxfDrawable { ex -> ex.block() })

    private fun strings(dxf: String): List<Pair<String, DoubleArray>> {
        val lines = dxf.split("\n")
        val out = ArrayList<Pair<String, DoubleArray>>()
        var entity = ""; var x = 0.0; var y = 0.0; var h = 0.0; var text = ""
        var i = 0
        fun flush() {
            if (entity == "TEXT" && h > 0.0 && text.isNotEmpty()) {
                out.add(text to doubleArrayOf(x, y, x + text.length * h * 0.62, y + h))
            }
            text = ""
        }
        while (i + 1 < lines.size) {
            val code = lines[i].trim(); val v = lines[i + 1].trim()
            i += 2
            when (code) {
                "0" -> { flush(); entity = v }
                "10" -> x = v.toDoubleOrNull() ?: x
                "20" -> y = v.toDoubleOrNull() ?: y
                "40" -> h = v.toDoubleOrNull() ?: h
                "1" -> text = v
            }
        }
        flush()
        return out
    }

    private fun overlaps(a: DoubleArray, b: DoubleArray): Boolean =
        a[0] < b[2] && b[0] < a[2] && a[1] < b[3] && b[1] < a[3]

    @Test
    fun `two strings wider than their separation go on two rows`() {
        val dxf = draw {
            addLine2D(0.0, 0.0, 3000.0, 0.0, "DIMENSIONS")
            // The slab's shape: a six-character string and a five-character one, anchors 500 apart, on one line.
            addDimensionH(0.0, 600.0, 1000.0, "1896.3")
            addDimensionH(700.0, 900.0, 1000.0, "138.6")
            flushDimensionText(212.5, 100)
        }
        val s = strings(dxf)
        val first = s.first { it.first == "1896.3" }.second
        val second = s.first { it.first == "138.6" }.second
        assertTrue("the two strings must not share a row: $first and $second", !overlaps(first, second))
        assertTrue(
            "the second steps to the next row, so their bottom edges differ by at least one text height: " +
                "${first[1]} and ${second[1]}",
            kotlin.math.abs(first[1] - second[1]) >= 212.5 - 1e-6
        )
    }

    @Test
    fun `strings that fit on one line stay on one line`() {
        val dxf = draw {
            addLine2D(0.0, 0.0, 3000.0, 0.0, "DIMENSIONS")
            addDimensionH(0.0, 1000.0, 1000.0, "1000")
            addDimensionH(2000.0, 3000.0, 1000.0, "1000")
            flushDimensionText(212.5, 100)
        }
        val s = strings(dxf)
        assertTrue("both strings are written: $s", s.size == 2)
        assertTrue("two short strings a thousand apart keep their row", kotlin.math.abs(s[0].second[1] - s[1].second[1]) < 1e-6)
    }
}
