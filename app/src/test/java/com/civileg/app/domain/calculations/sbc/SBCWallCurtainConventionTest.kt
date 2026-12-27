// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The vertical steel is laid out in two curtains, and the spacing printed is the per-curtain setout.
 *
 * Two paths lay out vertical wall steel: the flexure search, which runs for an ordinary wall and splits the
 * requirement between two curtains, and the fallback, which runs when this engine declines the flexure (a special
 * or coupled wall, or a flanged one). The fallback used to size one line against the whole requirement, which
 * halved the spacing it printed - 103 mm on a wall whose per-curtain setout is 207 - and the spacing is the number
 * a site sets out from. Nothing pinned the convention, which is how the two paths came to differ.
 */
class SBCWallCurtainConventionTest {

    private val engine = SBCShearWall()

    private fun input(type: WallType) = ShearWallInput(
        wallType = type,
        wallLength = 4000.0, wallThickness = 300.0, wallHeight = 3000.0,
        numberOfStories = 10, axialLoad = 5000.0, shearForce = 800.0, bendingMoment = 3000.0,
        fcu = 30.0, fy = 400.0, fyv = 250.0, clearCover = 25.0
    )

    @Test
    fun `the fallback and the flexure search describe the same setout`() {
        val special = engine.designWall(input(WallType.SPECIAL)).verticalReinforcement
        val ordinary = engine.designWall(input(WallType.ORDINARY)).verticalReinforcement
        assertEquals(
            "the two layout paths must not disagree about the per-curtain spacing",
            ordinary.spacing.toDouble(), special.spacing.toDouble(), 5.0)
    }

    @Test
    fun `the reported bars are both curtains and the spacing spreads one of them`() {
        val v = engine.designWall(input(WallType.SPECIAL)).verticalReinforcement
        assertEquals("an odd bar count cannot be two curtains", 0, v.bars % 2)
        val perCurtain = v.bars / 2
        val netLength = 4000.0 - 2 * 25.0
        val expected = netLength / (perCurtain - 1)
        assertEquals(
            "the printed spacing is not the per-curtain setout of the bars reported",
            expected, v.spacing.toDouble(), 1.0)
    }

    @Test
    fun `the provision still meets the 18_10_2_1 minimum on both faces`() {
        val v = engine.designWall(input(WallType.SPECIAL)).verticalReinforcement
        val rho = v.providedArea / (300.0 * 4000.0)
        assertEquals("vertical steel is short of the 0.0025 minimum", true, rho >= 0.0025 - 1e-9)
        assertEquals("the required area states the code minimum, not zero", 3000.0, v.requiredArea, 1.0)
    }
}
