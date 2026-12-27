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
 * The ductile wall's vertical minimum is a row, as the ordinary wall's Table 6-14 total is.
 *
 * 6-8-3-3-1 sets 0.25 % of the section, total of both faces, and that is the ratio the distributed vertical bars
 * are sized from, but the page reported it nowhere: the only vertical minimum row was inside the ordinary branch,
 * so a ductile wall held the requirement silently. These tests pin the row on both non-ordinary wall types, the
 * limit it carries, and the fact that each wall type gets exactly one such row rather than two.
 */
class ECPWallDuctileVerticalMinimumRowTest {
    private val engine = ECPShearWall()

    private fun totals(r: com.civileg.app.domain.ShearWallResult) =
        r.safetyChecks.filter { it.name.startsWith("Vertical steel, total of both faces") }

    @Test
    fun aDuctileWallReportsTheQuarterPercentOfSixEightThreeThreeOne() {
        val input = ShearWallInput(
            wallType = WallType.SPECIAL, endBarCount = 4, endBarDiameter = 16.0, endZoneLength = 600.0)
        val r = engine.designWall(input)
        val row = totals(r).single()
        assertTrue(row.name, row.name.contains("6-8-3-3-1"))
        assertEquals(CheckDirection.MINIMUM, row.direction)
        assertEquals(0.25, row.limit, 1e-9)
        assertEquals(r.verticalReinforcement.providedArea / (input.wallLength * input.wallThickness) * 100.0,
            row.value, 1e-9)
        assertTrue("the layout is sized from this ratio, so the row cannot fail: ${row.value} vs ${row.limit}", row.isSafe)
    }

    @Test
    fun aCoupledWallReportsItToo() {
        val input = ShearWallInput(
            wallType = WallType.COUPLED, endBarCount = 4, endBarDiameter = 16.0, endZoneLength = 600.0)
        val row = totals(engine.designWall(input)).single()
        assertTrue(row.name, row.name.contains("6-8-3-3-1"))
        assertEquals(0.25, row.limit, 1e-9)
    }

    @Test
    fun anOrdinaryWallKeepsItsTableRowAndDoesNotGetASecondOne() {
        // The two clauses set different numbers (Table 6-14 gives 0.40 % as the total), so an ordinary wall must
        // not carry the ductile row as well: two rows for one requirement would read as two checks.
        val r = engine.designWall(ShearWallInput(wallType = WallType.ORDINARY))
        val row = totals(r).single()
        assertTrue(row.name, row.name.contains("Table 6-14"))
        assertEquals(0.40, row.limit, 1e-9)
        assertTrue(r.safetyChecks.none { it.name.contains("6-8-3-3-1") })
    }
}
