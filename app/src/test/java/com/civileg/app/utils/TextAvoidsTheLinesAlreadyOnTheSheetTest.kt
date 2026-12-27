// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A string is placed clear of the lines already drawn, not only of the strings.
 *
 * The register of drawn lines skipped the DIMENSIONS layer, on the reasoning that those are dimension lines. But a sheet
 * draws its own lines on that layer too, and the lint found them crossing strings on two sheets:
 *
 *   strap footing   line 8994.2857,4321.2245 -> 11394.2857,4321.2245 crosses '1080' at 9939.2857,4221.3717, h 212.5
 *                   line 8994.2857,3833.8776 -> 11394.2857,3833.8776 crosses '1680' at 9939.2857,3734.3184
 *   footing sheet   line 1150.0,2137.5 -> 1150.0,2746.3 crosses '300' at 617.5,2300.0, h 425.0
 *
 * A line is ink on the paper whichever layer it is on, and the two cases are different shapes: a horizontal line is
 * cleared by moving the string up or down, a vertical one only by moving it across. So the placement tries the given
 * position, then one 0.6 x height step up and down, then the same sideways, and keeps the first that is clear.
 */
class TextAvoidsTheLinesAlreadyOnTheSheetTest {

    private fun draw(block: DxfExporter.() -> Unit): String =
        DxfExporter().renderToString(DxfDrawable { ex -> ex.block() })

    private class Placed(val text: String, val box: DoubleArray)

    private fun placed(dxf: String): List<Placed> {
        val lines = dxf.split("\n")
        val out = ArrayList<Placed>()
        var entity = ""; var x = 0.0; var y = 0.0; var h = 0.0; var text = ""; var rotation = 0.0
        fun flush() {
            if (entity == "TEXT" && h > 0.0 && text.isNotEmpty()) {
                val box = if (kotlin.math.abs(rotation - 90.0) < 1.0)
                    doubleArrayOf(x - h, y, x, y + text.length * h * 0.62)
                else doubleArrayOf(x, y, x + text.length * h * 0.62, y + h)
                out.add(Placed(text, box))
            }
            text = ""; rotation = 0.0
        }
        var i = 0
        while (i + 1 < lines.size) {
            val code = lines[i].trim(); val v = lines[i + 1].trim(); i += 2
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

    /** Does the segment touch the inside of the box? A line along an edge is a frame, not a strike-through. */
    private fun crosses(seg: DoubleArray, b: DoubleArray): Boolean {
        val (x1, y1, x2, y2) = listOf(seg[0], seg[1], seg[2], seg[3])
        val inside = { px: Double, py: Double -> px > b[0] && px < b[2] && py > b[1] && py < b[3] }
        if (inside(x1, y1) || inside(x2, y2)) return true
        // A line that passes right through without an endpoint inside: horizontal through the box, or vertical.
        if (kotlin.math.abs(y1 - y2) < 1e-9) return y1 > b[1] && y1 < b[3] && kotlin.math.min(x1, x2) < b[2] && kotlin.math.max(x1, x2) > b[0]
        if (kotlin.math.abs(x1 - x2) < 1e-9) return x1 > b[0] && x1 < b[2] && kotlin.math.min(y1, y2) < b[3] && kotlin.math.max(y1, y2) > b[1]
        return false
    }

    @Test
    fun `the strap footing's two lines do not run through their strings`() {
        val top = doubleArrayOf(8994.2857, 4321.2245, 11394.2857, 4321.2245)
        val lower = doubleArrayOf(8994.2857, 3833.8776, 11394.2857, 3833.8776)
        val dxf = draw {
            addLine2D(top[0], top[1], top[2], top[3], "DIMENSIONS")
            addLine2D(lower[0], lower[1], lower[2], lower[3], "DIMENSIONS")
            addText(9939.2857, 4221.3717, "1080", 212.5, "DIMENSIONS")
            addText(9939.2857, 3734.3184, "1680", 212.5, "DIMENSIONS")
        }
        val s = placed(dxf)
        val first = s.first { it.text == "1080" }
        val second = s.first { it.text == "1680" }
        assertTrue("the line must not run through '1080': ${first.box.toList()}", !crosses(top, first.box))
        assertTrue("the line must not run through '1680': ${second.box.toList()}", !crosses(lower, second.box))
    }

    @Test
    fun `a vertical line is cleared across, not up`() {
        val line = doubleArrayOf(1150.0, 2137.5, 1150.0, 2746.3)
        val dxf = draw {
            addLine2D(line[0], line[1], line[2], line[3], "DIMENSIONS")
            addText(617.5, 2300.0, "300", 425.0, "DIMENSIONS")
        }
        val s = placed(dxf)
        val note = s.first { it.text == "300" }
        assertTrue("the vertical line must not run through '300': ${note.box.toList()}", !crosses(line, note.box))
    }

    @Test
    fun `a line that only clips the top of a box does not move the string`() {
        // The column sheet's shape: '75' at 7383.7,1921.1, h 212.5, and a line that clips the top of its box by
        // 3.6 mm - under the 8 mm floor, so not a strike-through, and the string keeps its position. A step down
        // WOULD clear it, which is what makes this a real test: the old code took that step, and taking it moves a
        // string the gate never complained about.
        val dxf = draw {
            addLine2D(6800.0, 2130.0, 9400.0, 2130.0, "DIMENSIONS")
            addText(7383.7, 1921.1, "75", 212.5, "DIMENSIONS")
        }
        val s = placed(dxf)
        assertTrue(
            "a clipped margin is not a crossing: ${s.first().box.toList()}",
            kotlin.math.abs(s.first().box[1] - 1921.1) < 1e-6
        )
    }

    @Test
    fun `a line along a box's top edge frames it and the string stays`() {
        // The footing sheet's shape: '850' at 1192.5,2937.5, h 425, and a line at y 3362.5 - exactly its top edge.
        val dxf = draw {
            addLine2D(0.0, 3362.5, 2000.0, 3362.5, "DIMENSIONS")
            addText(1192.5, 2937.5, "850", 425.0, "DIMENSIONS")
        }
        val s = placed(dxf)
        assertTrue(
            "a line along the edge is a frame, not a strike-through: ${s.first().box.toList()}",
            kotlin.math.abs(s.first().box[1] - 2937.5) < 1e-6
        )
    }

    @Test
    fun `a string with no line through it does not move`() {
        val dxf = draw {
            addLine2D(0.0, 500.0, 3000.0, 500.0, "DIMENSIONS")
            addText(1000.0, 900.0, "1000", 212.5, "DIMENSIONS")
        }
        val s = placed(dxf)
        assertTrue("the string keeps the position it was given: ${s.first().box.toList()}", kotlin.math.abs(s.first().box[1] - 900.0) < 1e-6)
    }
}
