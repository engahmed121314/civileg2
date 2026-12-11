package com.civileg.app.viewmodel

import com.civileg.app.domain.FlatSlabResult
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pending flag is the result's own assessment state, never a phrase in its notes. */
class FlatSlabAssessmentPendingTest {

    @Test
    fun `a reason set means pending`() {
        assertTrue(flatSlabAssessmentPending(FlatSlabResult().copy(notAssessedReason = "the empirical method does not apply")))
    }

    @Test
    fun `an uncomputed deflection means pending`() {
        assertTrue(flatSlabAssessmentPending(FlatSlabResult().copy(deflectionAssessed = false)))
    }

    @Test
    fun `notes text does not make a complete result pending`() {
        val res = FlatSlabResult().copy(codeNotes = listOf("punching NOT ASSESSED at the outer section"))
        assertFalse(flatSlabAssessmentPending(res))
    }
}
