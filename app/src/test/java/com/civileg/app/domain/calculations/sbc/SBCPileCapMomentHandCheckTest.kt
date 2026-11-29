package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.PileCapInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC pile cap with column moments: Rmax = P/n + (|Mx|+|My|)*xMax/Sum(x^2).
 * Case: 4 piles D600 @1800, col 400x400, P=2000 service, Mx=50, fcu=30 (f'c=24), fy=400, cover=75.
 *   Pu=3200, P/n=800; muX=80, xMax=0.9, Sum(x^2)=3.24 -> Rmax = 800 + 80*0.9/3.24 = 822.2 kN
 *   CAP-THICK-1 + CAP-SHEAR-1 (SBC 304-CR-18 13.4.2.5 printed p.97): the pile row at 900 mm
 *   straddles the section at 200+d; fraction = (900-200-d+300)/600 while it straddles.
 *   One-way shear governs the iteration at t=750 (d=655): fraction 0.575, Vu = 822.2*2*0.575 =
 *   945.6 kN -> beam 0.5639 vs 0.6246 MPa; punching 1.1577 vs 1.2125. (Before CAP-SHEAR-1 the
 *   full-row model gave t=1150.) Flexure at d=655: As req 2764.5 mm2, min steel
 *   0.0020*2560*750 = 3840.0 governs (CAP-MIN-1, SBC 304 Table 8.6.1.1 printed p.61).
 */
class SBCPileCapMomentHandCheckTest {
    private val r = SBCPileFoundation().designPileCap(
        PileCapInput(axialLoad = 2000.0, momentX = 50.0, numberOfPiles = 4, pileDiameter = 600.0,
            pileSpacing = 1800.0, columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 30.0, fy = 400.0)
    )

    @Test fun beamShearUsesMaxPileReaction() {
        assertEquals(750.0, r.capThickness, 0.01)
        assertEquals(0.563905, r.beamShearStress, 0.0005)
        assertEquals(0.624620, r.beamShearCapacity, 0.0005)
        assertTrue(r.beamShearOk)
    }

    @Test fun flexureUsesMaxPileReaction() {
        assertEquals(2764.50, r.flexuralReinforcement.requiredArea, 0.5)
        assertTrue(r.flexuralReinforcement.area >= 3840.0)  // min steel 0.0020Ag at t = 750
        assertTrue(r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea)
    }
}
