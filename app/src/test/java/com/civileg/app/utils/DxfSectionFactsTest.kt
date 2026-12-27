// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.ui.compose.components.drawings.DrawingResultSummary
import com.civileg.app.ui.compose.components.drawings.statusWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The circular column's sheet is a section only, and it printed the ties and the main bars and nothing else: no cover, no
 * strengths, no verdict. The page shows that DXF section whenever the geometry builds, so the measured title block was
 * the fallback and the sheet a reader actually takes away carried none of the three facts.
 *
 * These are the three lines it now carries, and the rule that a missing fact prints no line rather than a plausible one.
 */
class DxfSectionFactsTest {

    @Test
    fun `the section carries the cover, the strengths and the verdict`() {
        val lines = ElementDxfDrawings.sectionFactLines(coverMm = 40.0, fcuMpa = 30.0, fyMpa = 420.0, status = "SAFE")
        assertEquals(listOf("COVER 40 mm", "MATERIALS fcu 30 MPa, fy 420 MPa", "STATUS SAFE"), lines)
    }

    @Test
    fun `a fact the result does not carry prints no line`() {
        assertTrue("nothing to print", ElementDxfDrawings.sectionFactLines(null, null, null, null).isEmpty())
        assertEquals(
            "a strength alone is still named",
            listOf("MATERIALS fy 420 MPa"),
            ElementDxfDrawings.sectionFactLines(null, null, 420.0, null)
        )
        assertEquals(
            "the cover alone",
            listOf("COVER 45 mm"),
            ElementDxfDrawings.sectionFactLines(45.0, null, null, null)
        )
    }

    @Test
    fun `the verdict is worded once for the block and the sheet`() {
        assertEquals("SAFE", statusWord(DrawingResultSummary(isSafe = true)))
        assertEquals("UNSAFE", statusWord(DrawingResultSummary(isSafe = false)))
        assertEquals("UNVERIFIED", statusWord(DrawingResultSummary(isSafe = true, codeAcceptanceComplete = false)))
        assertEquals(
            "a listed failure outranks an incomplete assessment",
            "UNSAFE",
            statusWord(DrawingResultSummary(isSafe = true, codeAcceptanceComplete = false, listedChecksFailed = true))
        )
    }
}
