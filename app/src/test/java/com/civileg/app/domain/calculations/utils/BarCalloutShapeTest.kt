// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A bar callout prints count, diameter and spacing, and nothing else in the string, and its count is the one it
 * is given.
 *
 * The slab page failed its artifact gate on 15 Dec 2026 with "As,req = 291 mm2/m -> 12@200 mm": a diameter where
 * a count belongs, no diameter sign, and a sentence around it. The gate reads every text that carries an "@" as a
 * callout and requires it to parse as count, diameter, spacing, so the arrangement is printed in that shape and
 * the label around it stays in a separate text.
 *
 * The count is passed in on purpose: it is the number the design's own schedule states for that mark, so the
 * report row and the plan callout carry one number for one mark. A count the row worked out from its own spacing
 * would be a second answer to the same question, which is the defect this pins shut.
 */
class BarCalloutShapeTest {

    /** The gate's own shape, from tools/ci/check-sheet-glyphs.py: count, diameter sign, @, spacing. */
    private val gate = Regex("""^(\d{1,3})[ØΦφ⌀](\d{1,2})\s*@\s*(\d{1,3})(\s*mm)?$""")

    /** The diameters the app offers, from the same checker. */
    private val barDiameters = setOf(6, 8, 10, 12, 14, 16, 18, 20, 22, 25, 28, 32, 36, 40)

    private fun row(diameter: Int = 12, spacing: Double = 200.0) =
        CalculatorEngine.ReinforcementBar(diameter = diameter, spacing = spacing)

    @Test
    fun theCalloutIsCountDiameterAndSpacingAndNothingElse() {
        assertEquals("5Ø12 @ 200 mm", row().barCallout(5))
        assertEquals("12Ø16 @ 150 mm", row(diameter = 16, spacing = 150.0).barCallout(12))
    }

    @Test
    fun theCountIsTheOneItWasGivenAndNotOneItWorkedOut() {
        // Same row, two counts: the callout states what the schedule said, not 1000 / spacing.
        assertEquals("3Ø12 @ 200 mm", row(spacing = 200.0).barCallout(3))
        assertEquals("26Ø12 @ 200 mm", row(spacing = 200.0).barCallout(26))
    }

    @Test
    fun everyCalloutParsesAsTheGateReadsIt() {
        for (spacing in listOf(100.0, 125.0, 150.0, 200.0, 250.0, 300.0)) {
            for (diameter in barDiameters) {
                for (count in listOf(1, 5, 26, 121)) {
                    val text = row(diameter = diameter, spacing = spacing).barCallout(count)!!
                    val match = gate.matchEntire(text) ?: error("$text does not parse as count, diameter, spacing")
                    assertTrue(
                        "count ${match.groupValues[1]} is outside 1..200 in $text",
                        match.groupValues[1].toInt() in 1..200
                    )
                    assertTrue(
                        "diameter ${match.groupValues[2]} is not a bar the app offers: $text",
                        match.groupValues[2].toInt() in barDiameters
                    )
                    assertTrue(
                        "spacing ${match.groupValues[3]} is outside 25..600 mm in $text",
                        match.groupValues[3].toInt() in 25..600
                    )
                }
            }
        }
    }

    @Test
    fun noCountOrNoSpacingMeansNoCallout() {
        assertNull("a row with no count from the schedule has no callout", row().barCallout(0))
        assertNull("a row with no spacing has no callout", row(spacing = 0.0).barCallout(5))
        assertNull(
            "a refused row prints its reason, not a callout",
            CalculatorEngine.ReinforcementBar(
                placeable = false,
                placementProblem = "no bars fit the section",
                spacing = 200.0
            ).barCallout(5)
        )
    }
}
