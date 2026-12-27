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
 * SBC 304-CR-18 11.7.3.1: "Spacing s of transverse reinforcement in cast-in-place walls shall not
 * exceed the lesser of 3h and 450 mm. If shear reinforcement is required for in-plane strength, s shall not exceed
 * lw/5."
 *
 * The page applied lw/5 to every wall. On a 2000 mm wall the two caps differ - lw/5 is 400 mm, the lesser of 3h and
 * 450 is 450 mm - so the branch is visible in the bars. The wall where the demand sets the ratio takes 400 mm; the
 * wall where the minimum ratio sets it keeps 450 mm.
 */
class SbcWallTransverseSpacingTest {

    private fun wall(vu: Double) = ShearWallInput(
        wallType = WallType.ORDINARY,
        wallLength = 2000.0,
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
        shearDepth = 1600.0
    )

    @Test
    fun `where the demand sets the transverse steel the cap is lw over 5`() {
        // Vc = 0.17 x sqrt(30) x 300 x 1600 / 1000 = 446.9 kN; Vu 1000 asks for Vn 1333.3 kN, which is more than the
        // 0.0025 minimum provides, so in-plane shear reinforcement is required for strength and lw/5 = 400 mm applies.
        val r = SBCShearWall().designWall(wall(1000.0))
        val note = r.codeNotes.firstOrNull { it.startsWith("Transverse spacing (11.7.3.1)") }
        assertTrue("the page must say which branch held the spacing: ${r.codeNotes}", note != null)
        assertTrue("the note names lw/5 as the cap: $note", note!!.contains("lw/5 = 400") && note.contains("is required"))
        assertTrue("the spacing is within lw/5: ${r.horizontalReinforcement.spacing}", r.horizontalReinforcement.spacing <= 400)
    }

    @Test
    fun `where the minimum ratio sets the transverse steel the cap is 3h and 450`() {
        // Vu 200 asks for less than the minimum ratio provides, so lw/5 does not apply and the cap stays at 450 mm.
        val r = SBCShearWall().designWall(wall(200.0))
        val note = r.codeNotes.firstOrNull { it.startsWith("Transverse spacing (11.7.3.1)") }
        assertTrue("the page must say which branch held the spacing: ${r.codeNotes}", note != null)
        assertTrue("the note says lw/5 does not apply: $note", note!!.contains("does not apply") && note.contains("450"))
        assertTrue("the spacing is within the 450 mm cap: ${r.horizontalReinforcement.spacing}", r.horizontalReinforcement.spacing <= 450)
        assertEquals("and the minimum ratio set the bars", false, r.horizontalBarsSizedFromDemand)
    }
}
