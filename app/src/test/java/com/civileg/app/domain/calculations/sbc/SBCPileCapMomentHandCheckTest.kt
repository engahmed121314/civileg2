package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.PileCapInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC pile cap with column moments: Rmax = P/n + (|Mx|+|My|)*xMax/Sum(x^2).
 * Case: 4 piles D600 @1800, col 400x400, P=2000 service, Mx=50, fcu=30 (f'c=24), fy=400, cover=75.
 *   Pu=3200, P/n=800; muX=80, xMax=0.9, Sum(x^2)=3.24 -> Rmax = 800 + 80*0.9/3.24 = 822.2 kN
 *   beam shear Vu = 822.2*2 = 1644.4 kN
 *   CAP-THICK-1: the old fixed t=450 failed one-way shear (1.8095 vs 0.6246 MPa); the thickness
 *   now iterates to t=1150 (d=1055): beam 0.6089 vs 0.6246 MPa passes; punching 0.5212 vs 1.2125.
 *   Flexure at d=1055: Mu = 822.2*780/1000 = 641.3 kN.m -> As 1699.1 mm2, min steel
 *   0.0020*2560*1150 = 5888.0 governs (CAP-MIN-1, SBC 304 Table 8.6.1.1 printed p.61).
 */
class SBCPileCapMomentHandCheckTest {
    private val r = SBCPileFoundation().designPileCap(
        PileCapInput(axialLoad = 2000.0, momentX = 50.0, numberOfPiles = 4, pileDiameter = 600.0,
            pileSpacing = 1800.0, columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 30.0, fy = 400.0)
    )

    @Test fun beamShearUsesMaxPileReaction() {
        assertEquals(1150.0, r.capThickness, 0.01)
        assertEquals(0.608873, r.beamShearStress, 0.0005)
        assertEquals(0.624620, r.beamShearCapacity, 0.0005)
        assertTrue(r.beamShearOk)
    }

    @Test fun flexureUsesMaxPileReaction() {
        assertEquals(1699.09, r.flexuralReinforcement.requiredArea, 0.5)
        assertTrue(r.flexuralReinforcement.area >= 5888.0)  // min steel 0.0020Ag at t = 1150
        assertTrue(r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea)
    }
}
