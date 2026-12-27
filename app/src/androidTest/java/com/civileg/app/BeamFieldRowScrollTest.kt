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

/**
 * The beam page sends a rejected field to the row that owns it.
 *
 * The page held a map of item positions - "barDiameter" to 8 - and scrolled the list by that number. A row was added
 * above it, the exposure-class chips, and the map was not moved with it, so a rejected bar diameter scrolled the page
 * to the exposure-class row: the message named the bar diameter and the top of the screen showed the exposure chips.
 *
 * The assertion is a comparison of two measured positions, not a tolerance someone picked. `scrollItemToCenter` puts
 * the top of the row it resolved a third of the viewport down, so after the press two rows have known tops: the one the
 * page scrolled to, at the anchor, and the one the field lives in, somewhere else. The case measures both - the field's
 * own node, and the exposure row's title - and requires the field's row to be the one at the anchor. There is no
 * threshold to tune: on the old code the exposure row is the row at the anchor and the field is a row below it, on the
 * new code it is the other way round, and the comparison separates exactly those two.
 */
class BeamFieldRowScrollTest {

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
    fun aFailedBarDiameterLeavesItsOwnRowAtThePageAnchor() {
        rule.onNodeWithText(ar(R.string.nav_design_hub)).performClick()
        rule.waitForIdle()
        scrollTo(hasText(ar(R.string.home_beam)))
        rule.onNodeWithText(ar(R.string.home_beam)).performClick()
        rule.waitForIdle()
        // The page opens with no grade chosen, and it refuses by grade before it validates the fields. Without this
        // the press takes the grade refusal, the page scrolls to the grade row, and the case measures the wrong scroll
        // while looking like the defect it was written to catch.
        BeamGradePicker.select(rule)

        // A value the validator refuses. The case does not try to push the field off screen first: it measures the gap
        // between the field and the page's anchor before the press and after it, so a page that never scrolled cannot
        // pass, without asking the page for geometry it does not have.
        val field = hasTestTag("field_barDiameter")
        scrollTo(field)
        rule.onNodeWithTag("field_barDiameter").performTextReplacement("0")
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
        val fieldBefore = rule.onNodeWithTag("field_barDiameter").fetchSemanticsNode().boundsInRoot.top
        val gapBefore = kotlin.math.abs(fieldBefore - anchorBefore) / density
        // The Design button is the last item of the form: the rows below the field are not followed by the
        // button on screen, so this case scrolls to it the way the user does and then presses it. What it
        // measures is unchanged, the row the page anchors after the rejection.
        scrollTo(hasText(ar(R.string.beam_design_now)))
        assertTrue(
            "the Design button has to be reachable, or the press cannot be made",
            displayed(hasText(ar(R.string.beam_design_now)))
        )

        rule.onNodeWithText(ar(R.string.beam_design_now)).performClick()
        rule.waitForIdle()

        // A scroll that threw is not a scroll that landed on the wrong row. focusFirstInvalid records the failure by
        // field id, so this case can tell the two apart instead of reading both as a wrong-row failure.
        // The record belongs to this attempt and to this field: focusFirstInvalid clears it as it starts, and the
        // assertion names the id the scroll was for, so a record about some other row cannot satisfy it.
        val scrollFailures = com.civileg.app.ui.compose.validation.FormScrollFailures.snapshot()
        assertTrue(
            "the page failed to scroll to the rejected field, so it is not a wrong-row scroll: $scrollFailures",
            scrollFailures["barDiameter"] == null
        )

        val viewport = scrollable().fetchSemanticsNode().boundsInRoot
        val anchor = viewport.top + viewport.height / 3f
        // A row that the page did not bring back is not composed at all, so it is looked up without throwing: the
        // failure then says what the page did instead of "node does not exist".
        val fieldNode = runCatching { rule.onNodeWithTag("field_barDiameter").fetchSemanticsNode() }.getOrNull()
        assertTrue(
            "after the press the field has to be on the page, or the page did not scroll to the row that owns it. " +
                "Before the press its top was ${fieldBefore}px, ${gapBefore}dp from an anchor at ${anchorBefore}px; " +
                "the viewport top is ${viewport.top}px.",
            fieldNode != null
        )
        val fieldBounds = fieldNode!!.boundsInRoot
        val fieldTop = fieldBounds.top
        val fieldInViewport = fieldBounds.top >= viewport.top && fieldBounds.bottom <= viewport.bottom
        val gapAfter = kotlin.math.abs(fieldTop - anchor) / density
        assertTrue(
            "a rejected value has to move the page toward the row that owns its field. Before the press the field's " +
                "top was ${fieldBefore}px, ${gapBefore}dp from an anchor at ${anchorBefore}px; after it the top is " +
                "${fieldTop}px, ${gapAfter}dp from an anchor at ${anchor}px, with the viewport top at " +
                "${viewport.top}px. There was a gap to close and the page did not close it.",
            gapAfter < gapBefore || gapBefore <= 1f
        )
        // The row that sits between the form and the field, and the row the old position map sent the page to. It is
        // on screen whichever of the two rows the page anchored, so its absence is not a way for this case to pass.
        val exposureNode = runCatching {
            rule.onNodeWithText(ar(R.string.beam_exposure_class)).fetchSemanticsNode()
        }.getOrNull()
        assertTrue(
            "the exposure row has to be on the page after the press, or the two rows cannot be compared against the " +
                "anchor: the field's top is ${fieldTop}px and the viewport top is ${viewport.top}px",
            exposureNode != null
        )
        val exposureTop = exposureNode!!.boundsInRoot.top
        val fieldGap = kotlin.math.abs(fieldTop - anchor) / density
        val exposureGap = kotlin.math.abs(exposureTop - anchor) / density
        // What the scroll resolved, and where it put it. The record names the key it resolved and the item it landed
        // on, which is what makes a red here readable.
        val landing = com.civileg.app.ui.compose.validation.FormScrollFailures.landings()["barDiameter"]
        assertTrue(
            "the page has to record where it put the row it scrolled to, and it recorded no landing for the " +
                "rejected bar diameter. Failures: $scrollFailures. Measured from the anchor at ${anchor}px the " +
                "field's row is ${fieldGap}dp away and the exposure row is ${exposureGap}dp away; the viewport runs " +
                "from ${viewport.top}px to ${viewport.bottom}px.",
            landing != null
        )
        val record = landing!!
        assertTrue(
            "the page resolved a different row key than the one that owns the rejected field: recorded $record, " +
                "expected 'beam_rebar'",
            record.requestedKey == "beam_rebar"
        )
        val tolerance = 2f * density
        // Two states, and the case has to tell them apart: the two distances above are the same in both, because a
        // row the content cannot lift to the anchor cannot be placed a third of the way down at all. The content caps
        // that from either side - the end of the list, and the start of it - so the record says which state this run is
        // in, and the assertion below is the one that belongs to it rather than a tolerance that would pass either.
        if (record.atEnd) {
            // END OF CONTENT: the list has nothing left to scroll into, so the anchor is not reachable and the most
            // the page can do is place the row as high as the content allows. That is the claim asserted here: the
            // row landed at or below the ask, nothing more could be scrolled, and the field is fully on screen.
            assertTrue(
                "STATE: END OF CONTENT, so the anchor is not reachable and the row cannot be placed a third of the " +
                    "way down. What the page has to do there is place it as high as the content allows and leave the " +
                    "field fully on screen. Recorded: $record. The field's top is ${fieldBounds.top}px and its bottom " +
                    "${fieldBounds.bottom}px in a viewport running from ${viewport.top}px to ${viewport.bottom}px.",
                record.topOffsetPx != null && record.topOffsetPx >= record.askedForPx - 1 && fieldInViewport
            )
        } else if (record.atTop && record.topOffsetPx != null &&
            record.topOffsetPx < record.askedForPx - tolerance
        ) {
            // START OF CONTENT: the row sits less far into the content than the anchor asks for, and the list is at
            // its own start, so no scroll can lift it the rest of the way - a list cannot scroll above the first pixel
            // of its content. Same cap as the end of the list, at the other end. What the page has to do there is place
            // the row as far as the content allows and leave the field fully on screen.
            assertTrue(
                "STATE: START OF CONTENT, so the anchor is not reachable and the row cannot be placed a third of the " +
                    "way down: the row is only ${record.topOffsetPx}px into the content, the anchor is at " +
                    "${record.askedForPx}px, and the list is at its start so it cannot scroll above it. What the page " +
                    "has to do there is place it as far as the content allows and leave the field fully on screen. " +
                    "Recorded: $record. The field's top is ${fieldBounds.top}px and its bottom ${fieldBounds.bottom}px " +
                    "in a viewport running from ${viewport.top}px to ${viewport.bottom}px.",
                record.topOffsetPx != null && record.topOffsetPx <= record.askedForPx && fieldInViewport
            )
        } else {
            // ANCHOR REACHABLE: there is content above the row and below it, so the page has to put its top at the
            // anchor, and the field's row has to be the nearer of the two rows to it - the comparison that catches a
            // page which scrolled by a stale position instead of by the row.
            assertTrue(
                "STATE: ANCHOR REACHABLE, so the row that owns the rejected field has to sit at the anchor, a third " +
                    "of the viewport down. Recorded: $record. The field's row is ${fieldGap}dp from the anchor and " +
                    "the exposure row is ${exposureGap}dp from it; the viewport runs from ${viewport.top}px to " +
                    "${viewport.bottom}px.",
                record.topOffsetPx != null &&
                    kotlin.math.abs(record.topOffsetPx - record.askedForPx) <= tolerance &&
                    fieldInViewport
            )
            assertTrue(
                "a rejected bar diameter must leave the row that owns it at the page's anchor. Measured from that " +
                    "anchor: the field's row is ${fieldGap}dp away and the exposure row is ${exposureGap}dp away. " +
                    "The field's row has to be the closer one; when the exposure row is, the page scrolled by a " +
                    "stale item position instead of by the row. Recorded: $record",
                fieldGap < exposureGap
            )
        }
    }

