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
 * cover 75, fcu=25 (f'c=0.8x25=20), fy=420, service axial=1750 kN, no moment.
 *   cap edge = pile edge + overhang max(0.3D,150)=240: 2400 + 800 + 2x240 = 3680 mm square.
 *   Service load factored by 1.7 (SBC) / 1.6 (ACI, same engine twin): Pu = 2975 / 2800 kN, pile reaction 743.75 / 700 kN.
 *   Thickness iterated +50 mm from max(300+75+20, D/2+150) = 550 until punching and one-way shear pass: t = 750, d = 655 (>= 300, 13.4.2.1).
 *   Punching (22.6.5.2 min-of-3): bo = 4x(500+655) = 4620; vc = min(0.33, 0.51, 0.083(2+40x655/4620)) sqrt(20) = 1.4758 MPa,
 *     phi.vc = 1.1069; SBC stress 2975e3/(4620x655) = 0.9831, ACI 2800e3/(4620x655) = 0.9253 -> OK.
 *   One-way at d (22.5.5.1): section at 250+655 = 905 from the centre, pile centres at 1200 -> centre 295 mm outside,
 *     fraction (295+400)/800 = 0.86875 (13.4.2.5); SBC Vu = 2x743.75x0.86875 = 1292.3 kN -> 1292.3e3/(3680x655) = 0.5361 MPa;
 *     ACI Vu = 2x700x0.86875 = 1216.3 kN -> 0.5046 MPa; both vs phi 0.17.sqrt(20) = 0.5702 -> OK.
 *   Flexure (13.4.2.2, piles outside the column face): Mu = 2 x R x (1200-250)/1000 = 1413.1 (SBC) / 1330.0 (ACI) kN.m.
 *     The second layer sits 25 mm higher (d = 630); the larger steel is reported:
 *     SBC As = 6134.5 mm2, ACI As = 5761.8 mm2 (both above As,min = 0.0018x3680x750 = 4968, Table 7.6.1.1 / 8.6.1.1).
 * Before the fix the SBC engine used one pile only, an unsourced 0.24.sqrt(fcu) punching coefficient and
 * ECP gamma_c/gamma_s material factors that do not exist in SBC 304. Values recomputed with an independent script of
 * the same statics (it reproduced the 1350 mm / 1.1578 MPa / 12160 mm2 SBC case of SBCPileCapThicknessIterationTest).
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
        assertEquals(750.0, res.capThickness, 1e-9)
        assertEquals(3680.0, res.capWidth, 1e-9)
        assertTrue(res.punchingShearOk)
        assertEquals(0.9831, res.punchingShearStress, 0.001)
        assertEquals(1.1069, res.punchingShearCapacity, 0.001)
        assertTrue(res.beamShearOk)
        assertEquals(0.5361, res.beamShearStress, 0.001)
        assertEquals(0.5702, res.beamShearCapacity, 0.001)
        assertEquals(6134.5, res.flexuralReinforcement.requiredArea, 6134.5 * 0.01)
        assertTrue(res.flexuralReinforcement.area + 1e-6 >= res.flexuralReinforcement.requiredArea)
    }

    @Test
    fun `aci twin produces the same geometry and checks`() {
        val res = ACIPileFoundation().designPileCap(golden())
        assertEquals(750.0, res.capThickness, 1e-9)
        assertTrue(res.punchingShearOk)
        assertEquals(0.9253, res.punchingShearStress, 0.001)
        assertTrue(res.beamShearOk)
        assertEquals(0.5046, res.beamShearStress, 0.001)
        assertEquals(5761.8, res.flexuralReinforcement.requiredArea, 5761.8 * 0.01)
        assertTrue(res.flexuralReinforcement.area + 1e-6 >= res.flexuralReinforcement.requiredArea)
    }

    @Test
    fun `pile centre within dpile-2 of the shear section counts partially (13-4-2-5)`() {
        // s = 1500: cap 1500 + 800 + 480 = 2780 mm. Pile centre at 750 mm; the one-way section at 250 + 655 = 905 leaves the
        // centre 155 mm INSIDE it -> fraction (-155+400)/800 = 0.30625; without the rule the full 743.75 kN would be used.
        // Vu = 2 x 743.75 x 0.30625 = 455.5 kN -> 455.5e3/(2780x655) = 0.2502 MPa.
        val res = SBCPileFoundation().designPileCap(golden().copy(pileSpacing = 1500.0))
        assertEquals(0.2502, res.beamShearStress, 0.001)
        assertTrue(res.beamShearOk)
        // Column punching takes the full factored column load (no pile deduction): 2975e3/(4620x655) = 0.9831 MPa.
        assertEquals(0.9831, res.punchingShearStress, 0.001)
        assertTrue(res.punchingShearOk)
    }
}
