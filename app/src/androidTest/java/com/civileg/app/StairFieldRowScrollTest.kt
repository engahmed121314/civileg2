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
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.Locale
import kotlin.math.abs

/**
 * The stair page sends a rejected field to the row that owns it.
 *
 * The page held a map of item positions and every conditional block was outside it: the support, landing, manual-steel,
 * beam and cage fields all live in one item, and the map sent the top bars and every beam field to the design-code row
 * below them. A rejected beam width therefore scrolled the page to the code chips while the message named the beam
 * width.
 *
 * The page's support, landing, manual-steel, beam, cage and step fields all lived in one item, so the key that owned a
 * field resolved to a container: the page centred the container and left the field 311dp inside it. Each of those
 * groups is its own row now, and the key names the row that carries the field.
 *
 * What the case pins is about the field and nothing else: the row that owns it has its top at the anchor, and the field
 * is inside the viewport afterwards, so the keyboard - which the page already insets for - cannot be over it. The
 * scroll-failure record is asserted alongside them, so a scan that cannot find its key, or a scroll that throws, is a
 * named failure rather than a page that looks like it scrolled to the wrong row.
 *
 * What this case therefore proves, and no more: the row that owns the rejected field has its top at the anchor, the
 * field is inside the viewport after the press, and no scroll failure was recorded. It does not prove that the page
 * anchored the field's own row rather than some other row - a walk that resolved the wrong item would still satisfy all
 * three. That needs the record to carry the key it resolved, which it does not yet; until it does, do not read this
 * case as covering the choice of row.
 *
 * Two clauses were dropped from earlier cuts, both because they measured a neighbouring row rather than the field. An
 * ordering clause required the design-code row to sit above the field; the page does not order its rows that way, and
 * on the device the two nodes overlapped. A distance clause compared the field against the design-code row's distance
 * from the anchor; that row is below the field's row and a lazy list does not compose it at every scroll position, so
 * the lookup could fail for a page that had done nothing wrong. What replaced both is the record: it names the key it
 * looked for, the field it was scrolling to, and how many items it walked.
 */
class StairFieldRowScrollTest {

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
    fun aRejectedBeamWidthDoesNotLandThePageOnTheDesignCodeRow() {
        rule.onNodeWithText(ar(R.string.nav_design_hub)).performClick()
        rule.waitForIdle()
        scrollTo(hasText(ar(R.string.home_stair)))
        rule.onNodeWithText(ar(R.string.home_stair)).performClick()
        rule.waitForIdle()

        // The beam fields only exist once the page is told the stair is carried on beams, and only then is a beam
        // width validated at all: the row that owns the field is created by this press.
        scrollTo(hasText(ar(R.string.st_beam_supported)))
        rule.onNodeWithText(ar(R.string.st_beam_supported)).performClick()
        rule.waitForIdle()

        val field = hasTestTag("field_beamW")
        scrollTo(field)
        rule.onNodeWithTag("field_beamW").performTextReplacement("0")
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
                    "could not put the beam width above the viewport after $swipes swipes: its bottom is " +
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
        // The Design button is the last item of the form: the rows below the field are not followed by the
        // button on screen, so this case scrolls to it the way the user does and then presses it. What it
        // measures is unchanged, the row the page anchors after the rejection.
        scrollTo(hasText(ar(R.string.stair_design_now)))
        assertTrue(
            "the Design button has to be reachable, or the press cannot be made",
            displayed(hasText(ar(R.string.stair_design_now)))
        )

        rule.onNodeWithText(ar(R.string.stair_design_now)).performClick()
        rule.waitUntil(20_000) { displayed(field) }
        rule.waitForIdle()

        // A scroll that threw is not a scroll that landed on the wrong row. The record belongs to this attempt and to
        // this field: focusFirstInvalid clears it as it starts, and the assertion names the id the scroll was for, so a
        // record about some other row cannot satisfy it.
        val scrollFailures = com.civileg.app.ui.compose.validation.FormScrollFailures.snapshot()
        assertTrue(
            "the page failed to scroll to the rejected field, so it is not a wrong-row scroll: $scrollFailures",
            scrollFailures["beamW"] == null
        )

        // Which row key the scroll resolved, not just that it found one. The failure record above is empty when the
        // walk found something; it cannot say what it found, so a row key that has gone stale reads as a page whose
        // geometry happens to be close. The record names the key, and the key is the one the map says owns this field.
        val landing = com.civileg.app.ui.compose.validation.FormScrollFailures.landings()["beamW"]
        assertTrue(
            "the page has to record the row key it resolved for the rejected field, and it recorded no landing for " +
                "beamW. Failures: $scrollFailures",
            landing != null
        )
        val record = landing!!
        assertTrue(
            "the page resolved a different row key than the one that owns the rejected field: recorded $record, " +
                "expected 'stair_beam'",
            record.requestedKey == "stair_beam"
        )

        val viewport = scrollable().fetchSemanticsNode().boundsInRoot
        val anchor = viewport.top + viewport.height / 3f
        val density = ctx.resources.displayMetrics.density
        assertTrue("the rejected beam width is not on screen after Design", displayed(field))
        val fieldBounds = rule.onNodeWithTag("field_beamW").fetchSemanticsNode().boundsInRoot
        // The row that owns the field, by its own tag. The beam row carries the beam width and the other beam fields
        // and nothing else: the support, landing, manual-steel, cage and step fields each have their own row now, so a
        // key cannot resolve to a container and leave the field stranded inside it.
        val rowBounds = rule.onNodeWithTag("row_stair_beam").fetchSemanticsNode().boundsInRoot
        val fieldGap = abs(fieldBounds.top - anchor)
        // scrollItemToCenter places the resolved row's top a third of the viewport down. Two dp is the tolerance on
        // that: it is the rounding of the density conversion, not a window for the page to be wrong in.
        val tolerance = 2f * density
        val rowAtAnchor = abs(rowBounds.top - anchor) <= tolerance
        val fieldInViewport = fieldBounds.top >= viewport.top && fieldBounds.bottom <= viewport.bottom
        val report = "anchor y=${anchor / density}dp (viewport top=${viewport.top / density}dp, " +
            "bottom=${viewport.bottom / density}dp); " +
            "owning row top=${rowBounds.top / density}dp bottom=${rowBounds.bottom / density}dp; " +
            "beam width field top=${fieldBounds.top / density}dp bottom=${fieldBounds.bottom / density}dp " +
            "(${fieldGap / density}dp from the anchor)"
        // Two clauses, both about the field itself. The owning row's top sits at the anchor, which is where
        // scrollItemToCenter puts the row it resolves; the rejected field is inside the viewport, so the keyboard -
        // which the page already insets for - cannot be over it. A third clause compared the field against the
        // design-code row and was dropped: it depended on a neighbouring row being composed, which a lazy list can
        // legitimately fail, and the scroll-failure record now catches a page that scrolled somewhere else by naming
        // the key, the field and the item count instead of inferring it from geometry.
        assertTrue(
            "a rejected beam width must leave the row that owns it at the page's anchor, a third of the viewport " +
                "down. $report",
            rowAtAnchor
        )
        assertTrue(
            "the rejected beam width has to be inside the viewport after the press, so the keyboard cannot be over " +
                "it. $report",
            fieldInViewport
        )
    }
}
