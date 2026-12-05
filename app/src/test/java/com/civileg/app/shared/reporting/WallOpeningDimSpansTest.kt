package com.civileg.app.shared.reporting

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Numeric check of the two horizontal dimensions under the wall-opening elevation (the same layout and span
 * functions generateWallOpeningDrawing draws from). Hand-traced for L = 1800, H = 3000, opening 600 x 2000
 * at 400 from the left end: sc = min(560/1800, 238/3000) = 0.079333, wall width 142.8 px, wall left
 * 60 + (560 - 142.8) / 2 = 268.6, opening left 268.6 + 400 * 0.079333 = 300.333.
 */
class WallOpeningDimSpansTest {
    private val eps = 0.01f

    private fun layout(offset: Double) = PdfDrawingGenerator.wallOpeningElevationLayout(1800.0, 3000.0, 600.0, 2000.0, 0.0, offset)

    @Test
    fun offsetDimensionRunsWallLeftToOpeningLeftOnly() {
        val lay = layout(400.0)
        val s = PdfDrawingGenerator.wallOpeningDimSpans(lay, 400.0, 1800.0)
        assertEquals(268.6f, s.offsetX1, eps)
        assertEquals(300.333f, s.offsetX2, eps)
        assertEquals(lay.wL, s.offsetX1, 0f)
        assertEquals(lay.oL, s.offsetX2, 0f)
        // its length in drawing units is the offset, not the wall
        assertEquals(400.0, ((s.offsetX2 - s.offsetX1) / lay.sc).toDouble(), 0.5)
        assertEquals("400 mm", s.offsetLabel)
    }

    @Test
    fun lengthDimensionRunsWholeWall() {
        val lay = layout(400.0)
        val s = PdfDrawingGenerator.wallOpeningDimSpans(lay, 400.0, 1800.0)
        assertEquals(268.6f, s.lengthX1, eps)
        assertEquals(411.4f, s.lengthX2, eps)
        assertEquals(1800.0, ((s.lengthX2 - s.lengthX1) / lay.sc).toDouble(), 0.5)
        assertEquals("L = 1800 mm", s.lengthLabel)
        assertTrue(s.offsetX2 < s.lengthX2)
    }

    @Test
    fun flushOpeningGivesZeroLengthOffsetNotWallLength() {
        val lay = layout(0.0)
        val s = PdfDrawingGenerator.wallOpeningDimSpans(lay, 0.0, 1800.0)
        assertEquals(s.offsetX1, s.offsetX2, eps)
        assertEquals("0 mm", s.offsetLabel)
    }
}
