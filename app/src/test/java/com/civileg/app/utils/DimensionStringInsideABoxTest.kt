// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A dimension string that would land wholly inside a placed box is moved out of it.
 *
 * The queue avoids the four EDGES of every box already on the sheet, and a segment test cannot see a box that sits
 * entirely inside another: nothing crosses an edge, so every position in the search reports clear. On the slab sheet
 * that put '138.6' inside the box of '1896.3' at the same text height - one string drawn on another - with the search
 * reporting the position as free. The same blindness made a line look clear of a string it ran straight through.
 */
class DimensionStringInsideABoxTest {

    private fun draw(block: DxfExporter.() -> Unit): String = DxfExporter().renderToString(DxfDrawable { ex -> ex.block() })

    /** Every TEXT on the sheet: its box, as x0, y0, x1, y1. */
    private fun textBoxes(dxf: String): List<DoubleArray> {
        val lines = dxf.split("\n")
        val out = ArrayList<DoubleArray>()
        var entity = ""; var x = 0.0; var y = 0.0; var h = 0.0; var text = ""
        var i = 0
        fun flush() {
            if (entity == "TEXT" && h > 0.0 && text.isNotEmpty()) {
                out.add(doubleArrayOf(x, y, x + text.length * h * 0.62, y + h))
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
    fun aStringThatWouldLandInsideAPlacedBoxIsMovedOut() {
        val dxf = draw {
            // A box the sheet itself draws: 1000..11168 in x, 1000..1400 in y at 400 model mm.
            addText(1000.0, 1000.0, "THE SHEET WRITES THIS LINE OF TEXT ACROSS", 400.0, "TEXT")
            addDimensionH(0.0, 3000.0, 1000.0, "1000")
            flushDimensionText(212.5, 100)
        }
        val boxes = textBoxes(dxf)
        assertTrue("the sheet text and the dimension string are both written: $boxes", boxes.size == 2)
        val sheetText = boxes.maxByOrNull { it[2] - it[0] }!!
        val dimensionString = boxes.minByOrNull { it[2] - it[0] }!!
        assertTrue(
            "the dimension string must not be drawn inside the sheet's own box: string $dimensionString, box $sheetText",
            !overlaps(dimensionString, sheetText)
        )
    }

    @Test
    fun aStringWithRoomDoesNotMove() {
        val dxf = draw {
            addLine2D(0.0, 0.0, 3000.0, 0.0, "DIMENSIONS")
            addDimensionH(0.0, 1000.0, 5000.0, "1000")
            flushDimensionText(212.5, 100)
        }
        val boxes = textBoxes(dxf)
        val string = boxes.single()
        // With nothing on the sheet to avoid, the string stays where drafting puts it: centred on the dimension line,
        // one gap above it.
        // One DIMGAP (0.5 t) above the line and no push: 5000 + 106.25 at t = 212.5.
        assertTrue("the string keeps its drafting position: $string", string[1] > 5000.0 && string[1] <= 5000.0 + 1.5 * 212.5)
    }
}
