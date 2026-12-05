package com.civileg.app.ui.compose.components.drawings

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The sheet strip takes its word and its colour from one state. Before this, the word came from one boolean and the
 * colour from another, so a sheet could read PRELIMINARY in red, which claims a failure on the channel a reader
 * notices first.
 */
class SheetStatusTest {

    @Test
    fun aFailedListedCheckOutranksAnIncompleteAssessment() {
        val s = DrawingResultSummary(isSafe = false, codeAcceptanceComplete = false, listedChecksFailed = true)
        assertEquals(SheetStatus.FAIL, s.sheetStatus)
        assertEquals("UNSAFE", s.sheetStatusText)
    }

    @Test
    fun anIncompleteAssessmentIsItsOwnStateNotAFailure() {
        val s = DrawingResultSummary(isSafe = true, codeAcceptanceComplete = false)
        assertEquals(SheetStatus.PRELIMINARY, s.sheetStatus)
        assertEquals("PRELIMINARY", s.sheetStatusText)
    }

    @Test
    fun aCompletePassReadsSafe() {
        val s = DrawingResultSummary(isSafe = true, codeAcceptanceComplete = true)
        assertEquals(SheetStatus.PASS, s.sheetStatus)
        assertEquals("SAFE", s.sheetStatusText)
    }

    @Test
    fun aCompleteAssessmentThatIsNotSafeStillFails() {
        val s = DrawingResultSummary(isSafe = false, codeAcceptanceComplete = true)
        assertEquals(SheetStatus.FAIL, s.sheetStatus)
        assertEquals("UNSAFE", s.sheetStatusText)
    }
}
