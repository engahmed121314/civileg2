// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.components.drawings

import com.civileg.app.domain.entities.GenericSafetyCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Negative control: removing a check row, or a check with no result, must never turn the badge to PASS
 * or raise the passed count. Same verdict on the card, the PDF strip and the drawing strip (all read these properties).
 */
class DrawingBadgeNegativeControlTest {

    private fun pass(name: String) = GenericSafetyCheck(name, 0.5, 1.0, "-", true)
    private fun noResult(name: String) = GenericSafetyCheck(name, 0.0, 0.0, "-", false, notAssessed = true)

    @Test
    fun checkWithNoResultKeepsBadgeUnverifiedEvenWhenTheRestPass() {
        val s = DrawingResultSummary(
            isSafe = true,
            safetyChecks = listOf(pass("Flexure"), pass("Shear"), noResult("Required check without a method")),
            codeAcceptanceComplete = true
        )
        assertEquals("UNVERIFIED", s.safetyLabel)
        assertTrue(s.acceptanceIncomplete)
        assertEquals(1, s.notAssessedCheckCount)
        assertEquals(0, s.failedCheckCount)
        // passed = total - failed - noResult = 2 of 3, never 3 of 3
        assertEquals(2, s.safetyChecks.size - s.failedCheckCount - s.notAssessedCheckCount)
    }

    @Test
    fun aFailedCheckOutranksAnIncompleteOne() {
        val s = DrawingResultSummary(
            isSafe = false,
            safetyChecks = listOf(GenericSafetyCheck("Shear", 2.0, 1.0, "-", false), noResult("Required check without a method")),
            listedChecksFailed = true
        )
        assertEquals("FAIL", s.safetyLabel)
    }

    @Test
    fun completeAndPassingStaysPass() {
        val s = DrawingResultSummary(isSafe = true, safetyChecks = listOf(pass("Flexure"), pass("Shear")), codeAcceptanceComplete = true)
        assertEquals("PASS", s.safetyLabel)
    }
}
