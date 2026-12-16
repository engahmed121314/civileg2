package com.civileg.app.domain.calculations

import com.civileg.app.domain.*
import com.civileg.app.domain.calculations.sbc.SBCShearWall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * Boundary element length against the clause that sets it, 18.10.6.4(a): from the extreme compression fiber the
 * boundary element extends at least the greater of c - 0.1 lw and c/2.
 *
 * Wall 4000 x 300, fcu 30, fy 420, Pu 200 kN, Mu 30000 kN.m. The engine clamps the neutral axis depth to 0.5 d, and
 * d = 0.8 lw, so the deepest c it can report is 0.4 lw = 1600 mm; a moment this large saturates that clamp, which is
 * what makes the expected number a hand number rather than whatever the engine happens to return.
 *
 * The clause value there is max(1600 - 400, 800) = 1200 mm. For an ordinary wall this engine takes max(c, lw/4) =
 * max(1600, 1000) = 1600 mm, and the Lw/3 cap used to cut that to 1333.3 mm. The clause sets a minimum, so the cap
 * was cutting a length the clause allows: the defect was the cap, not the expression. Its 1% minimum longitudinal
 * steel is 0.01 x beLength x bw, which is what requiredArea reports while the axial term stays negative
 * (0.85 x 24 x 1600 x 300 = 9.8 MN against Pu x beLength/lw = 80 kN), so 0.01 x 1600 x 300 = 4800 mm2, where the
 * capped length gave 4000 mm2.
 */
class ShearWallBoundaryExtentTest {

    private fun input() = ShearWallInput(
        wallType = WallType.ORDINARY,
        wallLength = 4000.0,
        wallThickness = 300.0,
        wallHeight = 3000.0,
        numberOfStories = 10,
        axialLoad = 200.0,
        shearForce = 600.0,
        bendingMoment = 30000.0,
        fcu = 30.0,
        fy = 420.0,
        fyv = 250.0,
        clearCover = 25.0
    )

    @Test
    fun `SBC ordinary boundary element is not cut below the clause length by the old cap`() {
        val (type, be) = SBCShearWall().designBoundaryElements(input())
        assertEquals(BoundaryElementType.STANDARD, type)
        assertNotNull(be)
        assertEquals("0.01 x 1600 x 300", 4800.0, be!!.requiredArea, 1e-6)
    }
}
