package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PileCapInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP pile cap on factored loads (max(1.4,1.6)=1.6; PileCapInput loads are service).
 * Case: 4 piles D600 @1800, col 400x400, P=2000 service, M_x=50, fcu=30, fy=400, cover=75.
 *   cap 3200x3200; Rmax per pile = 800 + 80*0.9/3.24 = 822.2 kN
 *   CAP-THICK-1 + CAP-SHEAR-1: the thickness iterates to t=700 (d=615): punching 1.2816 vs
 *   1.4132 MPa. The pile row at 900 mm straddles the section at 200+615=815 mm; per the adopted
 *   SBC 304-CR-18 13.4.2.5 rule (printed, labelled literature method - no ECP 203-2025
 *   pile-cap shear clause located) the fraction is (900-815+300)/600 = 0.6417, so the one-way
 *   demand is 2*822.2*0.6417 = 1055.1 kN -> 0.5362 vs 0.7155 MPa (was 0 under the centre rule).
 *   Flexure: Mu_x=0.7*822.2*2=1151.1 kN.m; K=0.0317, z=584.25 -> As=5664.4 mm2 (prov 6031.9).
 */
class ECPPileCapFactoredHandCheckTest {
    private val r = ECPPileFoundation().designPileCap(
        PileCapInput(axialLoad = 2000.0, momentX = 50.0, numberOfPiles = 4, pileDiameter = 600.0,
            pileSpacing = 1800.0, columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 30.0, fy = 400.0)
    )

    @Test fun punchingFactored() {
        assertEquals(700.0, r.capThickness, 0.01)
        assertEquals(1.281589, r.punchingShearStress, 0.0005)
        assertEquals(1.413195, r.punchingShearCapacity, 0.0005)
        assertTrue(r.punchingShearOk)
    }

    @Test fun beamShearFactored() {
        // At d=615 the section (815mm from centre) cuts through the pile row at 900mm: the
        // 13.4.2.5 interpolation counts 0.6417 of each of the 2 piles -> Vu = 1055.1 kN.
        assertEquals(0.536171, r.beamShearStress, 0.0005)
        assertEquals(0.715542, r.beamShearCapacity, 0.0005)
        assertTrue(r.beamShearOk)
    }

    @Test fun shaftUsesLoadFactorNotGammaC() {
        // Nu = P*1.6 (was P*1.5 via the misused material factor GAMMA_C). D=600, P=2000, M=50:
        // demand still below concrete+min, so the result is the 0.6% app minimum borrowed from the
        // column minimum (ECP 203-2025 6-4-7, printed p.6-55): 0.006*pi*600^2/4 = 1696.5 mm2
        val r = ECPPileFoundation().designPileReinforcement(
            com.civileg.app.domain.PileInput(axialLoad = 2000.0, pileDiameter = 600.0, momentLoad = 50.0, fcu = 30.0, fy = 400.0, fyp = 400.0),
            2000.0, 50.0
        )
        assertEquals(1696.46, r.requiredLongitudinalArea, 0.1)
        assertEquals(true, r.longitudinalArea >= r.requiredLongitudinalArea)
    }

    @Test fun flexureHandValue() {
        // Mu = 1151.1 kN.m (bars along y, lower layer, d = 615: 5664.43) and 1120.0 kN.m (bars along x, upper layer,
        // d = 590): the x bars govern with 5744.87 mm2.
        assertEquals(5744.87, r.flexuralReinforcement.requiredArea, 0.5)
        assertEquals(true, r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea)
    }
}
