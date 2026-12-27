// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The waffle drawing's solid head: the design's stamped head is drawn as stamped, and the 400 mm floor belongs only
 * to the head the drawing has to derive when no design stamped one.
 *
 * The defect: the drawing floored both branches at 400, so a design whose void layout left a 250 mm solid edge was
 * drawn at 400 - the page overruling the design with a minimum no clause states.
 */
class WaffleHeadGeometryTest {

    private fun head(stamped: Double, spacing: Double = 600.0, width: Double = 150.0, lx: Double = 6000.0, ly: Double = 7500.0) =
        WaffleHeadGeometry.headMm(stamped, spacing, width, lx, ly)

    @Test
    fun `a stamped head below the drawing floor is drawn as stamped`() {
        // The engine's head is the solid edge its void layout leaves, stated minimum 250 mm. 250 is the design's
        // answer and the drawing has no business raising it.
        assertEquals(250.0, head(250.0), 1e-9)
        assertEquals(399.0, head(399.0), 1e-9)
    }

    @Test
    fun `a stamped head is drawn as stamped above the floor too`() {
        assertEquals(800.0, head(800.0), 1e-9)
        assertEquals(1250.0, head(1250.0), 1e-9)
    }

    @Test
    fun `with no stamp the head comes from the rib grid and keeps the floor`() {
        // 600 + 150 = 750, above the floor.
        assertEquals(750.0, head(0.0), 1e-9)
        // 200 + 100 = 300, below it, so the drawing's own floor applies to its own derived number.
        assertEquals(400.0, head(0.0, spacing = 200.0, width = 100.0), 1e-9)
    }

    @Test
    fun `a head wider than the panel is bounded by the panel`() {
        // 0.45 x 6000 = 2700 on this panel.
        assertEquals(2700.0, head(5000.0), 1e-9)
        assertEquals(2700.0, head(0.0, spacing = 5000.0, width = 1000.0), 1e-9)
    }

    @Test
    fun `the drawing reads that rule and no longer floors a stamped head itself`() {
        val src = java.io.File("src/main/java/com/civileg/app/ui/compose/components/drawings/ProfessionalWaffleSlabDrawing.kt").readText()
        assertTrue(
            "the drawing still floors the head at 400 where it draws it",
            !src.contains(".coerceInMin(400.0")
        )
        assertTrue(
            "the drawing does not read the head rule",
            src.contains("WaffleHeadGeometry")
        )
    }
}
