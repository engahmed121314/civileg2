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
 * Finding 12: pile-cap moment, shear and material factors.
 *
 * Golden vector (hand calc): 4 piles 2x2, s=2400 mm, D=800 mm, column 500x500,
 * cover 75, fcu=25 entered as f'c = 25, fy=420, service axial=1750 kN, no moment.
 *   cap edge = pile edge + overhang max(0.3D,150)=240: 2400 + 800 + 2x240 = 3680 mm square.
 *   Service load factored by 1.7 (SBC) / 1.6 (ACI, same engine twin): Pu = 2975 / 2800 kN, pile reaction 743.75 / 700 kN.
 *   Thickness iterated +50 mm from max(300+75+20, D/2+150) = 550 until punching and one-way shear pass: t = 700, d = 605 (>= 300, 13.4.2.1).
 *   Punching (22.6.5.2 min-of-3): bo = 4x(500+605) = 4420; phi.vc = 0.75 x 0.33 x sqrt(25) = 1.2375 MPa (the 0.33 term governs);
 *     SBC stress 2975e3/(4420x605) = 1.1125, ACI 2800e3/(4420x605) = 1.0471 -> OK.
 *   One-way at d (22.5.5.1): section at 250+605 = 855 from the centre, pile centres at 1200 (pile spans 800..1600),
 *     fraction (1600-855)/800 = 0.93125 (13.4.2.5); SBC Vu = 2x743.75x0.93125 = 1385.3 kN -> 1385.3e3/(3680x605) = 0.6222 MPa;
 *     ACI Vu = 2x700x0.93125 = 1303.75 kN -> 0.5856 MPa; both vs phi 0.17.sqrt(25) = 0.6375 -> OK.
 *   Flexure (13.4.2.2, piles outside the column face): Mu = 2 x R x (1200-250)/1000 = 1413.1 (SBC) / 1330.0 (ACI) kN.m.
 *     The second layer sits 25 mm higher (d = 580); the larger steel is reported:
 *     SBC Rn = 1413.1e6/(0.9x3680x580^2) = 1.2683, As = 6650.3 mm2; ACI As = 6247.1 mm2 (both above As,min = 0.0018x3680x700 = 4637, Table 7.6.1.1 / 8.6.1.1).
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
        assertEquals(700.0, res.capThickness, 1e-9)
        assertEquals(3680.0, res.capWidth, 1e-9)
        assertTrue(res.punchingShearOk)
        assertEquals(1.1125, res.punchingShearStress, 0.001)
        assertEquals(1.2375, res.punchingShearCapacity, 0.001)
        assertTrue(res.beamShearOk)
        assertEquals(0.6222, res.beamShearStress, 0.001)
        assertEquals(0.6375, res.beamShearCapacity, 0.001)
        assertEquals(6650.3, res.flexuralReinforcement.requiredArea, 6650.3 * 0.01)
        assertTrue(res.flexuralReinforcement.area + 1e-6 >= res.flexuralReinforcement.requiredArea)
    }

    @Test
    fun `aci twin produces the same geometry and checks`() {
        val res = ACIPileFoundation().designPileCap(golden())
        assertEquals(700.0, res.capThickness, 1e-9)
        assertTrue(res.punchingShearOk)
        assertEquals(1.0471, res.punchingShearStress, 0.001)
        assertTrue(res.beamShearOk)
        assertEquals(0.5856, res.beamShearStress, 0.001)
        assertEquals(6247.1, res.flexuralReinforcement.requiredArea, 6247.1 * 0.01)
        assertTrue(res.flexuralReinforcement.area + 1e-6 >= res.flexuralReinforcement.requiredArea)
    }

    @Test
    fun `pile centre within dpile-2 of the shear section counts partially (13-4-2-5)`() {
        // s = 1500: cap 1500 + 800 + 480 = 2780 mm. Pile centre at 750 mm; the one-way section at 250 + 605 = 855 leaves the
        // centre 105 mm INSIDE it -> fraction (-105+400)/800 = 0.36875; without the rule the full 743.75 kN would be used.
        // Vu = 2 x 743.75 x 0.36875 = 548.5 kN -> 548.5e3/(2780x605) = 0.3261 MPa.
        val res = SBCPileFoundation().designPileCap(golden().copy(pileSpacing = 1500.0))
        assertEquals(0.3261, res.beamShearStress, 0.001)
        assertTrue(res.beamShearOk)
        // Column punching takes the full factored column load (no pile deduction): 2975e3/(4420x605) = 1.1125 MPa.
        assertEquals(1.1125, res.punchingShearStress, 0.001)
        assertTrue(res.punchingShearOk)
    }
}
