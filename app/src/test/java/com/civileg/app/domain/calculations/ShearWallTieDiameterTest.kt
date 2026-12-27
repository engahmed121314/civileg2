// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import com.civileg.app.domain.calculations.ecp.ECPShearWall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tie spacing s0 of a ductile ECP wall, and the 24 x tie diameter term in it.
 *
 * ECP 203 6-8-3-3-3 (d) is a referral: the concentrated end bars are tied with ties meeting 6-8-2-3-2, and
 * that clause's s0 is the least of the bar-diameter term, 24 x the tie diameter, half the smaller section
 * dimension and 150 mm. The page never collected a tie diameter, so the second term could not be applied and the
 * spacing it printed was only an upper bound on s0. The diameter is an input now, and the term is applied.
 */
class ShearWallTieDiameterTest {

    private fun wall(tieDiameter: Double? = null) = ShearWallInput(
        wallType = WallType.SPECIAL,
        wallLength = 4000.0,
        wallThickness = 300.0,
        wallHeight = 3000.0,
        numberOfStories = 10,
        axialLoad = 5000.0,
        shearForce = 800.0,
        bendingMoment = 3000.0,
        fcu = 30.0,
        fy = 400.0,
        fyv = 250.0,
        clearCover = 25.0,
        endZoneLength = 800.0,
        endBarCount = 6,
        endBarDiameter = 16.0,
        tieDiameter = tieDiameter
    )

    @Test
    fun aSmallTieDiameterTightensTheSpacingToTwentyFourTimesIt() {
        // 24 x 4 = 96 mm, below the 8 x 16 = 128 mm bar-diameter term and below half the end zone (400 mm) and
        // 150 mm, so the tie term governs the spacing.
        val res = ECPShearWall().designWall(wall(tieDiameter = 4.0))
        assertEquals(96, res.boundaryElementReinforcement!!.spacing)
    }

    @Test
    fun aLargeTieDiameterLeavesTheOtherTermsGoverning() {
        // 24 x 10 = 240 mm is above the 128 mm bar-diameter term, so the spacing does not move.
        val res = ECPShearWall().designWall(wall(tieDiameter = 10.0))
        assertEquals(128, res.boundaryElementReinforcement!!.spacing)
    }

    @Test
    fun withoutATieDiameterTheSpacingIsTheOldValueAndTheSheetSaysTheTermWasLeftOut() {
        val res = ECPShearWall().designWall(wall(tieDiameter = null))
        assertEquals(128, res.boundaryElementReinforcement!!.spacing)
        assertTrue("the gap is stated on the sheet: ${res.codeNotes}",
            res.codeNotes.any { it.contains("24 x tie diameter term") && it.contains("upper bound") })
    }

    @Test
    fun withATieDiameterTheTermIsAppliedAndTheSheetDoesNotClaimAGap() {
        val res = ECPShearWall().designWall(wall(tieDiameter = 4.0))
        assertTrue("no note claims the term was left out: ${res.codeNotes}",
            res.codeNotes.none { it.contains("was not applied because the tie diameter was not entered") })
    }

    @Test
    fun theTermNeverLoosensTheSpacing() {
        // The applied term can only lower s0: every tie diameter at or above 5.34 mm leaves 128 mm standing.
        val loose = ECPShearWall().designWall(wall(tieDiameter = 10.0)).boundaryElementReinforcement!!.spacing
        val tight = ECPShearWall().designWall(wall(tieDiameter = 4.0)).boundaryElementReinforcement!!.spacing
        assertTrue("tighter diameter never widens the spacing", tight <= loose)
    }
}
