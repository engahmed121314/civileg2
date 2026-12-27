// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.PileCapInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC pile cap with column moments: Rmax = P/n + (|Mx|+|My|)*xMax/Sum(x^2).
 * Case: 4 piles D600 @1800, col 400x400, P=2000 service, Mx=50, fcu=30 entered as f'c = 30, fy=400, cover=75.
 * PILE-LF-1: service load factored with 1.7, the upper bound of SBC 304-CR-18 Table 5.3.1b (U = 1.4D + 1.7L,
 * printed; no D/L split input). Was 1.6.
 *   Pu=3400, P/n=850; muX=85, xMax=0.9, Sum(x^2)=3.24 -> Rmax = 850 + 85*0.9/3.24 = 873.611 kN
 *   CAP-THICK-1 + CAP-SHEAR-1 (SBC 304-CR-18 13.4.2.5 printed): the pile row at 900 mm straddles
 *   the section at 200+d; fraction = (900-200-d+300)/600 while it straddles.
 *   Capacity stress 0.75*0.33*sqrt(30) = 1.3556 MPa (Table 22.6.5.2 printed). At t=700 (d=605, bo=4040) punching
 *   3400e3/(4040*605) = 1.3911 > 1.3556 fails; at t=750 (d=655, bo=4220) 3400e3/(4220*655) = 1.2301 passes, so t = 750.
 *   Beam shear at d=655: section 200+655 = 855, pile row at 900 spans 600..1200, fraction (1200-855)/600 = 0.575,
 *   Vu = 873.611*2*0.575 = 1004.65 kN -> 1004.65e3/(2760*655) = 0.5557 vs 0.75*0.17*sqrt(30) = 0.6983 MPa.
 *   Flexure (x bars, upper layer d = 750-75-20-25 = 630): Mu = 2*850*0.7 = 1190 kN.m, Rn = 1190e6/(0.9*2760*630^2) = 1.2069,
 *   rho = (0.85*30/400)*(1-sqrt(1-2*1.2069/(0.85*30))) = 0.003092, As = 0.003092*2760*630 = 5377 mm2 > 0.0020*2760*750 = 4140.
 *   (Hand arithmetic was reproduced by an independent script that also reproduced every old 1.6 value of the
 *   SBC cap tests before the change.)
 */
class SBCPileCapMomentHandCheckTest {
    private val r = SBCPileFoundation().designPileCap(
        PileCapInput(axialLoad = 2000.0, momentX = 50.0, numberOfPiles = 4, pileDiameter = 600.0,
            pileSpacing = 1800.0, columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 30.0, fy = 400.0)
    )

    @Test fun beamShearUsesMaxPileReaction() {
        assertEquals(750.0, r.capThickness, 0.01)
        // CAP-EDGE-1: cap 2760 x 2760; Vu = 1004.65 kN -> 1004.65e3/(2760*655) = 0.5557
        assertEquals(0.555732, r.beamShearStress, 0.0005)
        assertEquals(0.698346, r.beamShearCapacity, 0.0005)
        assertTrue(r.beamShearOk)
    }

    @Test fun flexureUsesMaxPileReaction() {
        // Section moments from the pile coordinates: bars along y resist 2 piles x 873.611 kN x 0.7 m = 1223.06 kN.m
        // (lower layer, d = 655); bars along x resist 1190.0 kN.m (upper layer, d = 630): As = 5377.3 mm2 (hand calc in the class
        // comment), above the 0.0020Ag = 4140 minimum.
        assertEquals(5377.34, r.flexuralReinforcement.requiredArea, 0.5)  // cap 2760: x bars, d = 630
        assertTrue(r.flexuralReinforcement.area >= 4140.0)  // 0.0020*2760*750
        assertTrue(r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea)
    }
}
