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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.Locale

/**
 * The beam page's steel grade is mandatory and starts unselected. The refusal is the point of removing the default,
 * so it is tested where a user meets it: pressing Design with no grade chosen must name the missing choice, must not
 * design, and the control must be on the page when it opens rather than hunted for.
 *
 * The harnesses in this folder pick a grade through [BeamGradePicker] so they can design; that is why the refusal
 * needs its own test, and why this file does not use that helper.
 */
class BeamGradeRefusalUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun ar(id: Int): String {
        val c = Configuration(ctx.resources.configuration); c.setLocale(Locale("ar"))
        return com.civileg.app.utils.BidiText.isolateReferences(ctx.createConfigurationContext(c).getString(id))
    }

    /**
     * Open the beam page from the design hub and stop once its first section is on screen.
     *
     * The arrival wait reads the page's first item and does not scroll: the Design button is the last item of the
     * page's LazyColumn, so waiting for it here would never be satisfied, and scrolling to it would hide the very
     * question [theGradeControlIsOnThePageWhenItOpens] asks. Each test scrolls to what it needs after this.
     */
    private fun openBeamPage() {
        rule.waitForIdle()
        // The one-time sponsorship prompt is up from the third launch of an install and swallows the first click.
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

    /**
     * Design with no grade chosen. The page's other fields carry their defaults, so validation passes and the only
     * thing missing is the grade: the refusal has to be the reason nothing is designed.
     */
    @Test fun designWithNoGradeChosenIsRefusedAndDesignsNothing() {
        openBeamPage()
        reveal(hasText(ar(R.string.beam_design_now)))
        rule.onNodeWithText(ar(R.string.beam_design_now)).performClick()
        rule.waitForIdle()

        // The refusal, by name, at the field it is about.
        reveal(hasText(ar(R.string.beam_fy_choose_grade)))
        val refusals = rule.onAllNodesWithText(ar(R.string.beam_fy_choose_grade)).fetchSemanticsNodes()
        assertTrue(
            "Design with no steel grade chosen must show '${ar(R.string.beam_fy_choose_grade)}'. It did not, so a " +
                "design would run with a grade the engineer never chose.",
            refusals.isNotEmpty()
        )

        // And nothing was designed. Scrolling to the results header throws when the node is not on the page at all,
        // which is what makes this an assertion about the result and not about where the list happens to be.
        val resultsReachable = runCatching {
            rule.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText(ar(R.string.beam_results_economy)))
        }.isSuccess
        assertTrue(
            "A refused design must leave no result card behind; the results section was found on the page.",
            !resultsReachable
        )
    }

    /** The grade is mandatory and has no default, so it has to be on the page when the page opens. */
    @Test fun theGradeControlIsOnThePageWhenItOpens() {
        openBeamPage()
        // No scroll first: a chip that only exists after a scroll is a field the engineer has to hunt for.
        val chips = rule.onAllNodes(hasTestTag("chip_fy_420"), useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue(
            "The steel-grade chips are not on the beam page when it opens. The grade is mandatory with no default, " +
                "so it cannot sit below the fold behind the geometry and support fields.",
            chips.isNotEmpty()
        )
    }
}
