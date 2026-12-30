package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The waffle drawing's column: the column the design stamped is drawn at the width the design stamped.
 *
 * The defect: the drawing raised anything under 200 mm to 200 and cut anything wider than 70% of the solid head down
 * to that share, so the sheet printed a support that was not the one analysed - wider at the bottom end, narrower at
 * the top - and the punching perimeter drawn around it followed the invented width.
 */
class WaffleColumnGeometryTest {

    private fun drawn(mm: Double) = WaffleColumnGeometry.drawnColumnMm(mm)

    @Test
    fun `a declared column is drawn at the width the design used`() {
        assertEquals(150.0, drawn(150.0), 1e-9)
        assertEquals(200.0, drawn(200.0), 1e-9)
        assertEquals(600.0, drawn(600.0), 1e-9)
        assertEquals(1200.0, drawn(1200.0), 1e-9)
    }

    @Test
    fun `no legibility floor widens a declared column`() {
        // The drawing raised every column under 200 mm to 200. 150 and 90 are the design's answers.
        assertEquals(150.0, drawn(150.0), 1e-9)
        assertEquals(90.0, drawn(90.0), 1e-9)
    }

    @Test
    fun `a column wider than the solid head is not cut down to the head`() {
        // The drawing cut the column to 0.7 x head, so 600 under a 400 mm head was drawn at 280.
        val head = WaffleHeadGeometry.headMm(400.0, 600.0, 150.0, 6000.0, 7500.0)
        assertEquals(400.0, head, 1e-9)
        assertEquals(600.0, drawn(600.0), 1e-9)
        assertTrue(
            "a column wider than its head must stay wider than its head",
            drawn(600.0) / head > 1.0
        )
    }

    @Test
    fun `an undeclared column is not drawn`() {
        assertEquals(0.0, drawn(0.0), 1e-9)
        assertEquals(0.0, drawn(-50.0), 1e-9)
    }

    @Test
    fun `the drawing reads that rule and rewrites no column width itself`() {
        val src = java.io.File(
            "src/main/java/com/civileg/app/ui/compose/components/drawings/ProfessionalWaffleSlabDrawing.kt"
        ).readText()
        assertTrue(
            "the drawing still coerces the column width before drawing it",
            !src.contains("columnWidth.coerceInMin(200.0")
        )
        assertTrue(
            "the drawing does not read the column rule",
            src.contains("WaffleColumnGeometry")
        )
    }
}
