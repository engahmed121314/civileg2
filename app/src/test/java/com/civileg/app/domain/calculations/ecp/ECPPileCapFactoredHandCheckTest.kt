package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PileCapInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP pile cap on factored loads (max(1.4,1.6)=1.6; PileCapInput loads are service).
 * Case: 4 piles D600 @1800, col 400x400, P=2000 service, M_x=50, fcu=30, fy=400, cover=75.
 *   cap 3200x3200; Rmax per pile = 800 + 80*0.9/3.24 = 822.2 kN
 *   CAP-THICK-1: the old fixed t=600 (d=515) failed punching (1.6977 vs 1.4132 MPa) and one-way
 *   shear (0.9978 vs 0.7155); the thickness now iterates to t=800 (d=715): punching 1.0035 vs
 *   1.4132 MPa, and the section at d from the column face reaches past the pile row (900mm),
 *   so one-way shear demand is zero. Flexure: Mu_x=0.7*822.2*2=1151.1 kN.m; K=0.0235, z=679.25
 *   -> As=4872.2 mm2 -> 32T14@100 (prov 4926.0).
 */
class ECPPileCapFactoredHandCheckTest {
    private val r = ECPPileFoundation().designPileCap(
        PileCapInput(axialLoad = 2000.0, momentX = 50.0, numberOfPiles = 4, pileDiameter = 600.0,
            pileSpacing = 1800.0, columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 30.0, fy = 400.0)
    )

    @Test fun punchingFactored() {
        assertEquals(800.0, r.capThickness, 0.01)
        assertEquals(1.003481, r.punchingShearStress, 0.0005)
        assertEquals(1.413195, r.punchingShearCapacity, 0.0005)
        assertTrue(r.punchingShearOk)
    }

    @Test fun beamShearFactored() {
        // At d=715 the section at d from the column face (915mm from centre) lies beyond the
        // pile row at 900mm, so no piles are beyond the section: demand 0, capacity Eq 4-29.
        assertEquals(0.0, r.beamShearStress, 0.0001)
        assertEquals(0.715542, r.beamShearCapacity, 0.0005)
        assertTrue(r.beamShearOk)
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
        assertEquals(4872.20, r.flexuralReinforcement.requiredArea, 0.5)
        assertEquals(true, r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea)
    }
}
