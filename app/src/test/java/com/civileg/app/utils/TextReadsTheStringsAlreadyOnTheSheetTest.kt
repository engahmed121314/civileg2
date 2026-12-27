// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A string written by the text writer is placed clear of the strings already on the sheet.
 *
 * `addText` registered its box in the list of obstacles and never read that list, so the avoidance ran one way only: a
 * dimension string was pushed off any text drawn before it, and a text drawn after a dimension landed wherever the
 * caller said, inside the string if that is where it fell. On the slab sheet '138.6' written at (500, 1017.2) landed
 * inside the '1896.3' dimension string whose box ran over x -82.5..707.5 at y 1106.25; reversing the two writes pushed
 * the dimension clear instead. A writer that registers its ink and does not consult the register leaves every string
 * written after a dimension unchecked, on every sheet.
 */
class TextReadsTheStringsAlreadyOnTheSheetTest {

    private fun draw(block: DxfExporter.() -> Unit): String =
        DxfExporter().renderToString(DxfDrawable { ex -> ex.block() })

    /** Every TEXT entity as its printed box, from the insertion point, the height and the writer's 0.62 advance. */
    private fun boxes(dxf: String): List<Pair<String, DoubleArray>> {
        val lines = dxf.split("\n")
        val out = ArrayList<Pair<String, DoubleArray>>()
        var entity = ""; var x = 0.0; var y = 0.0; var h = 0.0; var text = ""
        var rotation = 0.0
        fun flush() {
            if (entity == "TEXT" && h > 0.0 && text.isNotEmpty()) {
                val box = if (kotlin.math.abs(rotation - 90.0) < 1.0)
                    doubleArrayOf(x - h, y, x, y + text.length * h * 0.62)
                else doubleArrayOf(x, y, x + text.length * h * 0.62, y + h)
                out.add(text to box)
            }
            text = ""; rotation = 0.0
        }
        var i = 0
        while (i + 1 < lines.size) {
            val code = lines[i].trim(); val v = lines[i + 1].trim()
            i += 2
            when (code) {
                "0" -> { flush(); entity = v }
                "10" -> x = v.toDoubleOrNull() ?: x
                "20" -> y = v.toDoubleOrNull() ?: y
                "40" -> h = v.toDoubleOrNull() ?: h
                "50" -> rotation = v.toDoubleOrNull() ?: rotation
                "1" -> text = v
            }
        }
        flush()
        return out
    }

    private fun overlaps(a: DoubleArray, b: DoubleArray): Boolean =
        a[0] < b[2] && b[0] < a[2] && a[1] < b[3] && b[1] < a[3]

    @Test
    fun `a text written after a dimension does not land inside it`() {
        val dxf = draw {
            addLine2D(0.0, 0.0, 3000.0, 0.0, "DIMENSIONS")
            addDimensionH(0.0, 600.0, 1000.0, "1896.3")
            flushDimensionText(212.5, 100)
            addText(500.0, 1017.2, "138.6", 212.5, "DIMENSIONS")
        }
        val s = boxes(dxf)
        val dimension = s.first { it.first == "1896.3" }.second
        val text = s.first { it.first == "138.6" }.second
        assertTrue(
            "the text must be placed clear of the dimension string: ${dimension.toList()} and ${text.toList()}",
            !overlaps(dimension, text)
        )
    }

    @Test
    fun `a text written after another text does not land inside it`() {
        val dxf = draw {
            addLine2D(0.0, 0.0, 3000.0, 0.0, "DIMENSIONS")
            addText(0.0, 1000.0, "1896.3", 212.5, "DIMENSIONS")
            addText(500.0, 1017.2, "138.6", 212.5, "DIMENSIONS")
        }
        val s = boxes(dxf)
        val first = s.first { it.first == "1896.3" }.second
        val second = s.first { it.first == "138.6" }.second
        assertTrue(
            "the second text must be placed clear of the first: ${first.toList()} and ${second.toList()}",
            !overlaps(first, second)
        )
    }

    @Test
    fun `a text that lands on nothing keeps the position it was given`() {
        val dxf = draw {
            addLine2D(0.0, 0.0, 3000.0, 0.0, "DIMENSIONS")
            addText(0.0, 1000.0, "600", 212.5, "DIMENSIONS")
            addText(2000.0, 1000.0, "250", 212.5, "DIMENSIONS")
        }
        val s = boxes(dxf)
        assertTrue("both strings are written: $s", s.size == 2)
        assertTrue(
            "a string with nothing in its way is not moved: ${s[1].second.toList()}",
            kotlin.math.abs(s[1].second[1] - 1000.0) < 1e-6
        )
    }
}
