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
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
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
        // Put the field off screen by measurement, not by hoping one scroll does it. performScrollToNode scrolls the
        // minimum distance that brings its target into view, so on a tall viewport the Design button can be on screen
        // with the field still visible, and a visibility check then fails on a page whose scroll is fine. Drive the
        // list until the field's bottom is above the viewport top, and if that cannot be reached, fail with the
        // numbers instead of letting the case run on a premise it never established.
        var swipes = 0
        while (true) {
            val viewport = scrollable().fetchSemanticsNode().boundsInRoot
            val bottom = rule.onAllNodes(field).fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.bottom
            if (bottom != null && bottom <= viewport.top) break
            if (swipes >= 10) {
                assertTrue(
                    "could not put the combined thickness above the viewport after $swipes swipes: its bottom is " +
                        "${bottom}px against a viewport top of ${viewport.top}px, so the scroll under test would " +
                        "have nothing to do and a result would prove nothing",
                    false
                )
                break
            }
            scrollable().performTouchInput { swipeUp() }
            rule.waitForIdle()
            swipes++
        }
        assertTrue(
            "the Design button has to stay on screen while the field is pushed above it, or the press cannot be made",
            displayed(hasText(ar(R.string.footing_design_now)))
        )

        rule.onNodeWithText(ar(R.string.footing_design_now)).performClick()
        rule.waitUntil(20_000) { displayed(field) }
        rule.waitForIdle()

        val viewport = scrollable().fetchSemanticsNode().boundsInRoot
        val anchor = viewport.top + viewport.height / 3f
        val density = ctx.resources.displayMetrics.density
        val fieldGap = abs(rule.onNodeWithTag("field_combinedThickness").fetchSemanticsNode().boundsInRoot.top - anchor) / density
        // The boundary row is the row a one-off shift would leave at the anchor. On screen whichever row the page
        // anchored - it is three rows below the combined row, so a comparison between the two is well inside one
        // viewport - and measured, not assumed.
        val boundaryGap = abs(
            rule.onNodeWithText(ar(R.string.footing_boundary_label)).fetchSemanticsNode().boundsInRoot.top - anchor
        ) / density
        assertTrue(
            "a rejected combined thickness must leave the row that owns it at the page's anchor. Measured from that " +
                "anchor: the combined row is ${fieldGap}dp away and the boundary row is ${boundaryGap}dp away, so the " +
                "page anchored the wrong row - which is what a position map with a hand-maintained shift does as soon " +
                "as the rows above it stop swapping one for one.",
            fieldGap < boundaryGap
        )
    }
}
