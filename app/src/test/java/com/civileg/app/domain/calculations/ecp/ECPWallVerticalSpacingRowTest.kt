// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import com.civileg.app.domain.entities.CheckDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ceiling on the vertical bar spacing is a row, as the horizontal ceiling is.
 *
 * The clause sets a maximum spacing (250 mm ordinary, 200 mm ductile) and the layout places the bars at or under it,
 * but the page reported it nowhere: the spacing appeared in the "Vertical:" note with no limit beside it, so a reader
 * could not tell the clause's maximum from the number the app happened to pick. These tests pin the row on both wall
 * types and the number it carries for each.
 */
class ECPWallVerticalSpacingRowTest {
    private val engine = ECPShearWall()

    private fun row(r: com.civileg.app.domain.ShearWallResult) =
        r.safetyChecks.single { it.name.startsWith("Vertical bar spacing") }

    @Test
    fun anOrdinaryWallReportsTheTwoHundredAndFiftyCeiling() {
        val r = engine.designWall(ShearWallInput(wallType = WallType.ORDINARY))
        val row = row(r)
        assertEquals(CheckDirection.MAXIMUM, row.direction)
        assertEquals(250.0, row.limit, 1e-9)
        assertEquals(r.verticalReinforcement.spacing.toDouble(), row.value, 1e-9)
        assertTrue(row.name, row.name.contains("6-5-2-2-1"))
        assertTrue("the layout places the bars under this ceiling, so the row cannot fail: ${row.value} vs ${row.limit}", row.isSafe)
    }

    @Test
    fun aDuctileWallReportsTheTwoHundredCeiling() {
        val input = ShearWallInput(
            wallType = WallType.SPECIAL, endBarCount = 4, endBarDiameter = 16.0, endZoneLength = 600.0)
        val r = engine.designWall(input)
        val row = row(r)
        assertEquals(CheckDirection.MAXIMUM, row.direction)
        assertEquals(200.0, row.limit, 1e-9)
        assertEquals(r.verticalReinforcement.spacing.toDouble(), row.value, 1e-9)
        assertTrue(row.name, row.name.contains("6-8-3-3-1/2"))
        assertTrue(row.isSafe)
    }

    @Test
    fun theRowIsTheCeilingTheLayoutAppliedAndNotASecondNumber() {
        // A thick wall needs a larger bar, so the layout's own spacing is the one the row must carry: the row reads
        // the rebar result, never a constant, and the value stays under the ceiling the clause sets.
        val r = engine.designWall(ShearWallInput(wallType = WallType.ORDINARY, wallThickness = 600.0))
        val row = row(r)
        assertEquals(r.verticalReinforcement.spacing.toDouble(), row.value, 1e-9)
        assertTrue("${row.value} <= ${row.limit}", row.value <= row.limit + 1e-9)
        assertTrue(row.isSafe)
    }
}
