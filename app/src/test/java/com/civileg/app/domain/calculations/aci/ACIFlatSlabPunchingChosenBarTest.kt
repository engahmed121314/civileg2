package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.FlatSlabResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 22.6.2.1: d for two-way shear is the average of the effective depths in the two orthogonal directions, so the
 * punching depth belongs to the bars the design chose, not to a nominal one. These tests pin that: the perimeter the
 * result reports is checked against the bars the same result reports, and one case is hand-calculated whose chosen
 * bars are not phi12, which is the case the nominal bar got wrong.
 *
 * The convention, in the engine's own terms: X column-strip top steel is the upper layer (h - cover - dbX/2), Y top
 * steel sits one bar below it (h - cover - dbX/2 - dbY), and the average of the two is h - cover - (dbX + dbY)/2.
 */
class ACIFlatSlabPunchingChosenBarTest {
    private val engine = ACIFlatSlab()

    /** An interior column's critical perimeter is 4 (c + d), so bo carries back the d the check ran on. */
    private fun punchingD(r: FlatSlabResult, column: Double) = r.punchingPerimeter / 4.0 - column

    private fun topBars(r: FlatSlabResult): Pair<Double, Double> =
        r.columnStripTopRebar.diameter.toDouble() to r.columnStripTopRebarY!!.diameter.toDouble()

    @Test
    fun punchingDepthIsTheAverageOfTheChosenTopBars() {
        // Four panels whose chosen bars differ, so a formula that hardcodes one bar cannot pass all four.
        val inputs = listOf(
            FlatSlabInput(),
            FlatSlabInput(liveLoad = 12.0),
            FlatSlabInput(slabThickness = 180.0, lx = 7000.0, ly = 8000.0, liveLoad = 5.0),
            FlatSlabInput(fy = 500.0)
        )
        for (input in inputs) {
            val r = engine.design(input)
            val (dbX, dbY) = topBars(r)
            assertEquals(input.slabThickness - input.clearCover - (dbX + dbY) / 2.0, punchingD(r, input.columnWidth), 1e-6)
        }
    }

    @Test
    fun heavyPanel_handCalc() {
        // Live 12 kN/m2 on the default 6.0 x 7.5 m, h 250, 400 x 400 panel, f'c 30, fy 400: the column-strip top bars
        // come out phi18 in X and phi20 in Y, so d = 250 - 25 - (18 + 20)/2 = 206 mm, not 250 - 25 - 12 = 213 mm.
        // Section (22.6.4.1 a, d/2 from the column face): b1 = b2 = 400 + 206 = 606 mm, bo = 4 x 606 = 2424 mm,
        //   bo d = 499,344 mm2. beta = 1, alpha_s = 40, sqrt(f'c) = 5.477:
        //   vc = min(0.33 x 5.477 = 1.807; 0.17 (1 + 2) x 5.477 = 2.793; 0.083 (2 + 40 x 206/2424) x 5.477 = 2.455) = 1.807 MPa
        //   phi Vc = 0.75 x 1.807 x 499,344 = 677.0 kN.
        val input = FlatSlabInput(liveLoad = 12.0)
        val r = engine.design(input)
        assertEquals(18.0, topBars(r).first, 0.0)
        assertEquals(20.0, topBars(r).second, 0.0)
        assertEquals(206.0, punchingD(r, input.columnWidth), 1e-6)
        assertEquals(2424.0, r.punchingPerimeter, 1e-6)
        assertEquals(677.0, r.punchingShearVc, 677.0 * 0.005)
        assertFalse(r.punchingShearOk)
    }

    @Test
    fun defaultPanel_theNominalBarWouldGiveAnotherPerimeter() {
        // What this row removed: h - cover - 12 = 213 mm put bo at 2452 mm and phi Vc at 707.8 kN. The chosen bars
        // (phi12 in X, phi14 in Y) give d = 212 mm, bo = 2448 mm, phi Vc = 703.5 kN.
        val r = engine.design(FlatSlabInput())
        assertEquals(2448.0, r.punchingPerimeter, 1e-6)
        assertNotEquals(2452.0, r.punchingPerimeter, 1e-6)
        assertEquals(703.5, r.punchingShearVc, 703.5 * 0.005)
    }

    @Test
    fun dropPanelOuterSectionUsesTheSlabChosenBar() {
        // The section outside the drop sits in the slab, so its d is the slab's own: both directions choose phi10,
        // d = 250 - 25 - 10 = 215 mm, bo = 4 (2000 + 215) = 8860 mm, phi Vc = 0.75 x 1.3505 x 8860 x 215 = 1929.4 kN.
        val input = FlatSlabInput(lx = 6000.0, ly = 6000.0, dropThickness = 100.0, dropSizeX = 2000.0, dropSizeY = 2000.0)
        val r = engine.design(input)
        assertEquals(10.0, topBars(r).first, 0.0)
        assertEquals(10.0, topBars(r).second, 0.0)
        val outer = r.safetyChecks.first { it.name == "Punching outside drop panel" }
        assertEquals(1929.4, outer.limit, 1929.4 * 0.005)
        assertTrue(outer.passed)
    }

    @Test
    fun standaloneCheckKeepsTheNominalBarAndSaysSo() {
        // The interface method takes no bar, so it keeps the nominal phi12: d = 250 - 25 - 12 = 213 mm,
        // bo = 4 (400 + 213) = 2452 mm. Pinned here so the difference between the two paths is visible, not accidental.
        val p = engine.checkPunchingShear(
            vu = 700.0, fcu = 30.0, fy = 400.0, slabThickness = 250.0, dropThickness = 0.0,
            columnWidth = 400.0, columnDepth = 400.0, cover = 25.0
        )
        assertEquals(213.0, p.d, 1e-6)
        assertEquals(2452.0, p.bo, 1e-6)
    }
}
