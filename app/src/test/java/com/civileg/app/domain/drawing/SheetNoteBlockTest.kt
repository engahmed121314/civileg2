// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.drawing

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The note block's sizes, pinned to the millimetres it carried before they were written as multiples of the body size.
 *
 * The block had 2.5 written into it nine times, in paper millimetres, next to multiples of it. Each site now asks the
 * sheet for the multiple instead, so the block follows the one constant the sheet is set in. This test is the proof
 * that nothing moved when that happened, and the alarm if the body size ever changes under a block that was tuned at
 * 2.5: it fails rather than letting the block drift away from the rest of the sheet.
 */
class SheetNoteBlockTest {

    @Test
    fun `the body size is the one the block was tuned at`() {
        // If this fails, the note block is already inconsistent with the sheet and that has to be looked at before the
        // multiples below are trusted.
        assertEquals(2.5, SheetPaper.BODY_TEXT_MM, 1e-9)
    }

    @Test
    fun `every multiple reproduces the millimetre it replaced`() {
        assertEquals(4.5, SheetPaper.bodyTextMm(1.8), 1e-9)   // a line's pitch
        assertEquals(5.0, SheetPaper.bodyTextMm(2.0), 1e-9)   // a schedule row
        assertEquals(3.75, SheetPaper.bodyTextMm(1.5), 1e-9)  // a cell's baseline below the row line
        assertEquals(6.0, SheetPaper.bodyTextMm(2.4), 1e-9)   // the block's foot
        assertEquals(4.0, SheetPaper.bodyTextMm(1.6), 1e-9)   // the frame inset
        assertEquals(3.0, SheetPaper.bodyTextMm(1.2), 1e-9)   // the table's foot
        assertEquals(2.0, SheetPaper.bodyTextMm(0.8), 1e-9)   // the advance a character was counted at
    }

    @Test
    fun `every size follows the body constant together`() {
        // Proportional, so moving BODY_TEXT_MM moves the pitch, the row, the baseline and the foot in step instead of
        // one of them staying behind.
        assertEquals(2.0, SheetPaper.bodyTextMm(2.0) / SheetPaper.bodyTextMm(1.0), 1e-9)
        assertEquals(1.5, SheetPaper.bodyTextMm(1.5) / SheetPaper.bodyTextMm(1.0), 1e-9)
        assertEquals(0.8, SheetPaper.bodyTextMm(0.8) / SheetPaper.bodyTextMm(1.0), 1e-9)
    }
}
