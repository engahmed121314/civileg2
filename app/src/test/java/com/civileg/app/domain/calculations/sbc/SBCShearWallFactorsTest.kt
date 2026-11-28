package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * SBC 304 has no gamma_c/gamma_s material factors (ACI 318-14 format): concrete works at the
 * Whitney block stress 0.85.f'c on cylinder f'c = 0.8.fcu (22.2.2.4, Eq 22.4.2.2 printed
 * pp.172-173) and steel at fy under phi (Table 21.2.1, printed pp.167-168).
 *
 * Hand calculation (Lw=3000, bw=300, fcu=25, fy=400, axial=2000 kN, moment=0, cover=40):
 *   block stress = 0.85 x 0.8 x 25 = 17 MPa; d = 2400; Ag = 900000
 *   Iteration: a = Pu/(0.85f'c.b) = 2e6/(17x300) = 392.16 -> lever arm = 2203.9 mm
 *   AsRequired = 0 (axial only) -> 4 T16 tension (804.2) + 2 T16 compression (402.1),
 *   distributed = 0.0025x300x1000x3 = 2250 -> totalAs = 3456.4 mm2
 *   Pn = (17 x (900000-3456.4) + 400 x 3456.4)/1000 = 16623.8 kN; phi.Pn = 0.65x = 10805.5 kN
 *   Mn = (804.2x400x2203.9 + 2e6x900)/1e6 = 2509.0 kN.m; phi.Mn = 2258.1 kN.m
 * Pre-fix (0.67fcu/1.5, fy/1.15, extra 0.85 on both terms): phi.Pn = 6195.5, phi.Mn = 2174.9.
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
        assertEquals(10805.5, res.axialCapacity, 10805.5 * 0.01)
    }

    @Test
    fun momentCapacityUsesSteelAtFyNotFyOverGammaS() {
        val res = SBCShearWall().designWall(input())
        assertEquals(2258.1, res.momentCapacity, 2258.1 * 0.01)
    }
}
