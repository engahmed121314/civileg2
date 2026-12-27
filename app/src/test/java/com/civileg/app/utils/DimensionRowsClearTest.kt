// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A dimension row that is too tight for its own text is pushed out; a row that already clears does not move.
 *
 * The paper floor raises a dimension string to 2.125 mm on a 1:100 sheet - 212.5 model units - while the row pitches
 * the call sites pass (250, 300, 320) were chosen when the text printed at about 1 mm. A string sits one DIMGAP above
 * its line and is one text height tall, so the next line needs 1.5 x t of room or it is drawn through the string.
 */
class DimensionRowsClearTest {

    private fun draw(block: DxfExporter.() -> Unit): String = DxfExporter().renderToString(DxfDrawable { ex -> ex.block() })

    /** The base of every horizontal DIMENSION entity: the y its dimension line sits at. */
    private fun horizontalBases(dxf: String): List<Double> {
        val lines = dxf.split("\n")
        val out = ArrayList<Double>()
        var i = 0
        var entity = ""
        var y: Double? = null
        while (i + 1 < lines.size) {
            val code = lines[i].trim(); val v = lines[i + 1].trim()
            i += 2
            when (code) {
                "0" -> {
                    if (entity == "DIMENSION") y?.let { out.add(it) }
                    entity = v; y = null
                }
                "20" -> if (entity == "DIMENSION") y = v.toDoubleOrNull()
            }
        }
        if (entity == "DIMENSION") y?.let { out.add(it) }
        return out
    }

    /** 212.5 model units of text at 1:100: the spacing the flush would pick from a 212.5 unit gap, above the 200 floor. */
    private val t = 212.5

    @Test
    fun twoRowsCloserThanTheirTextArePushedApart() {
        val dxf = draw {
            addLine2D(0.0, 0.0, 3000.0, 0.0, "DIMENSIONS")
            addDimensionH(0.0, 3000.0, 1000.0, "3000")
            addDimensionH(0.0, 3000.0, 1250.0, "3000")
            flushDimensionText(t, 100)
        }
        val bases = horizontalBases(dxf).sorted()
        assertEquals("two dimensions, two rows", 2, bases.size)
        val gap = bases[1] - bases[0]
        // The spacing cap halves a 250 gap to 125, the 2.0 mm floor at 1:100 raises the text back to 200, and 1.5 x 200
        // is 300 - more room than the rows have. That is the real shape of the defect: the floor outruns the pitch.
        val floorHeight = 2.0 * 100
        assertTrue("rows 250 apart must be pushed to 1.5 x 200 = 300 apart, were $gap", gap >= 1.5 * floorHeight - 1e-6)
        // The lower row does not move: only the tight pair's outer row is pushed, by the smallest amount that clears.
        assertEquals("the inner row keeps its own position", 1000.0, bases[0], 1e-6)
        assertEquals("the outer row moves to exactly the pitch", 1000.0 + 1.5 * (2.0 * 100), bases[1], 1e-6)
    }

    @Test
    fun aSheetWhoseRowsAlreadyClearDoesNotMove() {
        val dxf = draw {
            addLine2D(0.0, 0.0, 3000.0, 0.0, "DIMENSIONS")
            addDimensionH(0.0, 3000.0, 1000.0, "3000")
            addDimensionH(0.0, 3000.0, 2000.0, "3000")
            flushDimensionText(t, 100)
        }
        val bases = horizontalBases(dxf).sorted()
        assertEquals("the rows are a thousand apart and stay where the builder put them", listOf(1000.0, 2000.0), bases)
    }

    @Test
    fun aLineDrawnThroughATextIsPushedOutOfIt() {
        val dxf = draw {
            // A string sitting exactly where the dimension line would be drawn.
            addText(0.0, 1000.0, "1080", 100.0, "DIMENSIONS")
            addDimensionH(0.0, 3000.0, 1000.0, "3000")
            flushDimensionText(t, 100)
        }
        val base = horizontalBases(dxf).single()
        // The element line is at 1060 and the string occupies 1000..1100, so the line at 1000 is pushed away from the
        // element - downward - until it is out of the box.
        assertTrue("the line at 1000 runs through the string's box and must move, it stayed at $base", base < 1000.0 - 1e-6)
        assertTrue("it must be clear of the box, whose top edge is 1100: $base", base <= 1000.0 - 0.5 * t + 1e-6 || base >= 1100.0)
    }
}
