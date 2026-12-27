// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import com.civileg.app.domain.calculations.column.ColumnPmCurves
import com.civileg.app.domain.calculations.column.PmCurvePoint
import com.civileg.app.ui.compose.components.charts.BiaxialInteractionChart
import com.civileg.app.ui.compose.components.charts.PmChartTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The card must draw a curve when it is given one, and must not draw an empty box when it is given nothing.
 *
 * The second half is the regression that mattered: the screen handed the chart `emptyList()` and the card rendered a
 * white box with a single dot for two commits' worth of history, with no test to notice. A tag carrying the point count
 * makes the difference between "drawn" and "empty" assertable, which a bare Canvas is not.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PmChartTest {

    @get:Rule
    val rule = createComposeRule()

    private fun curves(x: Int, y: Int) = ColumnPmCurves(
        aboutX = (1..x).map { PmCurvePoint(momentKnM = it * 10.0, axialKn = 1000.0 - it * 10.0) },
        aboutY = (1..y).map { PmCurvePoint(momentKnM = it * 10.0, axialKn = 900.0 - it * 10.0) },
        basis = "test"
    )

    @Test
    fun `the chart draws both curves it is given`() {
        rule.setContent {
            MaterialTheme {
                BiaxialInteractionChart(
                    curves = curves(4, 3),
                    appliedMx = 20.0, appliedMy = 10.0, appliedP = 400.0
                )
            }
        }
        rule.onNodeWithTag(PmChartTags.CHART).assertExists()
        rule.onNodeWithContentDescription(PmChartTags.points(4, 3)).assertExists()
    }

    @Test
    fun `an empty curve set draws no card at all`() {
        rule.setContent {
            MaterialTheme {
                BiaxialInteractionChart(
                    curves = ColumnPmCurves(basis = "nothing to draw"),
                    appliedMx = 20.0, appliedMy = 10.0, appliedP = 400.0
                )
            }
        }
        rule.onNodeWithTag(PmChartTags.CHART).assertDoesNotExist()
    }
}
