// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app

import android.content.res.Configuration
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
import kotlin.math.abs

/**
 * The footing page sends a rejected field to the row that owns it, after a row appears and one disappears.
 *
 * This page is the only one of the four whose list changes length with an input: the service-load row and the
 * combined-only row are mutually exclusive, so choosing the combined footing removes one row and adds another. The page
 * used to resolve a field's row by item position with a hand-maintained `shift = 1`, which was correct only because
 * those two rows are equal in count - a coincidence nothing on the page checked. The rows are keyed now, so the shift
 * is gone.
 *
 * Honest note on what this case is worth: it does not fail on the old code, because the old shift happened to be right
 * for every foundation type the page offers. It is the case that fails the moment that stops being true - a third
 * conditional row, or a type that shows both - which is exactly the change no test would otherwise notice. The
 * comparison is between two measured rows against the page's anchor, with no distance chosen for a viewport: the field's
 * own row, and the boundary row, which is the row a one-off shift would leave at the anchor instead.
 */
class FootingFieldRowScrollTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun ar(id: Int): String {
        val c = Configuration(ctx.resources.configuration)
        c.setLocale(Locale("ar"))
        return ctx.createConfigurationContext(c).getString(id)
    }

    private fun scrollable() = rule.onAllNodes(hasScrollAction())[0]

    private fun scrollTo(m: SemanticsMatcher) {
        rule.waitUntil(20_000) { runCatching { scrollable().performScrollToNode(m); true }.getOrDefault(false) }
        rule.waitForIdle()
    }

    private fun displayed(matcher: SemanticsMatcher): Boolean =
        runCatching { rule.onNode(matcher).assertIsDisplayed(); true }.getOrDefault(false)

    @Test
    fun aRejectedCombinedThicknessLandsOnTheCombinedRowAfterTheTypeChanges() {
        rule.onNodeWithText(ar(R.string.nav_design_hub)).performClick()
        rule.waitForIdle()
        scrollTo(hasText(ar(R.string.home_footing)))
        rule.onNodeWithText(ar(R.string.home_footing)).performClick()
        rule.waitForIdle()

        // The press that changes the list: the combined row appears and the service-load row goes. The read-only field
        // shows the type it is on, and pressing it opens the menu.
        val isolated = "منفصلة"
        val combined = "مشتركة"
        scrollTo(hasText(isolated))
        rule.onNodeWithText(isolated).performClick()
        rule.waitUntil(20_000) { displayed(hasText(combined)) }
        rule.onNodeWithText(combined).performClick()
        rule.waitForIdle()
        assertTrue("the page did not switch to the combined footing, so the row under test was never created",
            displayed(hasText(combined)))

        val field = hasTestTag("field_combinedThickness")
        scrollTo(field)
        rule.onNodeWithTag("field_combinedThickness").performTextReplacement("0")
        rule.waitForIdle()
        // The case needs the press to have work to do, and it needs the page to do it - but it does not need the
        // field off screen. There is not enough content below this field to push it above the viewport top: at the
        // end of the list its bottom still sits below the top, so a precondition that demanded that failed on the
        // page's geometry instead of on the scroll this case is about. What the case measures instead is the gap
        // between the field and the anchor, before the press and after it: a page that never moved leaves the gap
        // where it was, and a page that moved to another row does not close it.
        val viewportBefore = scrollable().fetchSemanticsNode().boundsInRoot
        val anchorBefore = viewportBefore.top + viewportBefore.height / 3f
        val density = ctx.resources.displayMetrics.density
        val fieldBefore = rule.onNodeWithTag("field_combinedThickness").fetchSemanticsNode().boundsInRoot.top
        val gapBefore = abs(fieldBefore - anchorBefore) / density
        // The Design button is the last item of the form: below the combined row sit the boundary, code and site
        // rows, so the button is not on screen while the field is. This case scrolls to it the way the user does and
        // then presses it; what it measures is unchanged, the row the page anchors after the rejection.
        scrollTo(hasText(ar(R.string.footing_design_now)))
        assertTrue(
            "the Design button has to be reachable, or the press cannot be made",
            displayed(hasText(ar(R.string.footing_design_now)))
        )

        rule.onNodeWithText(ar(R.string.footing_design_now)).performClick()
        rule.waitForIdle()

        val viewport = scrollable().fetchSemanticsNode().boundsInRoot
        val anchor = viewport.top + viewport.height / 3f
        // A row that the page did not bring back is not composed at all, so it is looked up without throwing: the
        // failure then says what the page did instead of "node does not exist".
        val fieldNode = runCatching { rule.onNodeWithTag("field_combinedThickness").fetchSemanticsNode() }.getOrNull()
        assertTrue(
            "after the press the field has to be on the page, or the page did not scroll to the row that owns it. " +
                "Before the press its top was ${fieldBefore}px, ${gapBefore}dp from an anchor at ${anchorBefore}px; " +
                "the viewport top is ${viewport.top}px.",
            fieldNode != null
        )
        val fieldTop = fieldNode!!.boundsInRoot.top
        val gapAfter = abs(fieldTop - anchor) / density
        assertTrue(
            "a rejected value has to move the page toward the row that owns its field. Before the press the field's " +
                "top was ${fieldBefore}px, ${gapBefore}dp from an anchor at ${anchorBefore}px; after it the top is " +
                "${fieldTop}px, ${gapAfter}dp from an anchor at ${anchor}px, with the viewport top at " +
                "${viewport.top}px. There was a gap to close and the page did not close it.",
            gapAfter < gapBefore || gapBefore <= 1f
        )
        // The boundary row is the row a one-off shift would leave at the anchor. It is on screen whichever row the page
        // anchored, so its absence is not a way for this case to pass.
        val fieldGap = abs(fieldTop - anchor) / density
        val boundaryNode = runCatching {
            rule.onNodeWithText(ar(R.string.footing_boundary_label)).fetchSemanticsNode()
        }.getOrNull()
        assertTrue(
            "the boundary row has to be on the page after the press, or the two rows cannot be compared against the " +
                "anchor: the field's top is ${fieldTop}px and the viewport top is ${viewport.top}px",
            boundaryNode != null
        )
        val boundaryGap = abs(boundaryNode!!.boundsInRoot.top - anchor) / density
        assertTrue(
            "a rejected combined thickness must leave the row that owns it at the page's anchor. Measured from that " +
                "anchor: the combined row is ${fieldGap}dp away and the boundary row is ${boundaryGap}dp away, so the " +
                "page anchored the wrong row - which is what a position map with a hand-maintained shift does as soon " +
                "as the rows above it stop swapping one for one.",
            fieldGap < boundaryGap
        )
    }
}
