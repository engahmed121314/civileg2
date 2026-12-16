package com.civileg.app.domain.calculations

import com.civileg.app.domain.*
import com.civileg.app.domain.calculations.sbc.SBCShearWall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * The neutral axis depth on a wall in compression over its whole depth, where the 0.4 lw clamp used to truncate it.
 *
 * Wall 4000 x 300, fcu 30, fy 420, Mu 0, Pu 10000 kN. fcDesign = 0.85 x 0.8 x 30 = 20.4, k = fcDesign x bw = 6120.
 * With no moment the quadratic's block implies T < 0, so the section is in compression over its whole depth and the
 * block carries the axial load alone: a = Pu / k = 10.0e6 / 6120 = 1634.0 mm, c = 1634.0 / 0.85 = 1922.35 mm.
 * Check: C = 6120 x 1634.0 = 10.00e6 N = 10000 kN = Pu, and T = 0.
 * 18.10.6.4(a) then puts the boundary element at max(c - 0.1 lw, c/2) = max(1522.35, 961.18) = 1522.35 mm, and its 1%
 * minimum steel at 0.01 x 1522.35 x 300 = 4567.06 mm2. The axial term in that minimum stays negative
 * (Pu x zone/lw = 3806 kN against fcDesign x zone x bw = 9317 kN), so the 1% governs.
 *
 * The engines used to coerce c to 0.5 d = 0.4 lw = 1600 mm here, which gave a 1200 mm zone and 3600 mm2: 21% short of
 * the equilibrium on a wall in compression over its whole depth.
 */
class ShearWallNeutralAxisClampTest {

    private fun input() = ShearWallInput(
        wallType = WallType.SPECIAL,
        wallLength = 4000.0,
        wallThickness = 300.0,
        wallHeight = 3000.0,
        numberOfStories = 10,
        axialLoad = 10000.0,
        shearForce = 0.0,
        bendingMoment = 0.0,
        fcu = 30.0,
        fy = 420.0,
        fyv = 250.0,
        clearCover = 25.0
    )

    @Test
    fun `a wall in full compression keeps its own neutral axis depth, 1922 mm not 1600`() {
        val (_, be) = SBCShearWall().designBoundaryElements(input())
        assertNotNull(be)
        assertEquals("0.01 x 1522.35 x 300", 4567.06, be!!.requiredArea, 0.5)
    }
}
