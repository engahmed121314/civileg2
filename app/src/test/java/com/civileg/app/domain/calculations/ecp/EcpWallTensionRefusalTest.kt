// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Assert.fail

/**
 * ECP 203-2025 Table 6-14 prints an all-tension row (0.80 % for fy = 240, 0.45 % for fy >= 350) that this page does
 * not implement. A wall in net tension is therefore outside what the page can check, and it must be refused with that
 * reason rather than checked against the compression row's 0.40 %.
 */
class EcpWallTensionRefusalTest {

    private fun wall(axial: Double) = ShearWallInput(
        wallType = WallType.ORDINARY,
        wallLength = 4000.0,
        wallThickness = 300.0,
        wallHeight = 3000.0,
        numberOfStories = 1,
        axialLoad = axial,
        shearForce = 200.0,
        bendingMoment = 300.0,
        fcu = 30.0,
        fy = 400.0,
        fyv = 350.0,
        clearCover = 25.0,
        clearHeight = 3000.0,
        shearDepth = 3200.0
    )

    @Test
    fun aWallInNetTensionIsRefusedWithTheRowNamed() {
        try {
            ECPShearWall().designWall(wall(-150.0))
            fail("a wall in net tension must not be designed against the compression row")
        } catch (e: IllegalArgumentException) {
            val message = e.message.orEmpty()
            assertTrue("the refusal must name the missing row: $message",
                message.contains("6-14") && message.contains("0.80"))
            assertTrue("and it must say the wall is not checked against the compression row: $message",
                message.contains("0.40"))
        }
    }

    @Test
    fun aCompressionWallStillDesigns() {
        val r = ECPShearWall().designWall(wall(300.0))
        assertTrue("a compression wall is not refused", r.safetyChecks.isNotEmpty())
    }
}
