package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One-way slab flexure with phi from the section's own strain, SBC 304-CR-18 Table 21.2.1 and 21.2.2.
 *
 * Hand checks, fcu 30 (f'c = 0.8 fcu = 24 MPa), fy 420, h 200 mm, d = 200 - 20 - 6 = 174 mm, b = 1000 mm:
 *   Mu = 60 kN.m:  Rn = 60e6/(0.9*1000*174^2) = 2.202, rho = 0.005567, eps_t = 0.0193 -> tension-controlled,
 *                  phi = 0.90, As = 0.005567*1000*174 = 967.6 mm2 (min steel 0.0018*1000*200 = 360 does not govern)
 *   Mu = 148.7 kN.m: eps_t falls to 0.00404, so phi is 0.8114 by interpolation and As = 3062.6 mm2.
 *                  The fixed phi = 0.90 gave 2688.4 mm2 for the same moment: 374 mm2 short.
 */
class SBCSlabPhiTest {

    private fun design(mu: Double) = SBCSlab().designOneWaySlab(
        fcu = 30.0, fy = 420.0, slabThickness = 200.0, clearSpan = 4000.0,
        designMoment = mu, designShear = 10.0, loadCombination = LoadCombination.DEAD_LIVE
    )

    @Test
    fun outsideTheBand_staysAtPhi090() {
        val r = design(60.0)
        assertEquals(967.6, r.requiredReinforcement, 5.0)
        assertTrue("row must name the phi: ${r.codeNotes}", r.codeNotes.any { it.contains("phi = 0.900") })
        assertTrue(r.codeNotes.any { it.contains("tension-controlled") })
    }

    @Test
    fun insideTheBand_phiIsInterpolatedAndTheSteelGrows() {
        val r = design(148.7)
        assertEquals(3062.6, r.requiredReinforcement, 15.0)
        assertTrue("row must name the phi: ${r.codeNotes}", r.codeNotes.any { it.contains("phi = 0.811") })
        assertTrue(r.codeNotes.any { it.contains("interpolated") })
        // the fixed phi = 0.90 answer for the same moment was 2688.4 mm2
        assertTrue(r.requiredReinforcement > 2688.4 + 300.0)
    }
}
