package com.civileg.app.ui.compose.components.drawings

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The strap footing drawing is given the cover and the column widths the design ran on.
 *
 * The screen assembled them from the form's text with the page's own defaults behind it (`?: 300.0` twice, `?: 75.0` at
 * one call site and a bare `75.0` at the other), while StrapFootingResult carried coverMm, col1WidthMm and col2WidthMm.
 * A strap footing with a 400 mm column and a 50 mm cover was drawn at 300 and 75, and the two call sites could disagree
 * about the cover between the card and the exported capture.
 */
class StrapFootingDrawingNumbersTest {

    @Test
    fun `the design's numbers win over the form`() {
        val n = strapFootingDrawingNumbers(
            designCoverMm = 50.0, designCol1WidthMm = 400.0, designCol2WidthMm = 500.0,
            enteredCover = "75", enteredCol1Width = "300", enteredCol2Width = "300"
        )
        assertEquals("the cover the design used", 50.0, n.coverMm, 0.0)
        assertEquals("column 1 as designed", 400.0, n.col1WidthMm, 0.0)
        assertEquals("column 2 as designed", 500.0, n.col2WidthMm, 0.0)
    }

    @Test
    fun `a record with no design numbers falls back to the form`() {
        val n = strapFootingDrawingNumbers(
            designCoverMm = 0.0, designCol1WidthMm = 0.0, designCol2WidthMm = 0.0,
            enteredCover = "60", enteredCol1Width = "450", enteredCol2Width = "350"
        )
        assertEquals(60.0, n.coverMm, 0.0)
        assertEquals(450.0, n.col1WidthMm, 0.0)
        assertEquals(350.0, n.col2WidthMm, 0.0)
    }

    @Test
    fun `a record and a form with nothing leave the page defaults, named in one place`() {
        val n = strapFootingDrawingNumbers(
            designCoverMm = 0.0, designCol1WidthMm = 0.0, designCol2WidthMm = 0.0,
            enteredCover = "", enteredCol1Width = "", enteredCol2Width = ""
        )
        assertEquals(75.0, n.coverMm, 0.0)
        assertEquals(300.0, n.col1WidthMm, 0.0)
        assertEquals(300.0, n.col2WidthMm, 0.0)
    }
}
