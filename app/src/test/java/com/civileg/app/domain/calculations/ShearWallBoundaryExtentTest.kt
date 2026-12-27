// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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
 * Wall 4000 x 300, fcu 30, fy 420, Pu 200 kN, Mu 30000 kN.m. d = 0.8 lw = 3200 mm, fcDesign = 20.4, k = 6120.
 * Equilibrium: rhs = 30.0e9 + 2.0e5 x 1200 = 3.024e10; a = 3200 - sqrt(3200^2 - 2 x 3.024e10 / 6120) = 2601.96 mm,
 * T = 6120 x 2601.96 - 2.0e5 = 15724 kN, c = 2601.96 / 0.85 = 3061.13 mm.
 *
 * The clause value for an ordinary wall is max(c, lw/4) = 3061.13 mm, and the Lw/3 cap used to cut that to 1333.3 mm.
 * The clause sets a minimum, so the cap was cutting a length the clause allows: the defect was the cap, not the
 * expression. The 1% minimum longitudinal steel is 0.01 x beLength x bw, which is what requiredArea reports while the
 * axial term stays negative (fcDesign x zone x bw = 16.3 MN against Pu x zone/lw = 133 kN), so
 * 0.01 x 3061.13 x 300 = 9183.4 mm2, where the capped length gave 4000 mm2.
 * The neutral axis clamp this input used to sit on (0.5 d = 1600 mm) is gone as well, so the depth here is the
 * equilibrium's own; with the clamp still in place the zone would be 1200 mm and the steel 3600 mm2.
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
    fun `SBC boundary element takes the clause zone, 2661 mm, not the capped 1333`() {
        val design = SBCShearWall().designBoundaryElements(input())
        assertEquals(BoundaryElementType.SPECIAL, design.type)
        assertEquals("max(3061.13 - 400, 3061.13/2)", 2661.13, design.lengthMm, 0.5)
    }
}
