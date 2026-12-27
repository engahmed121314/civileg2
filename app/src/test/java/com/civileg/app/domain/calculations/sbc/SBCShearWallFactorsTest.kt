// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * SBC 304 has no gamma_c/gamma_s material factors (ACI 318-14 format): concrete works at the
 * Whitney block stress 0.85.f'c on cylinder f'c = 0.8.fcu (22.2.2.4, Eq 22.4.2.2)
 * and steel at fy under phi (Table 21.2.1).
 *
 * Hand calculation (Lw=3000, bw=300, fcu=25, fy=400, axial=2000 kN, moment=0, cover=40), engine layout from
 * sbcFlexure. Vu = 100 kN does not exceed 0.5 phi Vc = 0.5 x 0.75 x 612 = 229.5 kN, so Table 11.6.1's row governs
 * the distributed minimums instead of the 0.0025 of 11.6.2 a: rho_l = 0.0015 for bars 16 mm or smaller at
 * fy < 420, i.e. 1350 mm2 on this wall.
 *   f'c = 25 (entered strength), block stress 0.85 f'c = 21.25 MPa; layout 20 bars of 10 mm at 345 mm
 *   Ast = 20 x 78.54 = 1570.8 mm2; Ag = 900000 mm2
 *   Po = (0.85 x 25 x (900000 - 1570.8) + 400 x 1570.8)/1000 = 19719.9 kN  (steel at fy, no gamma factors)
 *   phi Pn,max = 0.65 x 0.80 x Po = 10254.4 kN (22.4.2.1, tied)
 *   Pu = 2000: the section solve puts c = 484.0 mm, a = beta1 c = 411.4 mm, eps_t > 0.005 -> phi = 0.90
 *   phi Mn = 3317.0 kN.m (the axial load itself adds to the moment capacity)
 * Pre-fix (0.67fcu/1.5, fy/1.15, extra 0.85 on both terms) gave a lower phi Pn and used steel at fy/1.15.
 */
class SBCShearWallFactorsTest {

    private fun input() = ShearWallInput(
        wallType = WallType.ORDINARY,
        wallLength = 3000.0,
        wallThickness = 300.0,
        wallHeight = 3000.0,
        numberOfStories = 1,
        axialLoad = 2000.0,
        shearForce = 100.0,
        bendingMoment = 0.0,
        fcu = 25.0,
        fy = 400.0,
        fyv = 400.0,
        clearCover = 40.0
    )

    @Test
    fun axialCapacityUsesWhitneyBlockOnCylinderStrength() {
        val res = SBCShearWall().designWall(input())
        assertEquals(10254.4, res.axialCapacity, 10254.4 * 0.01)
    }

    @Test
    fun momentCapacityUsesSteelAtFyNotFyOverGammaS() {
        val res = SBCShearWall().designWall(input())
        assertEquals(3317.0, res.momentCapacity, 3317.0 * 0.01)
    }
}
