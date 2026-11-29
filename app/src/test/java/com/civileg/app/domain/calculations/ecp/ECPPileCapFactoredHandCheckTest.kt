package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PileCapInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * ECP pile cap on factored loads (max(1.4,1.6)=1.6; PileCapInput loads are service).
 * Case: 4 piles D600 @1800, col 400x400, P=2000 service, M_x=50, fcu=30, fy=400, cover=75.
 *   cap 3200x3200x600, d=515; Rmax per pile = 800 + 80*0.9/3.24 = 822.2 kN
 *   punching: bo=3660, Vu=3200 -> 1.6977 MPa vs 0.316*sqrt(30/1.5)=1.4132 (Eq 4-46a) -> fails
 *   beam: Vu=2*822.2=1644.4 -> 0.9978 MPa vs 0.16*sqrt(30/1.5)=0.7155 (Eq 4-29, printed 4-25)
 *   flexure: Mu_x=0.7*822.2*2=1151.1 kN.m; K=0.0452, z=487.5 -> As=6789 mm2
 */
class ECPPileCapFactoredHandCheckTest {
    private val r = ECPPileFoundation().designPileCap(
        PileCapInput(axialLoad = 2000.0, momentX = 50.0, numberOfPiles = 4, pileDiameter = 600.0,
            pileSpacing = 1800.0, columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 30.0, fy = 400.0)
    )

    @Test fun punchingFactored() {
        assertEquals(1.6977, r.punchingShearStress, 0.001)
        assertEquals(1.4132, r.punchingShearCapacity, 0.001)
        assertFalse(r.punchingShearOk)
    }

    @Test fun beamShearFactored() {
        assertEquals(0.9978, r.beamShearStress, 0.001)
        assertEquals(0.7155, r.beamShearCapacity, 0.001)
    }

    @Test fun shaftUsesLoadFactorNotGammaC() {
        // Nu = P*1.6 (was P*1.5 via the misused material factor GAMMA_C). D=600, P=2000, M=50:
        // demand still below concrete+min, so the result is the 0.5% app minimum: 0.005*pi*600^2/4 = 1413.7 mm2
        val r = ECPPileFoundation().designPileReinforcement(
            com.civileg.app.domain.PileInput(axialLoad = 2000.0, pileDiameter = 600.0, momentLoad = 50.0, fcu = 30.0, fy = 400.0, fyp = 400.0),
            2000.0, 50.0
        )
        assertEquals(1413.72, r.requiredLongitudinalArea, 0.1)
        assertEquals(true, r.longitudinalArea >= r.requiredLongitudinalArea)
    }

    @Test fun flexureHandValue() {
        assertEquals(6789.2, r.flexuralReinforcement.requiredArea, 1.0)
        assertEquals(true, r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea)
    }
}
