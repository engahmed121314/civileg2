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
 * Section 250 x 300, f'c 25 as entered (no 0.8 cube-to-cylinder factor), fy 420, Mu 200 kN.m, d' 120 mm.
 * First bar centre 60 mm, so d = 240 mm. SBC and ACI by hand: beta1 = 0.85,
 * rho_bal = 0.85 x 0.85 x 25 / 420 x 600 / 1020 = 0.025297,
 * Rn_bal = rho_bal fy (1 - 0.5 rho_bal fy / (0.85 fc')) = 10.625 x 0.75 = 7.969 MPa, so
 * phi Mn_bal = 0.9 x 7.969 x 250 x 240^2 = 103.27 kN.m and the ratio is 200 / 103.27 = 1.937.
 * At the old convention fc' = 20 the same chain gave 82.62 kN.m and 2.42.
 */
class SectionTooSmallRatioTest {
    private val fcPrime = 25.0
    private val rhoBal = 0.85 * 0.85 * fcPrime / 420.0 * 600.0 / 1020.0
    private val rnBal = rhoBal * 420.0 * (1.0 - 0.5 * rhoBal * 420.0 / (0.85 * fcPrime))
    private val expectedSbcAci = 200.0 / (0.9 * rnBal * 250.0 * 240.0 * 240.0 / 1e6)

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
        assertEquals(200.0 / r.balancedMoment, r.utilizationRatio, 1e-9)
        assertTrue(r.utilizationRatio > 1.0 && r.utilizationRatio != 2.0)
    }
}
