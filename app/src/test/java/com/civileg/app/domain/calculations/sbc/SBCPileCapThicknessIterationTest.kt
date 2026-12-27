// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.PileCapInput
import com.civileg.app.domain.calculations.aci.ACIPileFoundation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * CAP-THICK-1: pile cap thickness is sized for punching and one-way shear by
 * iterating +50 mm from the lower bound max(300, dPile/2+150) until all checks pass
 * (capped at 2500 mm, where the result still fails honestly).
 * PILE-LF-1: SBC service load factor is 1.7 (upper bound of SBC 304-CR-18 Table 5.3.1b, printed).
 * ACI keeps 1.6 (upper bound of 1.2D + 1.6L).
 *
 * Hand case (9 piles, SBC): P=6000 kN service, D600 @ 1800, col 500x500, cover 75,
 * fcu=30 entered as f'c = 30, fy=400, no moments. Pu = 10200 kN (x1.7); max pile reaction 1133.33 kN.
 *   Punching (SBC 304 Table 22.6.5.2 printed*sqrt(f'c) governs):
 *     capacity stress 0.75*0.33*sqrt(30) = 1.3556 MPa needs (2000+4d)d >= 10200e3/1.3556 = 7.524e6 -> d >= 1153.
 *   t = 1250 (d = 1155): punch 10200e3/(4*(500+1155)*1155) = 1.3340 vs 1.3556 MPa passes; t = 1200 (d = 1105) gives 1.4565 and fails.
 *   One-way (Eq 22.5.5.1 printed) with CAP-SHEAR-1 (13.4.2.5, printed): the section at 250+1155 = 1405 is inside the outer pile
 *     row (1800 +- 300), fraction (1800-1405+300)/600 = 1.158 capped at 1, Vu = 3 x 1133.33 = 3400 kN
 *     -> 3400e3/(4560*1155) = 0.6456 vs 0.75*0.17*sqrt(30) = 0.6983 MPa passes.
 *   Flexure (upper layer d = 1130): Mu = 3*1133.33*1.55 = 5270 kN.m, As req 13220.8 mm2 (above min 0.0020*4560*1250 = 11400).
 *   ACI at 1.6: t = 1200 (d = 1105, punch 1.3532 vs 1.3556), flexure As 13027.5 mm2 (Mu 3*1066.67*1.55 = 4960 kN.m, d = 1080).
 *
 * Small case (4 piles, SBC, P=600 service, D500 @ 1500, col 400): 1.7 x 600 = 1020 kN, reaction 255 kN,
 *   starts at t=400 -> one step to t=450 (d=355): punch 1020e3/(4*(400+355)*355) = 0.9514 vs 1.3556;
 *   beam 255*2*0.89 = 453.9 kN -> 453.9e3/(2300*355) = 0.5559 vs 0.6983 (pile at 750 vs section 555: distOut 195 -> fraction 0.89); both pass.
 */
class SBCPileCapThicknessIterationTest {

    private val big = PileCapInput(
        axialLoad = 6000.0, numberOfPiles = 9, pileDiameter = 600.0, pileSpacing = 1800.0,
        columnWidth = 500.0, columnLength = 500.0, cover = 75.0, fcu = 30.0, fy = 400.0
    )
    private val small = PileCapInput(
        axialLoad = 6000.0 / 10.0, numberOfPiles = 4, pileDiameter = 500.0, pileSpacing = 1500.0,
        columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 30.0, fy = 400.0
    )

    @Test fun sbcIteratesToPassingThickness() {
        val r = SBCPileFoundation().designPileCap(big)
        assertEquals(1250.0, r.capThickness, 0.01)
        assertEquals(1.3340134, r.punchingShearStress, 0.0005)
        assertEquals(1.3556133, r.punchingShearCapacity, 0.0005)
        assertTrue(r.punchingShearOk)
        assertEquals(0.6455533, r.beamShearStress, 0.0005)  // CAP-EDGE-1: cap 4560, 3400e3/(4560*1155)
        assertEquals(0.6983463, r.beamShearCapacity, 0.0005)
        assertTrue(r.beamShearOk)
        assertEquals(13220.82, r.flexuralReinforcement.requiredArea, 0.5)  // 5270 kN.m per direction, upper layer d = 1130
        assertEquals(13508.85, r.flexuralReinforcement.area, 1.0)
        assertTrue(r.flexuralReinforcement.area >= 11400.0)  // min steel 0.0020Ag at the final thickness
    }

    @Test fun aciIteratesToSameThickness() {
        val r = ACIPileFoundation().designPileCap(big)
        assertEquals(1200.0, r.capThickness, 0.01)
        assertEquals(1.3532372, r.punchingShearStress, 0.0005)
        assertTrue(r.punchingShearOk)
        assertTrue(r.beamShearOk)
        assertEquals(13027.49, r.flexuralReinforcement.requiredArea, 1.0)  // upper layer d = 1080, 4960 kN.m; As,min 0.0020*4560*1200 = 10944
        assertEquals(13194.69, r.flexuralReinforcement.area, 1.0)  // engine bar pick
    }

    @Test fun aciUsesMaxPileReactionWithMoments() {
        // ACI-CAP-MOM-1: 4 piles D600@1800, col 400, P=2000 service, Mx=50.
        // Rmax = 800 + 80*0.9/3.24 = 822.2 kN (was the 800 average). With CAP-SHEAR-1 (ACI 318-14
        // 13.4.2.5 = SBC 304-CR-18 13.4.2.5, printed) the pile at 900 mm straddles the moving
        // section: fraction (900-200-d+300)/600. Beam shear governs with f'c = 30: t = 700 (d = 605),
        // fraction (1200-805)/600 = 0.6583, Vu = 822.2*2*0.6583 = 1082.6 kN, beam 0.6483 vs 0.6983 MPa (at t = 650 it exceeds 0.6983).
        // Flexure governs over As,min 0.0020*2760*700 = 3864 (Table 7.6.1.1): x bars Mu = 2*800*0.7 = 1120 kN.m, d = 580,
        // Rn = 1120e6/(0.9*2760*580^2) = 1.3403, As = 5512.9 mm2.
        val r = ACIPileFoundation().designPileCap(
            PileCapInput(axialLoad = 2000.0, momentX = 50.0, numberOfPiles = 4, pileDiameter = 600.0,
                pileSpacing = 1800.0, columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 30.0, fy = 400.0)
        )
        assertEquals(700.0, r.capThickness, 0.01)
        assertEquals(0.648337, r.beamShearStress, 0.0005)  // Vu = 822.2*2*0.6583 = 1082.6 kN over 2760*605
        assertEquals(0.698346, r.beamShearCapacity, 0.0005)
        assertTrue(r.beamShearOk)
        assertEquals(5512.89, r.flexuralReinforcement.requiredArea, 1.0)  // x bars: Mu = 2*800*0.7 = 1120 kN.m, upper layer d = 580
        assertTrue(r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea)
    }

    @Test fun smallCaseStopsAfterOneStep() {
        val r = SBCPileFoundation().designPileCap(small)
        assertEquals(450.0, r.capThickness, 0.01)  // 400 fails beam shear, 450 passes
        assertEquals(0.9514, r.punchingShearStress, 0.0005)  // 1020e3/(4*755*355)
        assertTrue(r.punchingShearOk)
        assertTrue(r.beamShearOk)
    }
}
