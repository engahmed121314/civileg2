// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.ShearWallResult
import com.civileg.app.domain.WallType
import com.civileg.app.domain.entities.CheckDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The horizontal minimum and its spacing ceiling are rows on the page, in both wall types.
 *
 * Both were enforced in the layout and reported nowhere: the vertical minimum had a row and the horizontal one had
 * a sentence, so a reader comparing the two faces saw one requirement checked and took the other on trust, and the
 * spacing ceiling appeared on no row at all. These tests pin the two rows, the clause column each limit comes from,
 * and the fact that the ceiling is the clause's own expression and not a fixed 200 mm.
 */
class ECPWallHorizontalMinimumRowTest {
    private val engine = ECPShearWall()

    private fun ratioRow(r: ShearWallResult) = r.safetyChecks.single { it.name.startsWith("Horizontal steel, both faces") }
    private fun spacingRow(r: ShearWallResult) = r.safetyChecks.single { it.name.startsWith("Horizontal bar spacing") }

    @Test
    fun anOrdinaryWallReportsTheRatioAgainstTheThreeTenthsColumn() {
        // fyv = 250 MPa takes the 240 column of 6-5-2-2-2: 0.30 % of the section.
        val input = ShearWallInput(wallType = WallType.ORDINARY, fyv = 250.0)
        val r = engine.designWall(input)
        val row = ratioRow(r)
        assertEquals(CheckDirection.MINIMUM, row.direction)
        assertEquals(0.30, row.limit, 1e-9)
        assertEquals(r.horizontalReinforcement.providedArea / (input.wallThickness * 1000.0) * 100.0, row.value, 1e-9)
        assertTrue("the layout is sized from the minimum, so the row cannot fail: ${row.value} vs ${row.limit}", row.isSafe)
    }

    @Test
    fun anOrdinaryWallAtFourHundredTakesTheQuarterPercentColumn() {
        // fyv >= 350 MPa takes the 0.25 % column of the same clause, so the limit moves and the row still passes.
        val input = ShearWallInput(wallType = WallType.ORDINARY, fyv = 400.0)
        val row = ratioRow(engine.designWall(input))
        assertEquals(0.25, row.limit, 1e-9)
        assertTrue(row.isSafe)
    }

    @Test
    fun theSpacingRowIsTheClausesOwnCeilingAndNotAFixedTwoHundred() {
        // bw = 200 mm puts the vertical bars at 12 mm, so the ordinary ceiling is min(15 x 12 = 180 mm, 200 mm) =
        // 180 mm: the 15 x bar term governs and a row that printed 200 mm would be quoting the wrong term.
        val input = ShearWallInput(wallType = WallType.ORDINARY, wallThickness = 200.0)
        val r = engine.designWall(input)
        assertEquals(12, r.verticalReinforcement.diameter)
        val row = spacingRow(r)
        assertEquals(CheckDirection.MAXIMUM, row.direction)
        assertEquals(minOf(15.0 * r.verticalReinforcement.diameter, 200.0), row.limit, 1e-9)
        assertEquals(180.0, row.limit, 1e-9)
        assertEquals(r.horizontalReinforcement.spacing.toDouble(), row.value, 1e-9)
        assertTrue(row.isSafe)
    }

    @Test
    fun aDuctileWallReportsTheQuarterPercentAndTheTwoHundredCeiling() {
        val input = ShearWallInput(
            wallType = WallType.SPECIAL, endBarCount = 4, endBarDiameter = 16.0, endZoneLength = 600.0)
        val r = engine.designWall(input)
        val ratio = ratioRow(r)
        assertTrue(ratio.name, ratio.name.contains("6-8-3-3-1/2"))
        assertEquals(CheckDirection.MINIMUM, ratio.direction)
        assertEquals(0.25, ratio.limit, 1e-9)
        assertEquals(r.horizontalReinforcement.providedArea / (input.wallThickness * 1000.0) * 100.0, ratio.value, 1e-9)
        val spacing = spacingRow(r)
        assertEquals(CheckDirection.MAXIMUM, spacing.direction)
        assertEquals(200.0, spacing.limit, 1e-9)
        assertTrue(ratio.isSafe && spacing.isSafe)
    }

    @Test
    fun aShearDemandThatSetsTheBarsDoesNotMoveTheMinimumRowsLimit() {
        // The Eq 6-65 demand sizes these bars (0.51 % provided against the 0.25 % minimum). The minimum row keeps
        // the minimum as its limit: the demand is the shear row's business, and a limit that followed the demand
        // would make the row restate the design instead of the requirement.
        val input = ShearWallInput(
            wallType = WallType.SPECIAL, endBarCount = 4, endBarDiameter = 16.0, endZoneLength = 600.0,
            shearDepth = 2400.0, shearForce = 600.0)
        val r = engine.designWall(input)
        assertEquals(true, r.horizontalBarsSizedFromDemand)
        val row = ratioRow(r)
        assertEquals(0.25, row.limit, 1e-9)
        assertTrue("the provided ratio must exceed the minimum for this test to mean anything: ${row.value}", row.value > row.limit)
        assertTrue(row.isSafe)
    }
}
