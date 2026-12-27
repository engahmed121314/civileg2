// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.BoundaryConstraints
import com.civileg.app.domain.calculations.ecp.ECPFooting
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.FootingBarCount
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * The reported bar counts are the design's counts, one source per direction.
 *
 * The adapter used to derive both counts itself when a result stated none: the governing row's spacing applied to both
 * directions, across a flat 100 mm deduction that was a 50 mm cover on each side nobody entered. That fallback is gone -
 * a result that states no count now surfaces as a defect - so these are the pins that the numbers the report, the
 * schedule and the drawing print are the ones the engine stated, each taken on its own row.
 *
 * A 400 x 600 column on a concentric pad: the load area is sized on the column aspect, so the pad is rectangular and the
 * two directions are not the same row. (Equal projections mean the two rows are designed alike, so the two spacings can
 * still coincide; the assertions below are on the counts and on the row each count is taken from, not on the spacings
 * differing, which this path cannot promise.)
 */
class FootingBarCountSingleSourceTest {

    private val cover = 75.0

    private fun design() = ECPFooting().also { it.coverMm = cover }.designIsolatedFooting(
        fcu = 30.0, fy = 400.0,
        columnWidth = 400.0, columnDepth = 600.0,
        axialLoad = 1200.0, momentX = 0.0, momentY = 0.0,
        soilBearingCapacity = 200.0, footingDepth = 600.0,
        loadCombination = LoadCombination.DEAD_LIVE,
        constraints = BoundaryConstraints(), serviceAxialLoad = 900.0
    )

    private fun reported() = testCalculatorEngine().calculateFooting(
        type = CalculatorEngine.FootingType.ISOLATED,
        p = 1200.0, ps = 900.0, fcu = 30.0, fy = 400.0, soil = 200.0,
        colB = 400.0, colT = 600.0, code = DesignCode.ECP, coverMm = cover
    )

    @Test
    fun theReportedCountsAreTheOnesTheDesignStates() {
        val d = design()
        val r = reported()
        assertNotEquals("the pad is rectangular, so the two directions are different rows", d.requiredWidth, d.requiredLength, 0.0)
        assertNotNull("the design states the count for the length-spaced row", d.barsAcrossWidthCount)
        assertNotNull("the design states the count for the width-spaced row", d.barsAcrossLengthCount)
        assertEquals("barsX is the design's count, not one the adapter derived", d.barsAcrossWidthCount, r.barsX)
        assertEquals("barsY is the design's count, not one the adapter derived", d.barsAcrossLengthCount, r.barsY)
    }

    @Test
    fun eachCountIsTakenOnItsOwnRowsSpacingAndDimension() {
        val d = design()
        val r = reported()
        val lengthRow = requireNotNull(d.reinforcementAlongLength) {
            "the design states no row for the length direction, so there is no count to check"
        }
        val widthRow = requireNotNull(d.reinforcementAlongWidth) {
            "the design states no row for the width direction, so there is no count to check"
        }
        // The rule: a row spaced across a dimension is counted on that dimension at its own spacing. barsX's bars run
        // along the length and are spaced across the width, so its count is the width at the length row's spacing.
        assertEquals(
            "the count across the width is the length row's own count",
            FootingBarCount.of(d.requiredWidth, cover, lengthRow.spacing), r.barsX
        )
        assertEquals(
            "the count along the length is the width row's own count",
            FootingBarCount.of(d.requiredLength, cover, widthRow.spacing), r.barsY
        )
    }
}
