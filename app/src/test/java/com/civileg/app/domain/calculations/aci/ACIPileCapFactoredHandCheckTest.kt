package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.PileCapInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ACI pile cap on factored loads (ACI 318-14 5.3: max(1.2,1.6)=1.6; PileCapInput loads are service).
 * CAP-EDGE-1: cap edge = pile edge + overhang 180 mm, so the cap is 2760 x 2760 (was 2560: only 80 mm of cap beyond the pile edge).
 * Case: 4 piles D600 @1800, col 400x400, P=2000 service, f'c=24, fy=400, cover=75.
 * TEST-ACI-CAP-1: since CAP-THICK-1 the cap thickness is iterated (+50 mm) until punching and one-way shear pass,
 * so the case no longer fails at h=450. Result: cap 2560x2560x750, d = 750-75-20 = 655 mm.
 *   Vu,punch = 2000*1.6 = 3200 kN, bo = 4*(400+655) = 4220 mm -> 3200e3/(4220*655) = 1.1577 MPa
 *     vs phi*0.33*sqrt(24)=1.2125 (ACI 318-14 Table 22.6.5.2(a); SBC 304-CR-18 printed) -> passes
 *   Vu,beam: R = 800 + 80*0.9/(2*0.9^2*2)=822.22 kN; section at 200+655=855 mm, pile at 900: (45+300)/600=0.575
 *     -> 822.22*2*0.575 = 945.6 kN -> 945.6e3/(2560*655)=0.5639 MPa vs 0.75*0.17*sqrt(24)=0.6246 (Eq 22.5.5.1) -> passes
 *   Mu = 822.22 kN x 780 mm = 641.3 kN.m; As,min = 0.0020*2760*750 = 4140 (Table 7.6.1.1, gross b x h) is below the flexure steel, so flexure governs
 *     -> As = 5084.0 mm2 (independent script of the same statics; the 25 mm layer offset puts one direction at d = 630)
 */
class ACIPileCapFactoredHandCheckTest {
    private val r = ACIPileFoundation().designPileCap(
        PileCapInput(axialLoad = 2000.0, momentX = 50.0, numberOfPiles = 4, pileDiameter = 600.0,
            pileSpacing = 1800.0, columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 30.0, fy = 400.0)
    )

    @Test fun punchingFactored() {
        assertEquals(1.1577, r.punchingShearStress, 0.001)
        assertEquals(1.2125, r.punchingShearCapacity, 0.001)
        assertTrue(r.punchingShearOk)
    }

    @Test fun beamShearFactored() {
        // Vu = 945.6 kN unchanged; 945.6e3/(2760*655) = 0.5230
        assertEquals(0.5230, r.beamShearStress, 0.001)
        assertEquals(0.6246, r.beamShearCapacity, 0.001)
        assertTrue(r.beamShearOk)
    }

    @Test fun flexureProvidedCoversRequired() {
        // flexure governs over As,min = 0.0020*2760*750 = 4140 (Table 7.6.1.1): the x bars sit in the upper layer (d = 630), 1151.1 kN.m
        assertEquals(5084.0, r.flexuralReinforcement.requiredArea, 1.0)
        assertEquals(true, r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea)
    }
}
