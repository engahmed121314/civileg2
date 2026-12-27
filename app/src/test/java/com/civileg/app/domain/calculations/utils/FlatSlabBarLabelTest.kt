// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.RebarResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The flat slab drawing prints a strip's bars with the count the design holds. The plan and both sections printed
 * diameter and spacing only, so the count the engine had designed reached the sheet and not the page - a reader
 * counting bars off the drawing had no number to check against, and a member drawn without its count is drawn as if
 * the number were unknown.
 */
class FlatSlabBarLabelTest {

    private fun bar(count: Int, dia: Int = 16, spacing: Int = 150) =
        RebarResult(bars = count, diameter = dia, spacing = spacing, providedArea = 0.0, requiredArea = 0.0, ratio = 0.0)

    @Test
    fun `the label carries the count the design holds, not only the size`() {
        assertEquals("7φ16@150 mm", FlatSlabBarLabel.of(bar(7)))
    }

    @Test
    fun `a one-bar strip still prints its count`() {
        // The count is printed even at one: "φ16@150 mm" would leave a reader unable to tell one bar from a spacing.
        assertEquals("1φ12@200 mm", FlatSlabBarLabel.of(bar(1, dia = 12, spacing = 200)))
    }

    @Test
    fun `a strip the engine designed no bars for prints zero rather than an empty count`() {
        // The drawing may still be asked to label a strip with no bars; the label then says 0, which is a fact about
        // the design, rather than dropping the number and letting the size stand alone.
        assertEquals("0φ16@150 mm", FlatSlabBarLabel.of(bar(0)))
    }

    @Test
    fun `the drawing prints that label and never the count-less barString`() {
        val src = java.io.File("src/main/java/com/civileg/app/ui/compose/components/drawings/ProfessionalFlatSlabDrawing.kt").readText()
        assertEquals(
            "every flat slab strip callout prints the count-bearing label", 7,
            Regex("""FlatSlabBarLabel\.of\(""").findAll(src).count()
        )
        assertTrue(
            "the drawing still prints RebarResult.barString, which carries no count",
            !src.contains(".barString")
        )
    }
}
