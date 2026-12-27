// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.PileCapInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ACI pile cap on factored loads (ACI 318-14 5.3: max(1.2,1.6)=1.6; PileCapInput loads are service).
 * CAP-EDGE-1: cap edge = pile edge + overhang 180 mm, so the cap is 2760 x 2760 (was 2560: only 80 mm of cap beyond the pile edge).
 * Case: 4 piles D600 @1800, col 400x400, P=2000 service, f'c=30 as entered, fy=400, cover=75.
 * TEST-ACI-CAP-1: since CAP-THICK-1 the cap thickness is iterated (+50 mm) until punching and one-way shear pass.
 * Result: cap 2760x2760x700, d = 700-75-20 = 605 mm (at 650, d = 555, beam shear 0.7962 > 0.6983 fails).
 *   Vu,punch = 2000*1.6 = 3200 kN, bo = 4*(400+605) = 4020 mm -> 3200e3/(4020*605) = 1.3157 MPa
 *     vs phi*0.33*sqrt(30)=1.3556 (ACI 318-14 Table 22.6.5.2(a); SBC 304-CR-18 printed) -> passes
 *   Vu,beam: R = 800 + 80*0.9/(2*0.9^2*2)=822.22 kN; section at 200+605=805 mm, pile row spans 600..1200: (1200-805)/600=0.6583
 *     -> 822.22*2*0.6583 = 1082.6 kN -> 1082.6e3/(2760*605)=0.6483 MPa vs 0.75*0.17*sqrt(30)=0.6983 (Eq 22.5.5.1) -> passes
 *   x bars (upper layer, d = 580): Mu = 2*800*0.7 = 1120 kN.m, Rn = 1120e6/(0.9*2760*580^2) = 1.3403, rho = 0.85*30/400*(1-sqrt(1-2*Rn/25.5)),
 *     As = 5512.9 mm2 above As,min = 0.0020*2760*700 = 3864 (Table 7.6.1.1, gross b x h), so flexure governs
 */
class ACIPileCapFactoredHandCheckTest {
    private val r = ACIPileFoundation().designPileCap(
        PileCapInput(axialLoad = 2000.0, momentX = 50.0, numberOfPiles = 4, pileDiameter = 600.0,
            pileSpacing = 1800.0, columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 30.0, fy = 400.0)
    )

    @Test fun punchingFactored() {
        assertEquals(1.3157, r.punchingShearStress, 0.001)
        assertEquals(1.3556, r.punchingShearCapacity, 0.001)
        assertTrue(r.punchingShearOk)
    }

    @Test fun beamShearFactored() {
        // Vu = 1082.6 kN; 1082.6e3/(2760*605) = 0.6483
        assertEquals(0.6483, r.beamShearStress, 0.001)
        assertEquals(0.6983, r.beamShearCapacity, 0.001)
        assertTrue(r.beamShearOk)
    }

    @Test fun flexureProvidedCoversRequired() {
        // flexure governs over As,min = 0.0020*2760*700 = 3864 (Table 7.6.1.1): the x bars sit in the upper layer (d = 580), 1120 kN.m
        assertEquals(5512.9, r.flexuralReinforcement.requiredArea, 1.0)
        assertEquals(true, r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea)
    }
}
