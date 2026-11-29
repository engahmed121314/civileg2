package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.PileCapInput
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * SBC pile cap with column moments: Rmax = P/n + (|Mx|+|My|)*xMax/Sum(x^2).
 * Case: 4 piles D600 @1800, col 400x400, P=2000 service, Mx=50, fcu=30 (f'c=24), fy=400, cover=75.
 *   Pu=3200, P/n=800; muX=80, xMax=0.9, Sum(x^2)=3.24 -> Rmax = 800 + 80*0.9/3.24 = 822.2 kN
 *   beam shear Vu = 822.2*2 = 1644.4 kN -> 1644.4e3/(2560*355) = 1.8095 MPa vs 0.6246
 *   flexure Mu = 822.2*780/1000 = 641.3 kN.m; Rn=2.209, rho=0.00585 -> As=5316..5324 mm2 (engine 5324.0)
 *   (moments were ignored before: As was 5171 with P/n only)
 */
class SBCPileCapMomentHandCheckTest {
    private val r = SBCPileFoundation().designPileCap(
        PileCapInput(axialLoad = 2000.0, momentX = 50.0, numberOfPiles = 4, pileDiameter = 600.0,
            pileSpacing = 1800.0, columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 30.0, fy = 400.0)
    )

    @Test fun beamShearUsesMaxPileReaction() {
        assertEquals(1.8095, r.beamShearStress, 0.001)
        assertEquals(0.6246, r.beamShearCapacity, 0.001)
    }

    @Test fun flexureUsesMaxPileReaction() {
        assertEquals(5324.0, r.flexuralReinforcement.requiredArea, 1.0)
        assertEquals(true, r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea)
    }
}
