package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.PileCapInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * ACI pile cap on factored loads (ACI 318-14 5.3: max(1.2,1.6)=1.6; PileCapInput loads are service).
 * Case: 4 piles D600 @1800, col 400x400, P=2000 service, f'c=24, fy=400, cover=75.
 *   Vu,punch = 3200 kN, bo=3020, d=355 -> 2.9848 MPa vs phi*0.33*sqrt(24)=1.2125 (Table 22.6.5.2(a)) -> fails
 *   Vu,beam = 1600 kN -> 1.7606 MPa vs 0.75*0.17*sqrt(24)=0.6246 (Eq 22.5.5.1)
 *   Mu = 800 kN x 780 mm = 624 kN.m; rho=0.005682 -> As=5164 mm2 (engine: 5171 with its exact rho path)
 */
class ACIPileCapFactoredHandCheckTest {
    private val r = ACIPileFoundation().designPileCap(
        PileCapInput(axialLoad = 2000.0, momentX = 50.0, numberOfPiles = 4, pileDiameter = 600.0,
            pileSpacing = 1800.0, columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 30.0, fy = 400.0)
    )

    @Test fun punchingFactored() {
        assertEquals(2.9848, r.punchingShearStress, 0.001)
        assertEquals(1.2125, r.punchingShearCapacity, 0.001)
        assertFalse(r.punchingShearOk)
    }

    @Test fun beamShearFactored() {
        assertEquals(1.7606, r.beamShearStress, 0.001)
        assertEquals(0.6246, r.beamShearCapacity, 0.001)
        assertFalse(r.beamShearOk)
    }

    @Test fun flexureProvidedCoversRequired() {
        assertEquals(5171.1, r.flexuralReinforcement.requiredArea, 1.0)
        assertEquals(true, r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea)
    }
}
