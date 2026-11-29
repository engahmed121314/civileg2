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
 *   One-way (Eq 22.5.5.1 printed p.173): Vu = 1066.67 x 9/2 = 4800 kN needs
 *     d >= 4800e3 / (0.75*0.17*sqrt(24)*4460) = 1722.8 mm -> governs
 *   Steps of 50 from t=450: t = 1850 mm (d = 1755):
 *     punch 0.6064 vs 1.2125 MPa; beam 0.6132 vs 0.6246 MPa; both pass.
 *   Flexure: As req 2846.5 mm2, min steel 0.0020*4460*1850 = 16502 governs -> 44T22@101
 *     (SBC, prov 16725.8); ACI rhoMin 0.0035*b*d = 27395.6 governs -> 35T32@127 (prov 28148.7).
 *   Before CAP-THICK-1 the same case stopped at t=450 and reported punching 7.91 > 1.21 MPa.
 *
 * Small case (4 piles, P=600 service, D500 @ 1500, col 400): starts at t=400, one step to
 *   t=450 (d=355): punch 0.8954 vs 1.2125; beam 0.6146 vs 0.6246; both pass.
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
        assertEquals(1850.0, r.capThickness, 0.01)
        assertEquals(0.6064396, r.punchingShearStress, 0.0005)
        assertEquals(1.2124974, r.punchingShearCapacity, 0.0005)
        assertTrue(r.punchingShearOk)
        assertEquals(0.6132383, r.beamShearStress, 0.0005)
        assertEquals(0.6246199, r.beamShearCapacity, 0.0005)
        assertTrue(r.beamShearOk)
        assertEquals(2846.49, r.flexuralReinforcement.requiredArea, 0.5)
        assertEquals(16725.84, r.flexuralReinforcement.area, 1.0)
        assertTrue(r.flexuralReinforcement.area >= 16502.0)  // min steel 0.0020Ag at the final thickness
    }

    @Test fun aciIteratesToSameThickness() {
        val r = ACIPileFoundation().designPileCap(big)
        assertEquals(1850.0, r.capThickness, 0.01)
        assertEquals(0.6064396, r.punchingShearStress, 0.0005)
        assertTrue(r.punchingShearOk)
        assertTrue(r.beamShearOk)
        assertEquals(27395.55, r.flexuralReinforcement.requiredArea, 1.0)  // rhoMin * b * d governs
        assertEquals(28148.67, r.flexuralReinforcement.area, 1.0)
    }

    @Test fun aciUsesMaxPileReactionWithMoments() {
        // ACI-CAP-MOM-1: 4 piles D600@1800, col 400, P=2000 service, Mx=50.
        // Rmax = 800 + 80*0.9/3.24 = 822.2 kN (was the 800 average). Beam shear governs the
        // thickness: t = 1150 (d = 1055), beam 0.6089 vs 0.6246 MPa; flexure is rhoMin-governed:
        // As = 0.0035*2560*1055 = 9452.8 mm2. Before the fix: t = 1100 with the average reaction.
        val r = ACIPileFoundation().designPileCap(
            PileCapInput(axialLoad = 2000.0, momentX = 50.0, numberOfPiles = 4, pileDiameter = 600.0,
                pileSpacing = 1800.0, columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 30.0, fy = 400.0)
        )
        assertEquals(1150.0, r.capThickness, 0.01)
        assertEquals(0.608873, r.beamShearStress, 0.0005)
        assertEquals(0.624620, r.beamShearCapacity, 0.0005)
        assertTrue(r.beamShearOk)
        assertEquals(9452.80, r.flexuralReinforcement.requiredArea, 0.5)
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
