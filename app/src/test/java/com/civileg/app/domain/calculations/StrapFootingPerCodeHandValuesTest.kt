// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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
 * Bars on footing 1 (phi 16): ECP K = 151.26e6/(25*1000*300^2) = 0.0672, z = 275.4, As = 151.26e6/(360/1.15*275.4) = 1754.5 mm2/m x 2.55 m = 4474 mm2 -> 23 bars (110.9 mm);
 *  ACI (f'c = 20, phi 0.90) at d = 350: rn = 151.26e6/(0.90*1000*350^2) = 1.372 MPa, rho = 0.003979, As = 1392.5 mm2/m x 2.55 m = 3551 mm2
 *  -> 18 bars at 141.7 mm, above the 100 mm minimum: the footing is now deep enough that its steel fits, where at 300 deep the same
 *  requirement was 2268.7 mm2/m and 29 bars at 87.9 mm;
 *  SBC (factor 1.7: qu1 = 253.97, Mu1 = 160.71) 1483.8 mm2/m -> 19 bars (134.2 mm); the thickness is unchanged at 425. Footing 2 (1.40 m): minimum steel governs, 8 bars in all three
 *  (ECP 565.49 mm2/m = 5 phi 12 per metre, ACI 450, SBC 600).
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
        assertEquals(23, r.footing1.reinforcement.numberOfBars)
        assertEquals(8, r.footing2.reinforcement.numberOfBars)
    }

    @Test fun aci() {
        val r = ACIStrapFooting().design(inputs)
        assertEquals(425.0, r.footing1.thickness, 1e-9)
        assertEquals(300.0, r.footing2.thickness, 1e-9)
        assertEquals(18, r.footing1.reinforcement.numberOfBars)  // d = 350: 1392.5 mm2/m x 2.55 m = 3551 mm2 -> 18 at 141.7 mm, above the 100 mm minimum
        assertEquals(8, r.footing2.reinforcement.numberOfBars)
    }

    @Test fun sbc() {
        val r = SBCStrapFooting().design(inputs)
        assertEquals(425.0, r.footing1.thickness, 1e-9)
        assertEquals(300.0, r.footing2.thickness, 1e-9)
        assertEquals(19, r.footing1.reinforcement.numberOfBars)  // SBC factor 1.7 (Table 5.3.1b): Mu1 = 160.71, As = 1483.8 mm2/m x 2.55 m = 3783.8 mm2 / 201.06 -> 19 (was 18 at 1.6)
        assertEquals(8, r.footing2.reinforcement.numberOfBars)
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
