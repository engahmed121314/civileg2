// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the wind report says the numbers assume.
 *
 * The row this closes is not about a number: the page showed the shape basis of the wall coefficients and the exported
 * report did not, so a circular or L-shaped building left the app as a sheet that never mentioned being analysed on
 * rectangular coefficients. The four basis lines are the disclosure, so they are pinned together: a report that prints
 * three of them is the same defect with a shorter list.
 */
class WindReportResultsTest {

    private val result = WindLoadCalculator().calculate(
        WindLoadInput(
            basicWindSpeed = 45.0,
            terrainCategory = TerrainCategory.SUBURBAN,
            buildingHeight = 20.0,
            buildingWidth = 15.0,
            buildingDepth = 10.0,
            topographyFactor = 1.0,
            openingsInWindward = false,
            naturalFrequency = 1.0,
            dampingRatio = 0.05
        )
    )

    @Test
    fun `the report states the shape basis of the wall coefficients`() {
        val rows = windReportResults(result)
        assertEquals(
            "the sheet states the rectangular basis the Cp values assume",
            SbcWind301.CP_BASIS,
            rows["Wall Cp Basis"]
        )
    }

    @Test
    fun `every basis the page discloses reaches the report`() {
        val rows = windReportResults(result)
        for (key in listOf("Gust Factor Basis", "Kz Basis", "Roof Cp Basis", "Wall Cp Basis")) {
            assertTrue("$key is missing from the report", rows.containsKey(key))
            assertTrue("$key is blank in the report", !rows.getValue(key).isNullOrBlank())
        }
        assertEquals("the shape basis is the last line of the block", "Wall Cp Basis", rows.keys.last())
    }

    @Test
    fun `the report still carries the numbers it always did`() {
        val rows = windReportResults(result)
        val numbers = listOf(
            "Top Wind Pressure (p_z)", "Total Base Shear (F_base)", "Overturning Moment",
            "Gust Factor (G)", "Exposure", "Kz at Roof (Table 27-2)"
        )
        for (key in numbers) assertTrue("$key is missing from the report", rows.containsKey(key))
        assertEquals(10, rows.size)
    }
}
