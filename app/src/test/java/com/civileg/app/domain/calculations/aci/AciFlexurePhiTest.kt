// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * SBC 304-CR-18 Table 21.2.2, the table this app evaluates ACI 318-14 from: φ for moment and axial
 * force is 0.65 at or below εty, 0.90 at or above 0.005, and 0.65 + 0.25 (εt - εty) / (0.005 - εty) between. 21.2.2.1
 * takes εty = fy / Es and permits 0.002 for Grade 420.
 *
 * The flexural solve used to rewrite the neutral axis to c <= 0.375 d inside the iteration and size the steel at a
 * fixed 0.90. A wall past the limit was therefore sized from a lever arm the section does not have, at a φ the section
 * has not earned, and nothing said so.
 *
 * Wall Lw 4000, h 300, fcu 30: d = 3200 mm, so the tension-controlled limit is c = 0.375 d = 1200 mm.
 */
class AciFlexurePhiTest {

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
    fun `a wall past the tension-controlled limit takes the transition phi`() {
        val s = ACIShearWall().aciFlexState(wall(8000.0, 3000.0))

        assertTrue("the section must be deeper than the old clamp: c = ${s.c}", s.c > 0.375 * 3200.0)
        assertTrue("and past the tension-controlled strain: epsT = ${s.epsT}", s.epsT < 0.005)
        assertEquals("the strain is in the transition band, not at 0.90", 0.732, s.phi, 0.002)
        assertEquals("transition", s.classification)
    }

    @Test
    fun `a compression-controlled wall takes 0_65`() {
        val s = ACIShearWall().aciFlexState(wall(12000.0, 4000.0))

        assertEquals("εt below εty takes the compression-controlled value", 0.650, s.phi, 0.001)
        assertEquals("compression-controlled", s.classification)
    }

    @Test
    fun `the steel is sized at the section's own phi, not at 0_90`() {
        val s = ACIShearWall().aciFlexState(wall(8000.0, 3000.0))
        // What the old solve asked for: the tension-controlled φ and the clamped section, a = 0.375 d.
        // f'c = 0.8 x 30 = 24 MPa, so beta1 = 0.85 and the old clamp sat at a = 0.375 x 3200 x 0.85 = 1020 mm.
        val clampedA = 0.375 * 3200.0 * 0.85
        val oldAsReq = maxOf(0.0, (3000.0 * 1e6 / 0.9 - 8000.0 * 1000.0 * (3200.0 - 2000.0)) /
            (420.0 * (3200.0 - clampedA / 2.0)))

        assertTrue("sizing at the real φ must ask for at least the steel the clamped solve asked for: " +
            "new ${s.asReq} old $oldAsReq", s.asReq >= oldAsReq - 1e-6)
        assertTrue("and the section it sizes is not the clamped one: c = ${s.c}",
            abs(s.c - 0.375 * 3200.0) > 1.0)
    }
}
