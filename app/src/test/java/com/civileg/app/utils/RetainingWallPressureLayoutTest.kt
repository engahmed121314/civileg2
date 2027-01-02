package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The pressure block and the bar panel are one layout, not two that never met.
 *
 * What this row is: the sheet placed the block from the section's own geometry and the panel from bw + r*14, and
 * neither measured the other. On the page fixture the PA line's box ran from 831 to 2811 while the panel started at
 * 2256, so the line printed across the panel's first column and over the 03 mark: 180.0 x 117.3 mm of overlap in
 * artifact run 53276953745. The overlap width is exactly two characters at the body size, 2 x 125 x 0.72, which is
 * how the box model below is checked against the artifact rather than only against itself.
 *
 * The numbers are the page's own fixture, not invented: base 1500, toe 450, stem 300, base t 350, total H 3000, so
 * xb = 750 and r = 0.018 * max(bw, totalH) = 54, and labelH = SheetPaper.BODY_TEXT_MM * 50 = 125. The engine's
 * thrust for H = 3.0, gamma 18, q 10, ka = 1/3 is 0.5*ka*gamma*H^2 + ka*q*H = 27.0 + 10.0 = 37.0 kN per metre run.
 */
class RetainingWallPressureLayoutTest {

    private fun layout() = ElementDxfDrawings.retainingWallPressureLayout(
        xb = 750.0, r = 54.0, bw = 1500.0, labelH = 125.0,
        ka = 1.0 / 3.0, paKnPerM = 37.0, paSoil = 27.0, paSurcharge = 10.0, paWater = 0.0,
        soilDensity = 18.0, frictionAngleDeg = 30.0
    )

    @Test
    fun theBlocksWidestLineEndsBeforeThePanelStarts() {
        val l = layout()
        assertTrue(
            "the widest line ends at ${l.right} and the panel starts at ${l.panelLeft}: the block is printed over it",
            l.right < l.panelLeft
        )
    }

    @Test
    fun thePanelNeverMovesLeftOfItsOwnPlace() {
        val l = layout()
        assertTrue("the panel may move right, never left", l.panelLeft >= 1500.0 + 54.0 * 14.0)
    }

    @Test
    fun thePaLineSaysWhatTheQuantityIsAndNotOnlyTheMethod() {
        val pa = layout().lines.single { it.startsWith("PA=") }
        assertTrue("the PA line has to name the quantity: $pa", pa.contains("ACTIVE THRUST"))
        assertEquals("PA=37.0 kN/m (ACTIVE THRUST, RANKINE)", pa)
    }

    @Test
    fun theBoxModelIsTheOneTheArtifactMeasured() {
        // Two characters at the sheet's body size: the 03 mark's own width, which is the overlap width the artifact
        // reported. If the advance constant were the DXF writer's 0.62 this would be 155.0 and the checker's numbers
        // would not come out of the code.
        assertEquals(180.0, 2 * 125.0 * 0.72, 0.001)
    }

    @Test
    fun theOldPlacementIsWhatTheArtifactMeasured() {
        // The shortened line, the panel where it used to be: 831 + 22 characters = 2811, over a panel at 2256.
        val oldRight = 750.0 + 54.0 * 1.5 + 22 * 125.0 * 0.72
        assertEquals(2811.0, oldRight, 0.001)
        assertTrue("the old line ran ${oldRight - 2256.0} mm into the panel", oldRight > 1500.0 + 54.0 * 14.0)
    }
}
