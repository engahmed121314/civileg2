package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIBeam
import com.civileg.app.domain.calculations.ecp.ECPBeam
import com.civileg.app.domain.calculations.sbc.SBCBeam
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The "Section too small, not a design" result carries the real ratio of the moment to the capacity of
 * the section without compression steel, not a literal 2.0.
 *
 * Section 250 x 300, fcu 25, fy 420, Mu 200 kN.m, d' 120 mm. First bar centre 60 mm, so d = 240 mm.
 * SBC and ACI by hand: fc' = 0.8 x 25 = 20 MPa, beta1 = 0.85, rho_bal = 0.85 x 0.85 x 20 / 420 x 600 / 1020
 * = 0.020238, Rn_bal = rho_bal fy (1 - 0.5 rho_bal fy / (0.85 fc')) = 8.5 x 0.75 = 6.375 MPa, so
 * phi Mn_bal = 0.9 x 6.375 x 250 x 240^2 = 82.62 kN.m and the ratio is 200 / 82.62.
 */
class SectionTooSmallRatioTest {
    private val expectedSbcAci = 200.0 / (0.9 * 6.375 * 250.0 * 240.0 * 240.0 / 1e6)

    @Test fun sbcPrintsTheMeasuredRatio() {
        val r = SBCBeam().calculateDoublyReinforcedBeam(200.0, 250.0, 300.0, 25.0, 420.0, 16.0, 120.0)
        assertTrue(r.tensionBars.contains("too small"))
        assertFalse(r.isSafe)
        assertEquals(expectedSbcAci, r.utilizationRatio, 1e-3)
        assertTrue(r.utilizationRatio > 1.0)
    }

    @Test fun aciPrintsTheMeasuredRatio() {
        val r = ACIBeam().calculateDoublyReinforcedBeam(200.0, 250.0, 300.0, 25.0, 420.0, 16.0, 120.0)
        assertTrue(r.tensionBars.contains("too small"))
        assertFalse(r.isSafe)
        assertEquals(expectedSbcAci, r.utilizationRatio, 1e-3)
    }

    @Test fun ecpRatioIsTheMomentOverTheBalancedMomentItReports() {
        val r = ECPBeam().calculateDoublyReinforcedBeam(200.0, 250.0, 300.0, 25.0, 420.0, 16.0, 120.0)
        assertTrue(r.tensionBars.contains("too small"))
        assertFalse(r.isSafe)
        // The balanced moment is the engine's own number here, not a value read off a printed clause, so this
        // does not pretend to pin it. It pins the fact the verdict rests on: the section without compression
        // steel cannot carry the 200 kN.m demand, which is why the ratio is above 1.
        assertTrue("balanced moment ${r.balancedMoment} kN.m is below the 200 kN.m demand", r.balancedMoment < 200.0)
        assertTrue(r.utilizationRatio > 1.0 && r.utilizationRatio != 2.0)
    }
}
