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
 * PILE-LF-1: SBC service load factor is 1.7 (upper bound of SBC 304-CR-18 Table 5.3.1b, printed); was 1.6.
 * ACI keeps 1.6 (upper bound of 1.2D + 1.6L).
 *
 * Hand case (9 piles, SBC): P=6000 kN service, D600 @ 1800, col 500x500, cover 75,
 * fcu=30 (f'c=24), fy=400, no moments. Pu = 10200 kN (x1.7); max pile reaction 1133.33 kN.
 *   Punching (SBC 304 Table 22.6.5.2 printed*sqrt(f'c) governs):
 *     capacity stress 0.75*0.33*sqrt(24) = 1.2125 MPa needs (2000+4d)d >= 10200e3/1.2125 = 8.412e6 -> d >= 1253.
 *   One-way (Eq 22.5.5.1 printed) with CAP-SHEAR-1 (13.4.2.5, printed): the outer pile row at 1800 mm
 *     is within (1800-(250+d)+300)/600 of full; at d = 1255 the section is at 1505, distOut 295, fraction 0.99167,
 *     Vu = 3 x 1133.33 x 0.99167 = 3371.7 kN -> 0.6024 vs 0.6246 MPa passes.
 *     Punching governs: t = 1350 mm (d = 1255): punch 10200e3/(4*(500+1255)*1255) = 1.1578 vs 1.2125 MPa; both pass.
 *   Flexure: As req 4245.8 mm2, min steel 0.0020*4460*1350 = 12042 governs (provided 12252.2).
 *   ACI at 1.6 keeps t = 1300 (ACI figures below), flexure 11935.65 vs As,min 0.0020*4560*1300 = 11856 (Table 7.6.1.1).
 *
 * Small case (4 piles, SBC, P=600 service, D500 @ 1500, col 400): 1.7 x 600 = 1020 kN, reaction 255 kN,
 *   starts at t=400 -> one step to t=450 (d=355): punch 1020e3/(4*(400+355)*355) = 0.9514 vs 1.2125;
 *   beam 255*2*0.89 = 453.9 kN -> 0.5812 vs 0.6246 (pile at 750 vs section 555: distOut 195 -> fraction 0.89); both pass.
 * (Hand arithmetic reproduced by an independent script that matched all old 1.6 values first.)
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
        assertEquals(1350.0, r.capThickness, 0.01)
        assertEquals(1.1577621, r.punchingShearStress, 0.0005)
        assertEquals(1.2124974, r.punchingShearCapacity, 0.0005)
        assertTrue(r.punchingShearOk)
        assertEquals(0.5891638, r.beamShearStress, 0.0005)  // CAP-EDGE-1: cap 4560, 3371.7e3/(4560*1255)
        assertEquals(0.6246199, r.beamShearCapacity, 0.0005)
        assertTrue(r.beamShearOk)
        assertEquals(12160.00, r.flexuralReinforcement.requiredArea, 0.5)  // 5270 kN.m per direction, upper layer d = 1230
        assertEquals(12566.37, r.flexuralReinforcement.area, 1.0)
        assertTrue(r.flexuralReinforcement.area >= 12312.0)  // min steel 0.0020Ag at the final thickness
    }

    @Test fun aciIteratesToSameThickness() {
        val r = ACIPileFoundation().designPileCap(big)
        assertEquals(1300.0, r.capThickness, 0.01)
        assertEquals(1.1681532, r.punchingShearStress, 0.0005)
        assertTrue(r.punchingShearOk)
        assertTrue(r.beamShearOk)
        assertEquals(11935.65, r.flexuralReinforcement.requiredArea, 1.0)  // upper layer d = 1180, 4960 kN.m; As,min 0.0020*4560*1300 = 11856 is just below
        assertEquals(11938.05, r.flexuralReinforcement.area, 1.0)  // 38 T20 @ 120
    }

    @Test fun aciUsesMaxPileReactionWithMoments() {
        // ACI-CAP-MOM-1: 4 piles D600@1800, col 400, P=2000 service, Mx=50.
        // Rmax = 800 + 80*0.9/3.24 = 822.2 kN (was the 800 average). With CAP-SHEAR-1 (ACI 318-14
        // 13.4.2.5 = SBC 304-CR-18 13.4.2.5, printed) the pile at 900 mm straddles the moving
        // section: fraction (900-200-d+300)/600. Beam shear still governs: t = 750 (d = 655),
        // fraction 0.575, Vu = 945.6 kN, beam 0.5639 vs 0.6246 MPa; flexure governs
        // over As,min 0.0020*2760*750 = 4140 (Table 7.6.1.1): As = 5084.01 mm2 (lower layer d = 655, 1120 kN.m about the face). Before CAP-SHEAR-1: t = 1150 with the row in full.
        val r = ACIPileFoundation().designPileCap(
            PileCapInput(axialLoad = 2000.0, momentX = 50.0, numberOfPiles = 4, pileDiameter = 600.0,
                pileSpacing = 1800.0, columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 30.0, fy = 400.0)
        )
        assertEquals(750.0, r.capThickness, 0.01)
        assertEquals(0.523042, r.beamShearStress, 0.0005)  // 945.6e3/(2760*655)
        assertEquals(0.624620, r.beamShearCapacity, 0.0005)
        assertTrue(r.beamShearOk)
        assertEquals(5084.01, r.flexuralReinforcement.requiredArea, 1.0)  // independent script of the same statics
        assertTrue(r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea)
    }

    @Test fun smallCaseStopsAfterOneStep() {
        val r = SBCPileFoundation().designPileCap(small)
        assertEquals(450.0, r.capThickness, 0.01)  // 400 fails beam shear, 450 passes
        assertEquals(0.9514, r.punchingShearStress, 0.0005)
        assertTrue(r.punchingShearOk)
        assertTrue(r.beamShearOk)
    }
}