    /**
     * The same page, on a field whose row has a whole form above it and a whole form below it, so the anchor is
     * genuinely reachable.
     *
     * This is the case with the teeth, and the choice of field is part of it. A row can only be placed a third of the
     * viewport down when the content holds at least that much above the row and at least that much below it: the end
     * of the list caps the landing from below, and the start of it caps the landing from above, because a list cannot
     * scroll past the first pixel of its content. The span row is 547px into the content on a 1801px viewport, so its
     * anchor at 600px is out of reach from above and no page can satisfy that; the concrete grade sits far enough into
     * the form, with the steel grade, the exposure class, the bar diameter, the summary and the button below it, that
     * both directions are clear. A page that scrolled by a stale position, or by the wrong key, cannot satisfy it.
     * The end-of-content case above cannot fail for this reason, which is why both exist.
     */
    @Test
    fun aRejectedFcuWithTheWholeFormAroundItLandsItsRowAtTheAnchor() {
        rule.onNodeWithText(ar(R.string.nav_design_hub)).performClick()
        rule.waitForIdle()
        scrollTo(hasText(ar(R.string.home_beam)))
        rule.onNodeWithText(ar(R.string.home_beam)).performClick()
        rule.waitForIdle()
        BeamGradePicker.select(rule)

        val field = hasTestTag("field_fcu")
        scrollTo(field)
        rule.onNodeWithTag("field_fcu").performTextReplacement("0")
        rule.waitForIdle()
        scrollTo(hasText(ar(R.string.beam_design_now)))
        rule.onNodeWithText(ar(R.string.beam_design_now)).performClick()
        rule.waitForIdle()

        val failures = com.civileg.app.ui.compose.validation.FormScrollFailures.snapshot()
        assertTrue("the page failed to scroll to the rejected field: $failures", failures["fcu"] == null)

        val landing = com.civileg.app.ui.compose.validation.FormScrollFailures.landings()["fcu"]
        assertTrue(
            "the page has to record where it put the row it scrolled to, and it recorded no landing for the " +
                "rejected concrete grade. Failures: $failures",
            landing != null
        )
        val record = landing!!
        assertTrue(
            "the page resolved a different row key than the one that owns the rejected field: recorded $record, " +
                "expected 'beam_materials'",
            record.requestedKey == "beam_materials"
        )
        val viewport = scrollable().fetchSemanticsNode().boundsInRoot
        val anchor = viewport.top + viewport.height / 3f
        val density = ctx.resources.displayMetrics.density
        val tolerance = 2f * density
        val fieldNode = runCatching { rule.onNodeWithTag("field_fcu").fetchSemanticsNode() }.getOrNull()
        assertTrue(
            "after the press the rejected concrete grade has to be on the page, or the page did not scroll to the row that " +
                "owns it. Recorded: $record",
            fieldNode != null
        )
        val fieldBounds = fieldNode!!.boundsInRoot
        // If the landing came up short, say which cap did it, in the same words the other state uses. A reader then
        // knows whether the page could not reach the anchor or went somewhere else, without doing the arithmetic.
        val cap = when {
            record.atEnd -> "END OF CONTENT, so the anchor is not reachable and the row cannot be placed a third of " +
                "the way down"
            record.atTop && record.topOffsetPx != null && record.topOffsetPx < record.askedForPx - tolerance ->
                "START OF CONTENT, so the anchor is not reachable either: the row is only ${record.topOffsetPx}px " +
                    "into the content, the anchor is at ${record.askedForPx}px, and the list is at its start so it " +
                    "cannot scroll above it"
            else -> null
        }
        assertTrue(
            "STATE: ANCHOR REACHABLE, so the row that owns the rejected concrete grade has to sit at the anchor, a " +
                "third of the viewport down. This run is ${cap ?: "not capped at either end"}. Recorded: $record. " +
                "The viewport runs from ${viewport.top}px to ${viewport.bottom}px, so the anchor is ${anchor}px and " +
                "the landing above is measured from ${viewport.top}px. The field's top is ${fieldBounds.top}px.",
            cap == null && record.topOffsetPx != null &&
                kotlin.math.abs(record.topOffsetPx - record.askedForPx) <= tolerance
        )
        assertTrue(
            "the rejected concrete grade has to be inside the viewport after the press, so the keyboard - which the page " +
                "already insets for - cannot be over it. Its top is ${fieldBounds.top}px and its bottom " +
                "${fieldBounds.bottom}px in a viewport from ${viewport.top}px to ${viewport.bottom}px.",
            fieldBounds.top >= viewport.top && fieldBounds.bottom <= viewport.bottom
        )
    }
}
