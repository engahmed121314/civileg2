// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app

import android.content.res.Configuration
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.Locale

/**
 * The beam page's concrete grade is bounded by the code, and the bound is the point of the change: an engineer who
 * types a value the code does not allow must be told at the field, with the clause as the reason, and nothing may be
 * designed on the value he typed.
 *
 * What this guards against is the shape the whole change exists to end: a value outside the code being quietly moved
 * to the nearest allowed one and designed with, so the page reports a design for a number nobody entered.
 *
 * The refusal is shown as soon as the value is out of range, before Design is pressed, so the first assertion does not
 * touch the button at all. The second one presses it and requires that no result card appears.
 */
class BeamFcuBoundUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    /**
     * The Arabic resource, as the page renders it.
     *
     * A clause reference in the resource is isolated by arabicUiText before it reaches the semantics tree, so the node
     * carries U+2066..U+2069 around the reference while the raw resource does not: the same sentence in different
     * bytes, and a matcher on the raw string finds nothing. The expected string goes through the same isolation, so
     * the test compares sentences rather than bytes and the isolation is not weakened to make it pass.
     */
    private fun ar(id: Int, vararg args: Any): String {
        val c = Configuration(ctx.resources.configuration); c.setLocale(Locale("ar"))
        return com.civileg.app.utils.BidiText.isolateReferences(
            ctx.createConfigurationContext(c).getString(id, *args)
        )
    }

    private fun openBeamPage() {
        rule.waitForIdle()
        if (rule.onAllNodesWithText(ar(R.string.donation_decline)).fetchSemanticsNodes().isNotEmpty())
            rule.onNodeWithText(ar(R.string.donation_decline)).performClick()
        rule.onNodeWithText(ar(R.string.nav_design_hub)).performClick()
        reveal(hasText(ar(R.string.home_beam)))
        rule.onNodeWithText(ar(R.string.home_beam)).performClick()
        rule.waitUntil(20000) {
            runCatching { rule.onAllNodesWithText(ar(R.string.beam_section_support)).fetchSemanticsNodes().isNotEmpty() }
                .getOrDefault(false)
        }
        rule.waitForIdle()
    }

    private fun reveal(m: androidx.compose.ui.test.SemanticsMatcher) {
        rule.waitUntil(20000) {
            runCatching { rule.onAllNodes(hasScrollAction())[0].performScrollToNode(m); true }.getOrDefault(false)
        }
        rule.waitForIdle()
    }

    @Test fun fcuOutsideTheCodeBoundIsRefusedAtTheFieldAndNothingIsDesigned() {
        openBeamPage()
        // The concrete grade sits in the single form, so there is no tab to open.

        // 75 MPa is above the 60 MPa ceiling of clause 2-3-2-1-2, so the field must refuse it.
        rule.onNodeWithTag("field_fcu").performTextReplacement("75")
        rule.waitForIdle()

        val refusal = ar(R.string.code_bound_refusal, "20", "60", "ECP 203 2-3-2-1-2")
        reveal(hasText(refusal))
        assertTrue(
            "Typing 75 into fcu must be refused at the field with the clause as the reason ('$refusal'). It was not, " +
                "so the page would design on a grade the code does not allow.",
            rule.onAllNodesWithText(refusal).fetchSemanticsNodes().isNotEmpty()
        )

        // Design must not produce a result on the refused value.
        reveal(hasText(ar(R.string.beam_design_now)))
        rule.onNodeWithText(ar(R.string.beam_design_now)).performClick()
        rule.waitForIdle()
        val resultsReachable = runCatching {
            rule.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText(ar(R.string.beam_results_economy)))
        }.isSuccess
        assertTrue("A refused concrete grade must leave no result card behind.", !resultsReachable)
    }

    @Test fun theBoundIsOnTheScreenBeforeAnythingIsTyped() {
        openBeamPage()
        // The concrete grade sits in the single form, so there is no tab to open.

        val bound = ar(R.string.code_bound_range, "20", "60")
        val clause = ar(R.string.code_bound_clause, "ECP 203", "2-3-2-1-2")
        reveal(hasText(bound))
        assertTrue(
            "The concrete grade's bound ('$bound') must be printed on the page, not only shown after a bad value.",
            rule.onAllNodesWithText(bound).fetchSemanticsNodes().isNotEmpty()
        )
        assertTrue(
            "The clause the bound comes from ('$clause') must be on the page.",
            rule.onAllNodesWithText(clause).fetchSemanticsNodes().isNotEmpty()
        )
    }
}
