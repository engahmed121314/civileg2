package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.PileCapInput
import com.civileg.app.domain.calculations.aci.ACIPileFoundation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Finding 12: pile-cap moment, shear and material factors.
 *
 * Golden vector (hand calc): 4 piles 2x2, s=2400 mm, D=800 mm, column 500x500,
 * cover 75, fcu=25 (f'c=0.8x25=20), fy=420, axial=1750 kN, no moment.
 *   cap = 500 + 2x240 + 2400 = 3380 mm square; t = max(300+75+20, 800/2+150) = 550;
 *   d = 455 mm (>= 300 per 13.4.2.1, printed p.97).
 *   Punching (22.6.5.2 min-of-3, printed p.183): bo = 4x955 = 3820; piles at
 *   722.5 mm outside the section >= D/2 -> full reaction, Vu = 1750 kN;
 *   vc = min(1.476, 2.280, 2.147) = 1.4758 MPa, phi.vc = 1.1069; stress = 1.0068 -> OK.
 *   One-way at d (22.5.5.1, printed p.174): offset 950-455 = 495 >= 400 -> full;
 *   Vu = 2 piles x 437.5 = 875 kN = 0.5689 MPa vs phi 0.17.sqrt(20) = 0.5702 -> OK.
 *   Flexure (13.4.2.2, reactions at centroids): Mu = 2 x 437.5 x 0.95 = 831.25 kN.m
 *   over b = 3380 -> rho = 0.00328, As = 5037 mm2 (> As,min = 0.0018x3380x550 = 3346).
 * Before the fix the SBC engine used one pile only (Mu = 455 kN.m, As = 2823 mm2,
 * 0.56x the correct steel), an unsourced 0.24.sqrt(fcu) punching coefficient and
 * ECP gamma_c/gamma_s material factors that do not exist in SBC 304.
 */
class PileCapDesignTest {

    private fun golden() = PileCapInput(
        axialLoad = 1750.0, numberOfPiles = 4, pileDiameter = 800.0,
        pileSpacing = 2400.0, columnWidth = 500.0, columnLength = 500.0,
        fcu = 25.0, fy = 420.0, cover = 75.0
    )

    @Test
    fun `sbc pile cap - full pile line moment, 13-4-2-5 centre rule, phi factors`() {
        val res = SBCPileFoundation().designPileCap(golden())
        assertEquals(550.0, res.capThickness, 1e-9)
        assertEquals(3380.0, res.capWidth, 1e-9)
        assertTrue(res.punchingShearOk)
        assertEquals(1.0068, res.punchingShearStress, 0.001)
        assertEquals(1.1069, res.punchingShearCapacity, 0.001)
        assertTrue(res.beamShearOk)
        assertEquals(0.5689, res.beamShearStress, 0.001)
        assertEquals(0.5702, res.beamShearCapacity, 0.001)
        assertEquals(5036.9, res.flexuralReinforcement.requiredArea, 5036.9 * 0.01)
        assertTrue(res.flexuralReinforcement.area + 1e-6 >= res.flexuralReinforcement.requiredArea)
    }

    @Test
    fun `aci twin produces the same geometry and checks`() {
        val res = ACIPileFoundation().designPileCap(golden())
        assertEquals(550.0, res.capThickness, 1e-9)
        assertTrue(res.punchingShearOk)
        assertEquals(1.0068, res.punchingShearStress, 0.001)
        assertTrue(res.beamShearOk)
        assertEquals(5036.9, res.flexuralReinforcement.requiredArea, 5036.9 * 0.01)
        assertTrue(res.flexuralReinforcement.area + 1e-6 >= res.flexuralReinforcement.requiredArea)
    }

    @Test
    fun `pile centre within dpile-2 of the shear section counts partially (13-4-2-5)`() {
        // s = 1500: pile centre at 750 - 250 = 500 mm from the column face; the one-way
        // section at d = 455 leaves the centre 45 mm outside it -> fraction (45+400)/800 = 0.55625.
        // Vu = 2 x 437.5 x 0.55625 = 486.72 kN; without the rule the full 875 kN would be used.
        val res = SBCPileFoundation().designPileCap(golden().copy(pileSpacing = 1500.0))
        assertEquals(0.4313, res.beamShearStress, 0.001)
        assertTrue(res.beamShearOk)
        // Punching perimeter: centre 272.5 mm outside the section -> fraction 0.840625,
        // Vu = 4 x 437.5 x 0.840625 = 1471.1 kN -> stress 0.8464 MPa.
        assertEquals(0.8464, res.punchingShearStress, 0.001)
        assertTrue(res.punchingShearOk)
    }
}
