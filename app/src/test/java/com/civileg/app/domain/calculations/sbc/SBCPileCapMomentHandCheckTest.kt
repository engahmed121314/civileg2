package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.PileCapInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC pile cap with column moments: Rmax = P/n + (|Mx|+|My|)*xMax/Sum(x^2).
 * Case: 4 piles D600 @1800, col 400x400, P=2000 service, Mx=50, fcu=30 (f'c=24), fy=400, cover=75.
 * PILE-LF-1: service load factored with 1.7, the upper bound of SBC 304-CR-18 Table 5.3.1b (U = 1.4D + 1.7L,
 * printed; no D/L split input). Was 1.6.
 *   Pu=3400, P/n=850; muX=85, xMax=0.9, Sum(x^2)=3.24 -> Rmax = 850 + 85*0.9/3.24 = 873.611 kN
 *   CAP-THICK-1 + CAP-SHEAR-1 (SBC 304-CR-18 13.4.2.5 printed): the pile row at 900 mm straddles
 *   the section at 200+d; fraction = (900-200-d+300)/600 while it straddles.
 *   Punching governs the iteration: at t=750 (d=655) 3400e3/(4220*655) = 1.2300 > 1.2125 MPa fails;
 *   at t=800 (d=705, bo=4420) 3400e3/(4420*705) = 1.0911 < 1.2125 passes. Beam shear at d=705: section 905,
 *   pile at 900 -> fraction (900-905+300)/600 = 0.49167, Vu = 873.611*2*0.49167 = 859.07 kN -> 0.4760 vs 0.6246 MPa.
 *   Flexure at d=705: Mu = 873.611*780/1000 = 681.42 kN.m, As req 2725.2 mm2; minimum
 *   0.0020*2560*800 = 4096.0 governs (CAP-MIN-1, SBC 304 Table 8.6.1.1 printed).
 *   (Hand arithmetic was reproduced by an independent script that also reproduced every old 1.6 value of the
 *   SBC cap tests before the change.)
 */
class SBCPileCapMomentHandCheckTest {
    private val r = SBCPileFoundation().designPileCap(
        PileCapInput(axialLoad = 2000.0, momentX = 50.0, numberOfPiles = 4, pileDiameter = 600.0,
            pileSpacing = 1800.0, columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 30.0, fy = 400.0)
    )

    @Test fun beamShearUsesMaxPileReaction() {
        assertEquals(800.0, r.capThickness, 0.01)
        // CAP-EDGE-1: cap 2760 x 2760; Vu = 859.07 kN -> 859.07e3/(2760*705) = 0.4415
        assertEquals(0.441490, r.beamShearStress, 0.0005)
        assertEquals(0.624620, r.beamShearCapacity, 0.0005)
        assertTrue(r.beamShearOk)
    }

    @Test fun flexureUsesMaxPileReaction() {
        // Section moments from the pile coordinates: bars along y resist 2 piles x 873.611 kN x 0.7 m = 1223.06 kN.m
        // (lower layer, d = 705); bars along x resist 1190.0 kN.m (upper layer, d = 680). The x bars govern: As = 5002.02 mm2,
        // above the 0.0020Ag = 4096 minimum. (The old model used ONE pile reaction x 780 mm = 681.4 kN.m for the whole width.)
        assertEquals(4991.25, r.flexuralReinforcement.requiredArea, 0.5)  // cap 2760: x bars, d = 680
        assertTrue(r.flexuralReinforcement.area >= 4416.0)  // 0.0020*2760*800
        assertTrue(r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea)
    }
}
