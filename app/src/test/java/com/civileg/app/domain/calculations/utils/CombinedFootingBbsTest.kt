// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.ecp.CombinedFootingResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The combined footing schedule used to read its bar count and diameter back out of the designation string with a
 * regex, and return silently on every miss: a designation written differently dropped a row and printed a smaller
 * total with no warning. These tests hold the schedule to the design's own numbers.
 */
class CombinedFootingBbsTest {

    private fun result(
        longBottomBars: String = "13\u03A616",
        longTopBars: String = "10\u03A616",
        transBottomBars: String = "20\u03A616",
        bottomCount: Int = 13,
        bottomDia: Int = 16,
        topCount: Int = 10,
        topDia: Int = 16,
        transCount: Int = 20,
        transDia: Int = 16,
        longTopAs: Double = 12.0
    ) = CombinedFootingResult(
        footingLength = 6.0,
        footingWidth = 2.0,
        footingThickness = 600.0,
        effectiveDepth = 525.0,
        qMax = 150.0,
        qMin = 60.0,
        centroidFromCol1 = 3.0,
        longBottomAs = 26.0,
        longTopAs = longTopAs,
        longBottomBars = longBottomBars,
        longTopBars = longTopBars,
        transBottomAs = 20.0,
        transBottomBars = transBottomBars,
        oneWayShearVu = 100.0,
        oneWayShearVc = 200.0,
        oneWayShearSafe = true,
        punchingCol1Safe = true,
        punchingCol2Safe = true,
        concreteVolume = 7.2,
        steelWeight = 500.0,
        isSafe = true,
        warnings = emptyList(),
        longBottomBarCount = bottomCount,
        longBottomBarDia = bottomDia,
        longTopBarCount = topCount,
        longTopBarDia = topDia,
        transBottomBarCount = transCount,
        transBottomBarDia = transDia
    )

    @Test
    fun `the schedule reads its bars from the design, not from the designation string`() {
        val normal = BbsGenerator.generateCombinedFootingBbs("CF1", result())
        // Any other way of writing the designation: the count and diameter are design data, so nothing moves.
        val reworded = BbsGenerator.generateCombinedFootingBbs(
            "CF1",
            result(
                longBottomBars = "16mm bars, 13 no, @150",
                longTopBars = "10 bars of 16 mm",
                transBottomBars = "T16 - 20"
            )
        )
        assertEquals(3, normal.size)
        assertEquals(3, reworded.size)
        assertEquals(normal.map { it.count to it.diameter }, reworded.map { it.count to it.diameter })
        assertEquals(normal.sumOf { it.totalWeightKg }, reworded.sumOf { it.totalWeightKg }, 1e-9)
    }

    @Test
    fun `a group the design holds no bars for is reported, not dropped in silence`() {
        val r = result(bottomCount = 0, bottomDia = 0)
        assertEquals(2, BbsGenerator.generateCombinedFootingBbs("CF1", r).size)
        val notes = BbsGenerator.combinedFootingBbsWithheld(r)
        assertEquals(1, notes.size)
        assertTrue(notes.first().contains("bottom longitudinal"))
    }

    @Test
    fun `a design with no top mat required is not reported as missing`() {
        val r = result(longTopAs = 0.0, topCount = 0, topDia = 0)
        assertTrue(BbsGenerator.combinedFootingBbsWithheld(r).isEmpty())
        assertEquals(2, BbsGenerator.generateCombinedFootingBbs("CF1", r).size)
    }
}
