package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.PileCapInput
import com.civileg.app.domain.calculations.aci.ACIPileFoundation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * CAP-THICK-1: pile cap thickness is now sized for punching and one-way shear by
 * iterating +50 mm from the lower bound max(300, dPile/2+150) until all checks pass
 * (capped at 2500 mm, where the result still fails honestly).
 *
 * Hand case (9 piles): P=6000 kN service, D600 @ 1800, col 500x500, cover 75,
 * fcu=30 (f'c=24), fy=400, no moments. Pu = 9600 kN (x1.6); max pile reaction 1066.67.
 *   Punching (SBC 304 Table 22.6.5.2 printed p.178, 0.33*sqrt(f'c) governs):
 *     capacity stress 0.75*0.33*sqrt(24) = 1.2125 MPa needs (2000+4d)d >= 7.917e6 -> d >= 1177
 *   One-way (Eq 22.5.5.1 printed p.173) with CAP-SHEAR-1 (SBC 304-CR-18 13.4.2.5, printed p.97):
 *     a pile centre dPile/2 or more outside the section (at d from the column face) contributes
 *     its full reaction, dPile/2 or more inside contributes zero, linear interpolation between.
 *     The outer pile row at 1800 mm stays fully outside while 1800-(250+d) >= 300, i.e. d <= 1250;
 *     punching needs d >= 1177, so at the governing step the row counts in full: Vu = 3x1066.67 =
 *     3200 kN needs d >= 3200e3/(0.6246*4460) = 1148.6. Punching governs: t = 1300 mm (d = 1205):
 *     punch 1.1682 vs 1.2125 MPa; beam 0.5954 vs 0.6246 MPa; both pass.
 *     (Before CAP-SHEAR-1 the full n/2 model counted 4.5 piles and drove t to 1850 mm.)
 *   Flexure: As req 4162.5 mm2, min steel 0.0020*4460*1300 = 11596 governs (SBC, prov 11623.9);
 *     ACI rhoMin 0.0035*b*d = 18810.05 governs (prov 19144.1).
 *   Before CAP-THICK-1 the same case stopped at t=450 and reported punching 7.91 > 1.21 MPa.
 *
 * Small case (4 piles, P=600 service, D500 @ 1500, col 400): starts at t=400 (13.4.2.1: d >= 300
 *   -> t >= 300+cover+20 = 395), one step to t=450 (d=355): punch 0.8954 vs 1.2125;
 *   beam 0.5470 vs 0.6246 (pile at 750 vs section at 555: distOut 195 -> fraction 0.89); both pass.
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
        assertEquals(1300.0, r.capThickness, 0.01)
        assertEquals(1.1681532, r.punchingShearStress, 0.0005)
        assertEquals(1.2124974, r.punchingShearCapacity, 0.0005)
        assertTrue(r.punchingShearOk)
        assertEquals(0.5954264, r.beamShearStress, 0.0005)
        assertEquals(0.6246199, r.beamShearCapacity, 0.0005)
        assertTrue(r.beamShearOk)
        assertEquals(4162.54, r.flexuralReinforcement.requiredArea, 0.5)
        assertEquals(11623.89, r.flexuralReinforcement.area, 1.0)
        assertTrue(r.flexuralReinforcement.area >= 11596.0)  // min steel 0.0020Ag at the final thickness
    }

    @Test fun aciIteratesToSameThickness() {
        val r = ACIPileFoundation().designPileCap(big)
        assertEquals(1300.0, r.capThickness, 0.01)
        assertEquals(1.1681532, r.punchingShearStress, 0.0005)
        assertTrue(r.punchingShearOk)
        assertTrue(r.beamShearOk)
        assertEquals(18810.05, r.flexuralReinforcement.requiredArea, 1.0)  // rhoMin * b * d governs
        assertEquals(19144.08, r.flexuralReinforcement.area, 1.0)
    }

    @Test fun aciUsesMaxPileReactionWithMoments() {
        // ACI-CAP-MOM-1: 4 piles D600@1800, col 400, P=2000 service, Mx=50.
        // Rmax = 800 + 80*0.9/3.24 = 822.2 kN (was the 800 average). With CAP-SHEAR-1 (ACI 318-14
        // 13.4.2.5 = SBC 304-CR-18 13.4.2.5, printed p.97) the pile at 900 mm straddles the moving
        // section: fraction (900-200-d+300)/600. Beam shear still governs: t = 750 (d = 655),
        // fraction 0.575, Vu = 945.6 kN, beam 0.5639 vs 0.6246 MPa; flexure is rhoMin-governed:
        // As = 0.0035*2560*655 = 5868.8 mm2. Before CAP-SHEAR-1: t = 1150 with the row in full.
        val r = ACIPileFoundation().designPileCap(
            PileCapInput(axialLoad = 2000.0, momentX = 50.0, numberOfPiles = 4, pileDiameter = 600.0,
                pileSpacing = 1800.0, columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 30.0, fy = 400.0)
        )
        assertEquals(750.0, r.capThickness, 0.01)
        assertEquals(0.563905, r.beamShearStress, 0.0005)
        assertEquals(0.624620, r.beamShearCapacity, 0.0005)
        assertTrue(r.beamShearOk)
        assertEquals(5868.80, r.flexuralReinforcement.requiredArea, 0.5)
        assertTrue(r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea)
    }

    @Test fun smallCaseStopsAfterOneStep() {
        val r = SBCPileFoundation().designPileCap(small)
        assertEquals(450.0, r.capThickness, 0.01)  // 400 fails beam shear, 450 passes
        assertEquals(0.8954, r.punchingShearStress, 0.0005)
        assertTrue(r.punchingShearOk)
        assertTrue(r.beamShearOk)
    }
}
