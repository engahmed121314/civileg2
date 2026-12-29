package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIStrapFooting
import com.civileg.app.domain.calculations.ecp.ECPStrapFooting
import com.civileg.app.domain.calculations.sbc.SBCStrapFooting
import com.civileg.core.engineering.StrapFootingDesignEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Per-code hand values for one fixed input (replaces the "ACI and SBC share thickness" guard).
 * P1 = 500, P2 = 300 kN, c-c 4.0 m, columns 300 x 500, SBC 150 kPa, fcu 25, fy 360, cover 75, load factor max(gD, gL) = 1.6 in the ECP and ACI lanes and 1.7 in the SBC lane (SBC 304-CR-18 Table 5.3.1b).
 * Statics, common to all codes: x1 = 0.25, c1 = 0.75, L1 = 1.50, R1 = 500*4/3.5 = 571.43, R2 = 228.57, B1 = 2.55, B2 = 1.40,
 *   qu1 = 571.43*1.6/(1.5*2.55) = 239.03 kPa, qu2 = 228.57*1.6/1.96 = 186.59 kPa, Mu1 = max(239.03*1.0^2/2, 239.03*(2.55-0.3)^2/8) = 151.26 kN.m/m, Mu2 = 18.89.
 * Footing 1 (edge column, 3-sided perimeter): the thickness is the smallest d (10 mm steps) with phi*vc*bo*d >= Pu - qu*A_in, rounded up to 25 mm after +75.
 *  ECP (Eq 4-46, alpha 3, interior 4): d = 300, bo = 2(500+150) + 600 = 1900, vu = 800 - 239.03*0.39 = 706.8 kN, qcup = min(2.20, 2.80, 0.316*sqrt(25/1.5) = 1.29) -> 735 kN. h = 375.
 *  ACI (f'c = 0.8 fcu = 20, phi 0.75, 3-sided edge perimeter as the ECP and SBC lanes already use, alpha_s 30, beta 1.67):
 *   qcup = 0.75 * min(0.33, 0.17*(1+2/beta), 0.083*(2+30d/bo)) * sqrt(20) = 1.107 MPa; d = 330 holds (vu 699.9 against vc 715.9 kN),
 *   d = 320 fails (702.2 against 687.1); h = 330 + 75 = 405 -> 425. The 3-sided perimeter is not new with this lane: it is the
 *   model both other lanes already used, and the ACI lane's full perimeter was the outlier.
 *  SBC (Table 22.6.5.2, f'c = 20, phi 0.75, alpha_s 30 edge): h = 425.
 * Footing 2: all three give the 300 mm floor.
 * Bars on footing 1 (phi 16): two directions, each with its own moment, its own rate and its own total over the dimension its
 *  bars are spaced on - the length-direction bars are spaced across the 2550 mm width, the width-direction bars along the 1500 mm
 *  length. The lanes differ in d (ECP 300, ACI and SBC 350), so the same moment gives a different rate on each:
 *  ECP: length 119.51 kN.m/m -> 1358.9 mm2/m x 2.55 m = 3465 mm2 -> 18 bars at 141.7 mm;
 *       width 151.26 -> 1754.5 mm2/m x 1.50 m = 2632 mm2 -> 14 bars at 107.1 mm;
 *  ACI (f'c = 20, phi 0.90): length 126.98 -> 1089.9 mm2/m x 2.55 m = 2779 mm2 -> 14 bars at 182.1 mm;
 *       width 160.71 -> 1392.5 mm2/m x 1.50 m = 2089 mm2 -> 11 bars at 136.4 mm;
 *  SBC (factor 1.7: qu1 = 253.97): length 126.98 -> 1160.5 mm2/m x 2.55 m = 2959 mm2 -> 15 bars at 170.0 mm;
 *       width 160.71 -> 1483.8 mm2/m x 1.50 m = 2226 mm2 -> 12 bars at 125.0 mm.
 *  Footing 2 (1.40 m square): minimum steel governs, 565.49 / 450 / 600 mm2/m, 8 bars each way in all three lanes - square, so
 *  the fix adds the second row and the number is the same on both.
 * The ACI lane now injects phi and f'c as the other two lanes do; f'c = 0.8 fcu stays the app's assumption rather than a rule read in the
 * print. This test pins today's values, not a verdict on them.
 */
class StrapFootingPerCodeHandValuesTest {
    private val inputs = StrapFootingDesignEngine.Inputs(
        column1Load = 500.0, column2Load = 300.0, distanceBetweenColumns = 4000.0,
        column1Width = 300.0, column1Depth = 500.0, column2Width = 300.0, column2Depth = 500.0,
        soilBearingCapacity = 150.0, fcu = 25.0, fy = 360.0, strapBeamWidth = 400.0
    )

    @Test fun ecp() {
        val r = ECPStrapFooting().design(inputs)
        assertEquals(571.43, r.reactions.first, 0.01)
        assertEquals(375.0, r.footing1.thickness, 1e-9)
        assertEquals(300.0, r.footing2.thickness, 1e-9)
        assertEquals(18, r.footing1.reinforcement.numberOfBars)          // length direction: 1358.9 mm2/m x 2.55 m = 3465 mm2
        assertEquals(14, r.footing1.reinforcementAcross.numberOfBars)    // width direction: 1754.5 mm2/m x 1.50 m = 2632 mm2
        assertEquals(107.1, r.footing1.reinforcementAcross.spacing, 0.1)
        assertEquals(8, r.footing2.reinforcement.numberOfBars)
        assertEquals(8, r.footing2.reinforcementAcross.numberOfBars)
    }

    @Test fun aci() {
        val r = ACIStrapFooting().design(inputs)
        assertEquals(425.0, r.footing1.thickness, 1e-9)
        assertEquals(300.0, r.footing2.thickness, 1e-9)
        // d = 350. Length direction: 1089.9 mm2/m x 2.55 m = 2779 mm2 -> 14 at 182.1 mm.
        assertEquals(14, r.footing1.reinforcement.numberOfBars)
        // Width direction: 1392.5 mm2/m x 1.50 m = 2089 mm2 -> 11 at 136.4 mm.
        assertEquals(11, r.footing1.reinforcementAcross.numberOfBars)
        assertEquals(8, r.footing2.reinforcement.numberOfBars)
        assertEquals(8, r.footing2.reinforcementAcross.numberOfBars)
    }

    @Test fun sbc() {
        val r = SBCStrapFooting().design(inputs)
        assertEquals(425.0, r.footing1.thickness, 1e-9)
        assertEquals(300.0, r.footing2.thickness, 1e-9)
        // SBC factor 1.7 (Table 5.3.1b): Mu1 = 160.71. Length direction 1160.5 mm2/m x 2.55 m = 2959 mm2 -> 15 at 170.0 mm;
        // width direction 1483.8 mm2/m x 1.50 m = 2226 mm2 -> 12 at 125.0 mm.
        assertEquals(15, r.footing1.reinforcement.numberOfBars)
        assertEquals(12, r.footing1.reinforcementAcross.numberOfBars)
        assertEquals(8, r.footing2.reinforcement.numberOfBars)
        assertEquals(8, r.footing2.reinforcementAcross.numberOfBars)
    }

    // Strap beam: balanced Rn for ACI (f'c = 0.8 fcu = 20): rho_bal = 0.85*0.85*(20/360)*(0.003/0.0048) = 0.025087, Rn = 0.9*0.025087*360*(1-0.5*0.025087*360/17) = 5.97 MPa.
    // Ms = 571.43*|0.75-0.25|*1.6 = 457.1 kN.m, d_req = sqrt(457.1e6/(5.97*400)) = 437.5 -> +75 = 512.5 -> the 600 mm minimum governs.
    @Test fun aciStrapBeamDepthIsFiniteAndPositive() {
        val r = ACIStrapFooting().design(inputs)
        assertEquals(400.0, r.strapBeam.width, 1e-9)
        assertEquals(600.0, r.strapBeam.depth, 1e-9)
    }

    @Test fun noCodeNamesAnotherCodesClauseInItsNotes() {
        assertFalse(ACIStrapFooting().design(inputs).codeNotes.any { it.contains("ECP 203") })
        assertFalse(SBCStrapFooting().design(inputs).codeNotes.any { it.contains("ECP 203") })
        assertTrue(ECPStrapFooting().design(inputs).codeNotes.any { it.contains("ECP 203") })
    }
}
