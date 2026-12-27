// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-18 11.7.2.1: "Spacing s of longitudinal bars in cast-in-place walls shall not exceed
 * the lesser of 3h and 450 mm. If shear reinforcement is required for in-plane strength, spacing of longitudinal
 * reinforcement shall not exceed lw/3."
 *
 * The page applied lw/3 to every wall. On a 1300 mm wall lw/3 is 433 mm and the lesser of 3h and 450 mm is 450 mm, so
 * the two caps differ by 17 mm and the branch shows in the bars: the minimum-governed wall sets out at 435 mm, which
 * the print allows, and the demand-governed wall is held to 433 mm.
 */
class SbcWallLongitudinalSpacingTest {

    private fun wall(vu: Double) = ShearWallInput(
        wallType = WallType.ORDINARY,
        wallLength = 1300.0,
        wallThickness = 300.0,
        wallHeight = 3000.0,
        numberOfStories = 1,
        axialLoad = 500.0,
        shearForce = vu,
        bendingMoment = 300.0,
        fcu = 30.0,
        fy = 420.0,
        fyv = 420.0,
        clearCover = 25.0,
        clearHeight = 3000.0,
        shearDepth = 1040.0
    )

    @Test
    fun `where the minimum ratio sets the shear steel lw over 3 does not cap the longitudinal spacing`() {
        val r = SBCShearWall().designWall(wall(100.0))
        val s = r.verticalReinforcement.spacing

        assertTrue("lw/3 = 433 mm must not cap a wall the minimum ratio set: s = $s", s > 1300.0 / 3.0)
        assertTrue("the lesser of 3h and 450 mm still does: s = $s", s <= 450)
        val note = r.codeNotes.firstOrNull { it.contains("Longitudinal spacing (11.7.2.1)") }
        assertTrue("the page says which branch it held: ${r.codeNotes}", note != null)
        assertTrue("and that lw/3 does not apply: $note", note!!.contains("lw/3 = 433 mm does not apply"))
    }

    @Test
    fun `where the demand sets the shear steel lw over 3 caps the longitudinal spacing`() {
        val r = SBCShearWall().designWall(wall(500.0))
        val s = r.verticalReinforcement.spacing

        assertTrue("lw/3 = 433 mm applies here: s = $s", s <= 1300.0 / 3.0)
        val note = r.codeNotes.firstOrNull { it.contains("Longitudinal spacing (11.7.2.1)") }
        assertTrue("the page says which branch it held: ${r.codeNotes}", note != null)
        assertTrue("and that lw/3 applies: $note", note!!.contains("within lw/3 = 433 mm, which applies"))
    }
}
