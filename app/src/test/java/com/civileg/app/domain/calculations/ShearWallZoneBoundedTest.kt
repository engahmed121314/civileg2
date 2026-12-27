// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.*
import com.civileg.app.domain.calculations.aci.ACIShearWall
import com.civileg.app.domain.calculations.sbc.SBCShearWall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The boundary zone is bounded by the wall it belongs to, and a wall the block model has no depth for refuses.
 *
 * Wall 4000 x 300, fcu 30, fy 420. Both engines carry the same block stress here: 0.85 x 0.8 x 30 = 0.85 x 24 = 20.4,
 * so k = 20.4 x 300 = 6120 in both, and the axial force the block carries at a = lw is pMax = 6120 x 4000 = 24480 kN.
 *
 *  - Pu 20000 kN, Mu 0: a = Pu/k = 3268.0 mm, c = 3845.0 mm, clause zone max(c - 400, c/2) = 3445.0 mm, inside the
 *    wall, so the zone is reported.
 *  - Pu 24000 kN, Mu 0: a = 3921.6 mm, c = 4613.6 mm, and the clause zone would be 4213.6 mm on a 4000 mm wall. No
 *    zone is produced: a zone longer than the wall is not a number this model can report.
 *  - Pu 30000 kN, Mu 0: above pMax = 24480 kN, so the block has no depth inside the wall at all. No zone is produced,
 *    and on the ACI page the bound is stated with the axial demand in it.
 */
class ShearWallZoneBoundedTest {

    private fun input(pu: Double, mu: Double = 0.0) = ShearWallInput(
        wallType = WallType.SPECIAL,
        wallLength = 4000.0,
        wallThickness = 300.0,
        wallHeight = 3000.0,
        numberOfStories = 10,
        axialLoad = pu,
        shearForce = 0.0,
        bendingMoment = mu,
        fcu = 30.0,
        fy = 420.0,
        fyv = 250.0,
        clearCover = 25.0
    )

    @Test
    fun `the SBC trigger is the clause stress test, not a c over d threshold`() {
        // Mu 4000 kN.m, Pu 3000 kN on the same wall: the extreme fibre stress is 3000e3/(300 x 4000) +
        // 6 x 4000e6/(300 x 4000^2) = 2.50 + 5.00 = 7.50 MPa, above 0.2 f'c = 6.0 MPa, so 18.10.6.3 requires a special
        // boundary element. The depth that comes with it is shallow: the block carries the axial load alone,
        // a = 3000e3/6120 = 490.2 mm, c = 576.7 mm, c/d = 0.18, which the app's old c/d > 0.3 trigger read as no
        // element at all. Zone = max(576.7 - 400, 576.7/2) = 288.4 mm.
        val design = SBCShearWall().designBoundaryElements(input(3000.0, 4000.0))
        assertEquals("the stress test governs, not c/d", BoundaryElementType.SPECIAL, design.type)
        assertEquals(288.35, design.lengthMm, 0.5)
    }

    @Test
    fun `SBC zone inside the wall is still produced, 3445 mm`() {
        val design = SBCShearWall().designBoundaryElements(input(20000.0))
        assertEquals(BoundaryElementType.SPECIAL, design.type)
        assertEquals("max(3845.0 - 400, 3845.0/2)", 3445.0, design.lengthMm, 0.5)
    }

    @Test
    fun `SBC zone that would run past the wall is not produced`() {
        val design = SBCShearWall().designBoundaryElements(input(24000.0))
        assertEquals("the element is still required", BoundaryElementType.SPECIAL, design.type)
        assertTrue("but no zone is sized", design.lengthMm.isNaN())
        assertNotNull("and the reason is stated", design.refusal)
    }

    @Test
    fun `SBC axial demand past what the block carries at a = lw produces no zone`() {
        val design = SBCShearWall().designBoundaryElements(input(30000.0))
        assertTrue(design.lengthMm.isNaN())
        assertNotNull(design.refusal)
    }

    @Test
    fun `ACI axial demand past pMax produces no zone`() {
        val (_, be) = ACIShearWall().designBoundaryElements(input(30000.0))
        assertNull(be)
    }

    @Test
    fun `the ACI page states the bound instead of printing a zone`() {
        val r = ACIShearWall().designWall(input(30000.0))
        assertTrue(
            "the refusal names the axial demand",
            r.unassessed.any { it.contains("Boundary element (18.10.6.4)") && it.contains("30000") && it.contains("24480") }
        )
        assertNull("and no zone is reported", r.boundaryElementReinforcement)
    }
}
