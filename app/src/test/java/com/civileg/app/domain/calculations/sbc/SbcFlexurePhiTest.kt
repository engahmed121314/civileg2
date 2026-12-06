package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.FootingDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * phi from the section's own strain, SBC 304-CR-18 Table 21.2.1 and Table 21.2.2.
 *
 * Table 21.2.1: 0.90 tension-controlled, 0.65 compression-controlled with tied reinforcement. Table 21.2.2: the
 * tension-controlled boundary is eps_t >= eps_ty + 0.003 with eps_ty = fy/Es (21.2.2.1), Es = 200,000 MPa (20.2.2.2);
 * below eps_ty the section is compression-controlled; between the two phi varies linearly.
 *
 * Sizing at a fixed phi = 0.90 was only right while the section stayed tension-controlled. Where it does not, the
 * fixed factor is above the code's, so the capacity it implies is above the section's.
 *
 * Hand checks, b = 1000 mm, d = 250 mm, f'c = 24 MPa, fy = 420 MPa (eps_ty = 0.0021, tension-controlled at 0.0051):
 *   Mu = 60:  Rn = 60e6/(0.9*1000*250^2) = 1.0667, rho = 0.002610, eps_t = 0.0445 -> tension-controlled, phi = 0.90
 *             As = 0.002610*1000*250 = 652.4 mm2
 *   Mu = 308: phi and the section are coupled. Bisecting g(phi) = phi(eps_t(phi)) - phi settles at
 *             phi = 0.7758, eps_t = 0.00361, rho = 0.018521, As = 4684.5 mm2. At the fixed phi = 0.90 the same
 *             moment gave rho = 0.015514, As = 3878 mm2: 806 mm2 short.
 *   Mu = 900: no tension-steel solution even at phi = 0.90 (1 - 2Rn/(0.85 f'c) < 0). The answer is more depth.
 */
class SbcFlexurePhiTest {

    private val b = 1000.0
    private val d = 250.0
    private val fcPrime = 24.0
    private val fy = 420.0

    @Test
    fun phiBoundariesFollowTable2122() {
        assertEquals(0.65, SbcFlexure.phiFor(0.0021, fy), 1e-9)
        assertEquals(0.90, SbcFlexure.phiFor(0.0051, fy), 1e-9)
        assertEquals(0.775, SbcFlexure.phiFor(0.0036, fy), 1e-4)
    }

    @Test
    fun belowTheWindow_staysTensionControlledAt090() {
        val s = SbcFlexure.requiredSteel(60.0, b, d, fcPrime, fy)
        assertTrue(s.hasSolution)
        assertEquals(0.90, s.phi, 1e-9)
        assertTrue("eps_t = ${s.epsT} must be past the tension-controlled boundary", s.epsT >= 0.0051)
        assertEquals(652.4, s.asRequired, 1.0)
    }

    @Test
    fun insideTheWindow_phiIsInterpolatedAndTheSteelGrows() {
        val s = SbcFlexure.requiredSteel(308.0, b, d, fcPrime, fy)
        assertTrue(s.hasSolution)
        assertTrue("phi = ${s.phi} must sit between the two Table 21.2.1 values", s.phi in 0.65..0.90)
        assertEquals(0.7758, s.phi, 1e-3)
        assertEquals(0.00361, s.epsT, 1e-4)
        assertEquals(4684.5, s.asRequired, 5.0)
        // The fixed phi = 0.90 gave 3878 mm2 for the same moment: the steel the section actually needs is larger.
        val atFixedPhi = (0.85 * fcPrime / fy) * (1.0 - kotlin.math.sqrt(1.0 - 2.0 * 308e6 / (0.9 * b * d * d) / (0.85 * fcPrime))) * b * d
        assertTrue("the interpolated answer must not be below the fixed-phi answer", s.asRequired > atFixedPhi)
    }

    @Test
    fun atTheCeiling_noTensionSolutionIsReported() {
        val s = SbcFlexure.requiredSteel(900.0, b, d, fcPrime, fy)
        assertFalse(s.hasSolution)
        assertTrue(s.asRequired.isNaN())
    }

    @Test
    fun footingSiteReportsThePhiItUsed() {
        val r = SBCFooting().calculateFootingReinforcementFc(fcPrime, fy, 1000.0, 1000.0, d, 308.0, FootingDirection.LONG)
        assertEquals(4684.5, r.astRequired, 10.0)
        assertTrue(
            "the row must name the phi it sized at: ${r.codeNotes}",
            r.codeNotes.any { it.contains("phi = 0.776") }
        )
    }
}
