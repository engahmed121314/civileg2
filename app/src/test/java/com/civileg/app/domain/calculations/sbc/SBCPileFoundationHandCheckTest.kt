// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.PileCapInput
import com.civileg.app.domain.PileInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * Hand check of the SBC 304 pile structural design.
 * Case: 4 piles D600 @1800, column 400x400, P=2000 kN service, M=50 kN.m, fcu=30, fy=400, cover=75.
 *   f'c = 30 MPa as entered (PILE-02 dropped the 0.8 cube-to-cylinder conversion; it had no printed source).
 *   PILE-LF-1: factored Pu = 2000*1.7 = 3400 kN (1.7 = upper bound of SBC 304-CR-18
 *   Table 5.3.1b, printed; no D/L split input). Was 1.6.
 * Pile shaft (D=600, Ag=282743, d=600-75-10=515):
 *   As,min = 0.01*Ag = 2827.4 mm2 (SBC 304 10.6.1.1); axial-driven As = (3400e3/0.52 - 0.85*30*282743)/(400-25.5) < 0
 *   -> required 2827.4, provided 19 x Phi14 = 2924.8; phiPn,max = 0.52*(0.85*30*279819 + 400*2924.8)/1000 = 4318.8 kN >= 3400 OK
 * Cap: CAP-THICK-1 sizes the thickness, so the cap is 2760x2760x750, d = 750-75-20 = 655:
 *   at 700 (d=605, bo=4040) punching = 3400e3/(4040*605) = 1.3911 > 1.3556, so 750 is the first passing step.
 *   punching: bo=4220, Vu=3400 -> 1.2301 MPa vs phi*0.33*sqrt(30)=1.3556 (Table 22.6.5.2(a) governs) -> OK
 *   beam shear: maxPileReaction = 3400/4 + 85*0.9/3.24 = 873.611 kN; section at 200+655 = 855 mm, pile row spans 600..1200
 *     -> fraction (1200-855)/600 = 0.575; Vu = 873.611*2*0.575 = 1004.65 kN
 *     -> 0.5557 MPa vs 0.75*0.17*sqrt(30)=0.6983 (Eq 22.5.5.1) -> OK
 *   flexure (x bars, upper layer d = 630): Mu = 2*850*0.7 = 1190 kN.m; Rn=1190e6/(0.9*2760*630^2)=1.2069 -> rho 0.003092,
 *     As=5377.3 mm2 > minimum 0.0020*2760*750 = 4140 mm2; steel weight 235.2 kg follows the bar pick
 */
class SBCPileFoundationHandCheckTest {
    private val input = PileInput(
        axialLoad = 2000.0, numberOfPiles = 4, pileDiameter = 600.0, spacing = 1800.0,
        columnWidth = 400.0, columnLength = 400.0, capConcreteCover = 75.0, fcu = 30.0, fy = 400.0, momentLoad = 50.0
    )

    @Test fun pileShaftReinforcement() {
        val r = SBCPileFoundation().designPileReinforcement(input, 2000.0, 50.0)
        assertEquals(2827.43, r.requiredLongitudinalArea, 0.1)
        assertEquals(19, r.longitudinalBars)
        assertEquals(14, r.longitudinalDiameter)
        assertTrue(r.isSafe)
    }

    @Test fun capChecksHandValues() {
        val r = SBCPileFoundation().designPileCap(
            PileCapInput(axialLoad = 2000.0, momentX = 50.0, numberOfPiles = 4, pileDiameter = 600.0,
                pileSpacing = 1800.0, columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 30.0, fy = 400.0)
        )
        assertEquals(2760.0, r.capWidth, 0.01)  // CAP-EDGE-1: 1800 + 600 + 2 x 180
        // f'c = 30 MPa as entered (the 0.8 conversion went with PILE-02): the capacities move from
        // 1.2125/0.6246 MPa (sqrt(24)) to 1.3556/0.6983 MPa (sqrt(30)), so 750 mm passes where the
        // f'c = 24 design needed 800 mm; the hand values above are the ones asserted here.
        assertEquals(750.0, r.capThickness, 0.01)
        assertEquals(1.2301, r.punchingShearStress, 0.001)
        assertEquals(1.3556, r.punchingShearCapacity, 0.001)
        assertTrue(r.punchingShearOk)
        assertEquals(0.5557, r.beamShearStress, 0.001)
        assertEquals(0.6983, r.beamShearCapacity, 0.001)
        assertTrue(r.beamShearOk)
        assertEquals(5377.3, r.flexuralReinforcement.requiredArea, 1.0)
        assertTrue(r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea)
        assertEquals(235.24, r.steelWeight, 0.1)
    }
}
