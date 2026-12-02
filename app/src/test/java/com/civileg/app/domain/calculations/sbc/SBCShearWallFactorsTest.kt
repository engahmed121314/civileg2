package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * SBC 304 has no gamma_c/gamma_s material factors (ACI 318-14 format): concrete works at the
 * Whitney block stress 0.85.f'c on cylinder f'c = 0.8.fcu (22.2.2.4, Eq 22.4.2.2 printed
 * pp.172-173) and steel at fy under phi (Table 21.2.1, printed p.169).
 *
 * Hand calculation (Lw=3000, bw=300, fcu=25, fy=400, axial=2000 kN, moment=0, cover=40), engine layout from
 * sbcFlexure (rho_l >= 0.0025 per 11.6.2 a, two curtains, smallest layout):
 *   f'c = 25 (entered strength), block stress 0.85 f'c = 21.25 MPa; layout T12 @ 300 mm, 11 rows x 2 bars
 *   Ast = 11 x 2 x 113.1 = 2488.1 mm2; Ag = 900000 mm2
 *   Po = (0.85 x 25 x (900000 - 2488.1) + 400 x 2488.1)/1000 = 20067.4 kN  (steel at fy, no gamma factors)
 *   phi Pn,max = 0.65 x 0.80 x Po = 10435.0 kN (22.4.2.1, tied)
 *   Pu = 2000: c = 524.3 mm (strain compatibility, bars inside the block displace 0.85 f'c), eps_t > 0.005 -> phi = 0.90
 *   phi Mn = 3690.6 kN.m (the axial load itself adds to the moment capacity)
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
        assertEquals(10435.0, res.axialCapacity, 10435.0 * 0.01)
    }

    @Test
    fun momentCapacityUsesSteelAtFyNotFyOverGammaS() {
        val res = SBCShearWall().designWall(input())
        assertEquals(3690.6, res.momentCapacity, 3690.6 * 0.01)
    }
}
