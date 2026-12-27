// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app

import android.content.res.Configuration
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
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
 * The four pages that share the beam's rejected-field scroll, on a device.
 *
 * PR #2204 changed two things the other pages never asked for and no case covered: `focusFirstInvalid` now focuses
 * before it places the row instead of after, and the item-index overload of `scrollItemToCenter` now waits for the
 * list's viewport to stop changing height before it scrolls. Footing, stair, slab and column all call that overload
 * from their Design button, and column reaches it through a `LaunchedEffect` on the validation tick rather than from
 * the press itself. This case is the device run for those four pages: press Design with a form that has something
 * wrong in it, then assert where the rejected field's row actually ended up and that it is still there once the
 * keyboard has finished moving the window.
 *
 * Those pages pass no field id to the scroll, so they record no landing and no failure - the record the beam case
 * reads does not exist here. The geometry has to come from the semantics tree: the field's own bounds, the
 * scrollable's bounds, and the list's own scroll offset from its axis range. That is enough to say which of the three
 * states the page is in, and each state has its own claim:
 *
 * - ANCHOR REACHABLE, the list is between its two ends: the row has to sit a third of the viewport down, within 2dp.
 * - START OF CONTENT, the list is at offset 0: the row cannot be lifted to the anchor from above, so the claim is that
 *   the row is at or above the anchor and the field is fully on screen.
 * - END OF CONTENT, the scroll that is left cannot close the gap: the row sits more below the anchor than the list can
 *   still scroll, so the row cannot be pushed to the anchor from below and the claim is that the row is at or below the
 *   anchor and the field is fully on screen. This is decided from the two numbers, not from the offset reaching its
 *   maximum: a list that stops short of its end with less scroll left than the gap cannot put the row at the anchor
 *   either, and calling that ANCHOR REACHABLE would fail a page for a landing the content does not allow.
 *
 * The keyboard claim is the second half of each case. The placement runs while the keyboard is animating in, and this
 * window is padded by the IME inset rather than resized, so the list's height changes underneath the scroll. Each case
 * therefore measures the field until its bounds stop changing and asserts on that settled position, not on the first
 * frame after the press: a page that placed the row correctly and then let the keyboard move it away fails here.
 */
