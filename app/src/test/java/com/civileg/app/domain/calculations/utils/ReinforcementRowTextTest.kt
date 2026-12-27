// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.ReinforcementResult
import com.civileg.app.utils.sheetRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The reinforcement row the strip and raft pages print, on the sheet and on the screen.
 *
 * A spacing is a distance in millimetres, not a rate: the row used to print "D16 @ 200 mm/m", which reads as
 * sixteen-diameter bars at two hundred millimetres for every metre of a length the row never named, and it used the
 * schedule's D where the app prints Ø. A row with no spacing printed its bar string with a per-metre appended, so a
 * count row read "5Ø16 /m" and a refused row read "not designed /m".
 */
class ReinforcementRowTextTest {

    private fun row(
        diameter: Double = 16.0,
        spacing: Double = 0.0,
        count: Int = 0,
        placeable: Boolean = true,
        problem: String? = null
    ) = ReinforcementResult(
        astRequired = 1000.0,
        astProvided = 1005.0,
        barDiameter = diameter,
        numberOfBars = count,
        tiesDiameter = 10.0,
        tiesSpacing = 200.0,
        isSafe = true,
        utilizationRatio = 0.95,
        spacing = spacing,
        placeable = placeable,
        placementProblem = problem
    )

    @Test
    fun aSpacedRow_printsItsCountItsDiameterAndItsSpacingInMillimetres() {
        assertEquals("5Ø16 @ 200 mm", row(spacing = 200.0).sheetRow())
    }

    @Test
    fun aSpacedRow_carriesNoRateAndNoLetterD() {
        val text = row(spacing = 200.0).sheetRow()
        assertFalse("a spacing is a distance, not a rate: " + text, text.contains("mm/m"))
        assertFalse("the app's diameter glyph is Ø: " + text, text.contains("D16"))
        assertTrue("the diameter prints with Ø: " + text, text.contains("Ø16"))
    }

    /**
     * The shape the sheet's glyph check reads (tools/ci/check-sheet-glyphs.py, CALL_OUT_PDF): count, diameter,
     * spacing. A row that does not parse there fails the page-artifacts gate on every sheet that prints it.
     */
    @Test
    fun aSpacedRow_parsesAsTheCalloutTheGlyphCheckReads() {
        val callout = Regex("^\\d{1,3}\u00D8\\d{1,2}\\s*@\\s*\\d{1,3}(\\s*mm)?$")
        assertTrue("not a callout: " + row(spacing = 200.0).sheetRow(), callout.matches(row(spacing = 200.0).sheetRow()))
    }

    /**
     * A row that carries a count and a spacing prints its own count. Printing the per-metre count beside a row whose
     * count column reads six would be two numbers for one row.
     */
    @Test
    fun aRowWithItsOwnCountAndASpacing_printsItsOwnCount() {
        assertEquals("6Ø12 @ 200 mm", row(diameter = 12.0, spacing = 200.0, count = 6).sheetRow())
    }

    /** The formatter's existing rule: a printed spacing is floored, never rounded up past what the design needs. */
    @Test
    fun aFractionalSpacing_printsFloored() {
        assertEquals("7Ø16 @ 142 mm", row(spacing = 142.857).sheetRow())
    }

    @Test
    fun aCountRow_keepsItsCountAndGainsNoUnit() {
        assertEquals("5Ø16", row(count = 5).sheetRow())
        assertFalse("a count row is not a rate: " + row(count = 5).sheetRow(), row(count = 5).sheetRow().contains("/m"))
    }

    @Test
    fun aRefusedRow_printsItsReasonAndGainsNoUnit() {
        val refused = row(placeable = false, problem = "the bars do not fit the width")
        assertEquals("the bars do not fit the width", refused.sheetRow())
        assertFalse(refused.sheetRow().contains("/m"))
    }

    @Test
    fun aRowWithNeitherCountNorSpacing_printsNotDesignedAndGainsNoUnit() {
        assertEquals("not designed", row().sheetRow())
        assertFalse(row().sheetRow().contains("/m"))
    }
}
