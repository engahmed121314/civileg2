// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.components.drawings

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The column sheet printed no cover and no strength while its screen printed both, so the drawing a reader takes away
 * left him unable to check the section: he could see the bars and a verdict, and not what the concrete and the steel
 * were, or how far the bars sat from the face.
 *
 * The verdict was already on the title block as STATUS. These three facts travel from the result through the summary
 * factory to the block, and a result that does not carry them prints no row rather than a default, which is why the
 * tank block's seven lines are unchanged.
 */
class SheetColumnFactsTest {

    private fun lines(summary: DrawingResultSummary) =
        sheetBlockLines(summary, "Column Detail", "ECP 203").map { it.first }

    @Test
    fun `a column block prints the strengths and the cover`() {
        val block = lines(
            DrawingResultSummary(
                isSafe = true, concreteVolume = 0.27, designCodeLabel = "ECP 203",
                coverMm = 40.0, concreteStrengthMpa = 30.0, steelYieldMpa = 420.0
            )
        )
        assertTrue("the strengths are one row, named: $block", block.any { it == "MATERIALS: fcu 30 MPa, fy 420 MPa" })
        assertTrue("the cover is on the block: $block", block.any { it == "COVER: 40 mm" })
    }

    @Test
    fun `a result that carries no strength prints no materials row, rather than a default`() {
        val block = lines(DrawingResultSummary(isSafe = true, concreteVolume = 0.27, designCodeLabel = "ECP 203"))
        assertTrue("no invented strength: $block", block.none { it.startsWith("MATERIALS:") })
        assertTrue("no invented cover: $block", block.none { it.startsWith("COVER:") })
    }

    @Test
    fun `one strength alone prints alone, so a reader is never told which of fcu and fy he is reading`() {
        val block = lines(
            DrawingResultSummary(
                isSafe = true, concreteVolume = 0.27, designCodeLabel = "ECP 203", concreteStrengthMpa = 30.0
            )
        )
        assertTrue("fcu alone is named as fcu: $block", block.any { it == "MATERIALS: fcu 30 MPa" })
    }

    @Test
    fun `the column summary carries the three facts out of the result`() {
        val result = CalculatorEngine.ColumnResult(
            width = 300.0, depth = 300.0, code = DesignCode.ECP,
            coverMm = 40.0, fcuMpa = 30.0, fyMpa = 420.0
        )
        val summary = columnDrawingSummary(result)
        assertEquals(40.0, summary.coverMm!!, 1e-9)
        assertEquals(30.0, summary.concreteStrengthMpa!!, 1e-9)
        assertEquals(420.0, summary.steelYieldMpa!!, 1e-9)
    }

    @Test
    fun `a result with no strengths leaves the summary null, not zero`() {
        val summary = columnDrawingSummary(CalculatorEngine.ColumnResult(width = 300.0, depth = 300.0, code = DesignCode.ECP))
        assertEquals(null, summary.concreteStrengthMpa)
        assertEquals(null, summary.steelYieldMpa)
    }
}
