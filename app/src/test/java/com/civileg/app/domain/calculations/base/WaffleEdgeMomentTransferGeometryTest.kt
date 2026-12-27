package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The edge column's moment-transfer geometry, ECP 203-2025 6-2-5-7-1, Eq 6-24a and 6-24b.
 *
 * The design path refuses an edge column because "their moment-transfer geometry is not established from the print".
 * It is established now: Fig 6-15 dimensions the three-sided section as (c1 + 0.5d) across and (c2 + d) down, 6-24b
 * gives C_AB, and C_CD follows from the figure's own dimension chain. These are hand values, worked from the printed
 * equations at c1 = c2 = 400 mm and d = 200 mm, so a wrong term or a wrong exponent fails here rather than in a
 * punching check.
 */
class WaffleEdgeMomentTransferGeometryTest {

    private val c1 = 400.0
    private val c2 = 400.0
    private val d = 200.0

    @Test
    fun `C_AB is the Eq 6-24b value`() {
        // leg = 400 + 0.5 x 200 = 500; perimeter = (400 + 200) + 2 x 500 = 1600; C_AB = 500^2 / 1600 = 156.25 mm
        assertEquals(156.25, WaffleHeadCalc.cAbEdgeMm(c1, c2, d), 1e-9)
    }

    @Test
    fun `C_CD is the rest of the section's own dimension`() {
        // The section is (c1 + 0.5d) = 500 mm across; C_CD = 500 - 156.25 = 343.75 mm
        assertEquals(343.75, WaffleHeadCalc.cCdEdgeMm(c1, c2, d), 1e-9)
        assertEquals(500.0, WaffleHeadCalc.cAbEdgeMm(c1, c2, d) + WaffleHeadCalc.cCdEdgeMm(c1, c2, d), 1e-9)
    }

    @Test
    fun `J_cy edge is Eq 6-24a, term by term`() {
        // d(c2+d)C_AB^2          = 200 x 600 x 156.25^2   = 2 929 687 500.000
        // (2/3)d C_CD^3          = 133.333.. x 343.75^3   = 5 415 852 864.583
        // (2/3)d C_AB^3          = 133.333.. x 156.25^3   =   508 626 302.083
        // (1/6)(c1+0.5d)d^3      = 83.333..  x 8 000 000   =   666 666 666.667
        // total                                              = 9 520 833 333.333 mm4
        assertEquals(9_520_833_333.333332, WaffleHeadCalc.jcYEdgeMm4(c1, c2, d), 0.01)
    }

    @Test
    fun `the section's two arms and its J follow the column, not a constant`() {
        // A wider column moves the centroid: c1 = 600 gives leg 700, perimeter 600 + 2 x 700 = 2000,
        // C_AB = 700^2 / 2000 = 245 mm, and C_CD = 700 - 245 = 455 mm.
        assertEquals(245.0, WaffleHeadCalc.cAbEdgeMm(600.0, c2, d), 1e-9)
        assertEquals(455.0, WaffleHeadCalc.cCdEdgeMm(600.0, c2, d), 1e-9)
        // And a deeper slab raises J by more than the depth alone: J(400) < J(250)
        assert(WaffleHeadCalc.jcYEdgeMm4(c1, c2, d) < WaffleHeadCalc.jcYEdgeMm4(c1, c2, 250.0))
    }

    @Test
    fun `the free-edge b0 is the lesser of the three printed terms`() {
        // c2 = 400, y = 300, t = 350, l2 = 6000: c2 + y = 700, c2 + 3t = 1450, l2/2 = 3000 -> 700
        assertEquals(700.0, WaffleHeadCalc.b0EdgeFreeMm(400.0, 300.0, 350.0, 6000.0), 1e-9)
        // A deep y gives way to the thickness term: y = 2500 -> c2 + y = 2900, c2 + 3t = 1450 -> 1450
        assertEquals(1450.0, WaffleHeadCalc.b0EdgeFreeMm(400.0, 2500.0, 350.0, 6000.0), 1e-9)
        // A short span caps both: l2 = 1000 -> l2/2 = 500 -> 500
        assertEquals(500.0, WaffleHeadCalc.b0EdgeFreeMm(400.0, 300.0, 350.0, 1000.0), 1e-9)
    }

    @Test
    fun `the edge transfer puts C_AB on the arm and the two strip widths into gamma`() {
        // c1 = c2 = 400, d = 200, t = 350, y = 300, l2 = 6000: b1 = b2 = 700 (the y term governs in both directions)
        val tr = WaffleHeadCalc.momentTransferYEdge(400.0, 400.0, 200.0, 350.0, 300.0, 6000.0)
        assertEquals(700.0, tr.b1Mm, 1e-9)
        assertEquals(700.0, tr.b2Mm, 1e-9)
        assertEquals(700.0, tr.b0Mm, 1e-9)
        assertEquals(156.25, tr.armMm, 1e-9)                     // C_AB, the edge arm, not half the c1 + d side
        assertEquals(9_520_833_333.333332, tr.jcMm4, 0.01)
        // Equal b1 and b2: gamma_f = 1 / (1 + (2/3) sqrt(1)) = 0.6, so gamma_q = 0.4
        assertEquals(0.6, tr.gammaF, 1e-12)
        assertEquals(0.4, tr.gammaQ, 1e-12)
    }

    @Test
    fun `the production edge head takes the strip width from the slab thickness it is given`() {
        // The path the engine uses: punchingEdgeWithTransfer receives the rib spacing AND the slab thickness, and it is
        // the thickness the figure's 3t term wants. With a 2500 mm free-edge distance the thickness term governs:
        // c2 + 3t = 400 + 3 x 350 = 1450 mm. The reading this replaces passed the rib spacing into that slot,
        // 400 + 3 x 600 = 2200, and 2200 is the larger strip.
        val hp = WaffleHeadCalc.punchingEdgeWithTransfer(
            fcu = 30.0, headSizeMm = 1000.0, columnMm = 400.0, ribSpacingMm = 600.0,
            totalDepthMm = 350.0, ruKn = 1200.0, wuKnM2 = 12.0, momentKnM = 100.0,
            l2Mm = 6000.0, placement = ColumnPlacement(ColumnPosition.EDGE, 2500.0)
        )
        assertEquals(1450.0, hp.transfer.b0Mm, 1e-9)
    }

    @Test
    fun `an unequal pair moves gamma off the equal-pair value and keeps the smaller b0`() {
        // c1 = 600, c2 = 400, y = 300, t = 350, l2 = 6000: b1 = 700 (c2 + y), b2 = 900 (c1 + y)
        val tr = WaffleHeadCalc.momentTransferYEdge(600.0, 400.0, 200.0, 350.0, 300.0, 6000.0)
        assertEquals(700.0, tr.b1Mm, 1e-9)
        assertEquals(900.0, tr.b2Mm, 1e-9)
        assertEquals(700.0, tr.b0Mm, 1e-9)
        // gamma_f = 1 / (1 + (2/3) sqrt(700/900))
        val expected = 1.0 / (1.0 + (2.0 / 3.0) * Math.sqrt(700.0 / 900.0))
        assertEquals(expected, tr.gammaF, 1e-12)
        assertEquals(1.0 - expected, tr.gammaQ, 1e-12)
    }
}