class RejectedFieldRowScrollOnTheOtherFormsTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val density get() = ctx.resources.displayMetrics.density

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

    private fun openPage(label: Int) {
        rule.onNodeWithText(ar(R.string.nav_design_hub)).performClick()
        rule.waitForIdle()
        scrollTo(hasText(ar(label)))
        // The home card prints its title once, but the list can hold a second node carrying the same text while it
        // settles; the first one is the card, which is what a reader taps.
        rule.onAllNodesWithText(ar(label))[0].performClick()
        rule.waitForIdle()
    }

    private fun typeInto(tag: String, value: String) {
        scrollTo(hasTestTag(tag))
        rule.onNodeWithTag(tag).performTextReplacement(value)
        rule.waitForIdle()
    }

    private fun pressDesign(label: Int) {
        scrollTo(hasText(ar(label)))
        rule.onNodeWithText(ar(label)).performClick()
        rule.waitForIdle()
    }

    /**
     * The field's bounds once they have stopped changing.
     *
     * The keyboard animates in after the focus request, and the list's height follows it. Reading once, immediately
     * after the press, would measure the page mid-animation; this waits for the same bounds three reads in a row so the
     * assertion is about where the row ended up, not where it was passing through.
     */
    private fun settledFieldBounds(tag: String): Rect? {
        var previous: Rect? = null
        var stableReads = 0
        repeat(40) {
            rule.waitForIdle()
            val now = runCatching { rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot }.getOrNull()
            val last = previous
            if (now != null && last != null && now.top == last.top && now.bottom == last.bottom) {
                stableReads++
                if (stableReads >= 3) return now
            } else {
                stableReads = 0
            }
            previous = now
            Thread.sleep(50)
        }
        return previous
    }

    /**
     * Where the page put the rejected field's row, and whether the keyboard left it there.
     *
     * The anchor is the ROW's top, not the field's. The page scrolls to an item, and the item is the row: where the
     * field sits inside that row is layout, not placement. The stair page is the case that proved the difference - its
     * `stair_materials` row carries 8dp of top padding, so the page put the row exactly on the anchor while the field
     * inside it sat 7.87dp lower, and measuring the field failed a placement the page had made correctly. The field is
     * still measured, for the thing that is actually about the field: that it is fully on screen.
     */
    private fun assertTheRejectedRowLanded(page: String, fieldTag: String, rowTag: String) {
        val rowBounds = settledFieldBounds(rowTag)
        assertTrue(
            "$page: after pressing Design the rejected field's row has to be on the page at all, or the page never " +
                "scrolled to the row that owns it.",
            rowBounds != null
        )
        val viewport = scrollable().fetchSemanticsNode().boundsInRoot
        val range = scrollable().fetchSemanticsNode().config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
        val offset = range?.value?.invoke() ?: 0f
        val maxOffset = range?.maxValue?.invoke() ?: 0f
        val anchor = viewport.top + viewport.height / 3f
        val tolerance = 2f * density
        val gap = kotlin.math.abs(rowBounds!!.top - anchor)
        val fieldBounds = runCatching { rule.onNodeWithTag(fieldTag).fetchSemanticsNode().boundsInRoot }.getOrNull()
        val fieldOnScreen = fieldBounds != null &&
            fieldBounds.top >= viewport.top && fieldBounds.bottom <= viewport.bottom
        // The anchor is only reachable while the scroll that is left can close the gap. A list that stops short of
        // its maximum with less scroll left than the row sits below the anchor cannot put the row there, and that is
        // a fact about the content rather than a tolerance: it is the end-of-content claim. It is granted only when
        // the remaining scroll provably cannot close the gap, so a page that had the room and stopped short still
        // fails on the anchor.
        val belowTheAnchor = rowBounds.top - anchor
        val scrollLeft = maxOffset - offset
        val state = when {
            offset <= 0.5f -> "START OF CONTENT"
            belowTheAnchor > scrollLeft + tolerance -> "END OF CONTENT"
            else -> "ANCHOR REACHABLE"
        }
        val atTheAnchor = when (state) {
            "START OF CONTENT" -> rowBounds.top <= anchor + tolerance
            "END OF CONTENT" -> rowBounds.top >= anchor - tolerance
            else -> gap <= tolerance
        }
        // How the placement ended and on which frame: one line in the run output. A red then says whether the page was
        // still watching the window when it stopped, and whether the change it was watching for arrived inside the cap
        // or at the last frame. Nothing below is asserted on it.
        val placement = com.civileg.app.ui.compose.validation.FormScrollFailures.lastPlacement()
        println("$page: STATE: $state, placement $placement")
        assertTrue(
            "$page: the rejected field has to be on screen after the press - a row on the anchor with its field off " +
                "the page is not a placement. The field's top is ${fieldBounds?.top}px and its bottom " +
                "${fieldBounds?.bottom}px, in a viewport running from ${viewport.top}px to ${viewport.bottom}px. " +
                "State: $state, placement $placement.",
            fieldOnScreen
        )
        assertTrue(
            "$page: STATE: $state, placement $placement. After the press the rejected field's row has to be where " +
                "this page can put it - at the anchor a third of the way down when the content allows it, and against " +
                "the start or the end of the content when it does not - and it has to still be there once the " +
                "keyboard has finished moving the window. Measured on the settled page: the row's top is " +
                "${rowBounds.top}px against an anchor at ${anchor}px, a gap of ${gap / density}dp, in a viewport " +
                "running from ${viewport.top}px to ${viewport.bottom}px; the list's scroll offset is $offset of " +
                "$maxOffset px, so ${scrollLeft}px of scroll is left. The field inside that row is " +
                "${if (fieldOnScreen) "fully on screen" else "not fully on screen"}.",
            atTheAnchor
        )
    }

    /**
     * Column, and the case the viewport guard exists for.
     *
     * This page is the one of the four whose scroll does not start from the button: the press hands a validation
     * result to the view model, and a LaunchedEffect on the validation tick then focuses and places the row. That
     * effect can run on a composition whose list has not been measured yet, which is why awaitStableViewport refuses
     * to call two zero heights settled.
     */
    @Test
    fun aRejectedFyOnTheColumnPageLeavesItsRowWhereTheKeyboardDoesNotMoveIt() {
        openPage(R.string.home_column)
        // An ECP column is not designed until the frame bracing and the end condition are chosen: without them the
        // page refuses on the slenderness inputs and no validation result reaches the effect at all.
        scrollTo(hasText(ar(R.string.column_bracing_braced)))
        rule.onNodeWithText(ar(R.string.column_bracing_braced)).performClick()
        rule.waitForIdle()
        scrollTo(hasText(ar(R.string.column_end_fixed_fixed)))
        rule.onNodeWithText(ar(R.string.column_end_fixed_fixed)).performClick()
        rule.waitForIdle()
        typeInto("field_fy", "0")
        pressDesign(R.string.column_design_now)
        assertTheRejectedRowLanded("Column", "field_fy", "row_column_materials")
    }

    /**
     * Footing, rejected on the page as it opens: every other required field has a value, and the service axial load is
     * the one the page asks for first.
     */
    @Test
    fun aRejectedServiceLoadOnTheFootingPageLeavesItsRowWhereTheKeyboardDoesNotMoveIt() {
        openPage(R.string.home_footing)
        pressDesign(R.string.footing_design_now)
        assertTheRejectedRowLanded("Footing", "field_axialServiceLoad", "row_footing_service_load")
    }

    /** Stair, rejected at the steel grade: the fields above it are the page's own defaults and stay valid. */
    @Test
    fun aRejectedFyOnTheStairPageLeavesItsRowWhereTheKeyboardDoesNotMoveIt() {
        openPage(R.string.home_stair)
        typeInto("field_fy", "0")
        pressDesign(R.string.stair_design_now)
        assertTheRejectedRowLanded("Stair", "field_fy", "row_stair_materials")
    }

    /** Slab, rejected at the concrete grade, which sits mid form with a whole page above and below it. */
    @Test
    fun aRejectedFcuOnTheSlabPageLeavesItsRowWhereTheKeyboardDoesNotMoveIt() {
        openPage(R.string.home_slab)
        typeInto("field_fcu", "0")
        pressDesign(R.string.slab_design_now)
        assertTheRejectedRowLanded("Slab", "field_fcu", "row_slab_materials")
    }
}
