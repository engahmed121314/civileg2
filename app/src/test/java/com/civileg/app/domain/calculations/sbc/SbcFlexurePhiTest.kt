// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-18 Table 21.2.2: φ for moment and axial force is 0.65 at or below εty, 0.90 at or
 * above 0.005, and 0.65 + 0.25 (εt - εty) / (0.005 - εty) between, with εty = fy / Es by 21.2.2.1.
 *
 * The SBC solve used to rewrite the neutral axis to c <= 0.3 d inside its iteration and size the steel at a nominal
 * moment, so a wall past the limit was sized from a lever arm the section does not have. It now solves φ and the
 * section together, in the same shape the ACI engine reports.
 *
 * Wall Lw 4000, h 300, fcu 30: f'c = 24 MPa, beta1 = 0.85, d = 3200 mm, so the old clamp sat at c = 960 mm.
 */
class SbcFlexurePhiTest {

    private fun wall(pu: Double, mu: Double) = ShearWallInput(
        wallType = WallType.SPECIAL,
        wallLength = 4000.0,
        wallThickness = 300.0,
        wallHeight = 3000.0,
        numberOfStories = 1,
        axialLoad = pu,
        shearForce = 300.0,
        bendingMoment = mu,
        fcu = 30.0,
        fy = 420.0,
        fyv = 420.0,
        clearCover = 25.0,
        clearHeight = 3000.0,
        shearDepth = 3200.0
    )

    @Test
    fun `a wall past the tension-controlled limit is not clamped into it`() {
        val s = SBCShearWall().sbcFlexuralState(wall(8000.0, 3000.0))

        assertTrue("the section must be deeper than the old 0.3 d clamp: c = ${s.c}", s.c > 0.3 * 3200.0)
        assertTrue("and past the tension-controlled strain: epsT = ${s.epsT}", s.epsT < 0.005)
        assertTrue("so phi is below 0.90: ${s.phi}", s.phi < 0.9)
        assertTrue("but above the compression-controlled value: ${s.phi}", s.phi > 0.65)
    }

    @Test
    fun `a compression-controlled wall takes 0_65`() {
        val s = SBCShearWall().sbcFlexuralState(wall(14000.0, 4000.0))
        assertEquals("εt at or below εty takes the compression-controlled value", 0.650, s.phi, 0.001)
    }

    @Test
    fun `the steel asked for is at least what the clamped solve asked for`() {
        val s = SBCShearWall().sbcFlexuralState(wall(8000.0, 3000.0))
        // The old solve: a nominal moment with the section clamped to a = 0.3 d beta1 = 816 mm.
        val clampedA = 0.3 * 3200.0 * 0.85
        val oldAsReq = maxOf(0.0, (3000.0 * 1e6 - 8000.0 * 1000.0 * (3200.0 - 2000.0)) /
            (420.0 * (3200.0 - clampedA / 2.0)))

        assertTrue("new ${s.asReq} vs old $oldAsReq", s.asReq >= oldAsReq - 1e-6)
    }

    @Test
    fun `Grade 420 takes the permitted ety of 0_002, other grades take fy over Es`() {
        // 21.2.2.1: ety = fy / Es, and Grade 420 may be taken as 0.002.
        val wall = SBCShearWall()
        // epsT 0.0025 at Grade 420: 0.65 + 0.25 (0.0025 - 0.002) / (0.005 - 0.002) = 0.6917.
        assertEquals(0.6917, wall.sbcPhi(0.0025, 420.0), 1e-4)
        // Grade 500 carries no permission: ety = 0.0025, so at epsT 0.0035 the transition gives 0.75.
        assertEquals(0.75, wall.sbcPhi(0.0035, 500.0), 1e-4)
        assertEquals("the bands themselves are unchanged", 0.90, wall.sbcPhi(0.005, 420.0), 1e-9)
        assertEquals(0.65, wall.sbcPhi(0.002, 420.0), 1e-9)
    }
}
