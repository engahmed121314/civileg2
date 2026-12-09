package com.civileg.app.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A column whose design set no tie spacing draws no tie level and schedules no tie.
 *
 * This sheet used to clamp the incoming spacing with coerceAtLeast(50.0), so a zero arrived as a 50 mm tie spacing and
 * was printed as the design's own ("TIES @ 50"). That is the same defect as the substituted 200 mm it replaced: a
 * number the design never chose, printed as if it had. The branch is now no spacing, no drawing of that thing.
 */
class ColumnSheetZeroTieSpacingTest {

    private fun region(d: DxfDrawable): String {
        val dxf = DxfExporter().renderToString(d)
        val s = dxf.indexOf("2\nENTITIES")
        return dxf.substring(s, dxf.indexOf("0\nENDSEC\n", s))
    }

    private fun columnSheet(tieSpacingMm: Double, part: Int): String = region(
        ElementDxfDrawings.columnSheet(
            title = "C1", widthMm = 400.0, depthMm = 600.0, heightMm = 3000.0, coverMm = 40.0,
            barDiaMm = 16.0, barCount = 8, tieDiaMm = 10.0, tieSpacingMm = tieSpacingMm,
            fyMpa = 360.0, part = part
        )
    )

    @Test
    fun zeroTieSpacingPrintsNoTieSpacingAndNoFabricatedFifty() {
        val r = columnSheet(0.0, part = 0)
        // The old clamp printed this line with 50 in it. Neither 50 nor the label may appear.
        assertFalse("a sheet with no designed tie spacing must not label ties", r.contains("TIES @"))
        assertFalse("no substituted 50 mm spacing may be printed", r.contains("TIES @ 50"))
        // No tie volume note: it divides by the spacing.
        assertFalse("tie volume note needs a spacing", r.contains("tie volume per metre"))
        assertFalse("a zero spacing must not reach the note as Infinity", r.contains("Infinity"))
        assertFalse("a zero spacing must not reach the note as NaN", r.contains("NaN"))
    }

    @Test
    fun zeroTieSpacingSchedulesNoTieBar() {
        // Part 3 is the bar shapes and schedule alone. The tie shape's own basis line carries its count and spacing,
        // so its absence is what says no tie was scheduled.
        val r = columnSheet(0.0, part = 3)
        assertFalse("no tie bar is scheduled when the design set no tie spacing", r.contains("ties = 3000 /"))
        assertFalse(r.contains("Infinity"))
        assertFalse(r.contains("NaN"))
    }

    @Test
    fun aDesignedTieSpacingStillPrintsAndSchedules() {
        // The guard must not swallow a real spacing: the same sheet at 200 mm still labels and schedules the tie.
        val full = columnSheet(200.0, part = 0)
        assertTrue(full.contains("TIES @ 200"))
        assertTrue(full.contains("tie volume per metre"))
        assertFalse(full.contains("Infinity"))
        val section = columnSheet(200.0, part = 2)
        assertTrue("the tie is labelled at a designed spacing", section.contains("TIE \u00D810 @ 200"))
        val shapes = columnSheet(200.0, part = 3)
        assertTrue("the tie bar is scheduled at a designed spacing", shapes.contains("ties = 3000 / 200"))
    }
}
