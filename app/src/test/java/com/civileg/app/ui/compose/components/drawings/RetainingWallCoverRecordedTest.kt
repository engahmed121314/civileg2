package com.civileg.app.ui.compose.components.drawings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Whether a saved retaining-wall record can be drawn at all.
 *
 * The cover defaults to zero on a record saved before the field was stored, and the drawing's own
 * `InputGuard.positive("cover", cover)` then throws from inside the composition - so the page did not refuse the
 * sheet, it crashed, and the message named a parameter instead of the input a reader can enter. The page now asks
 * for the cover when the record carries none, and this is the test that says which records those are.
 */
class RetainingWallCoverRecordedTest {

    @Test
    fun `a record with no cover is not recorded`() {
        assertFalse(retainingWallCoverIsRecorded(0.0))
    }

    @Test
    fun `a cover the design ran on is recorded`() {
        assertTrue(retainingWallCoverIsRecorded(75.0))
        assertTrue(retainingWallCoverIsRecorded(50.0))
        assertTrue(retainingWallCoverIsRecorded(40.0))
    }

    @Test
    fun `a cover that is not a number is not recorded`() {
        assertFalse(retainingWallCoverIsRecorded(Double.NaN))
        assertFalse(retainingWallCoverIsRecorded(Double.POSITIVE_INFINITY))
        assertFalse(retainingWallCoverIsRecorded(-25.0))
    }
}
