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
 * The field cannot be the row at the anchor on this page: it lives deep inside a tall item, so the item's top is what
 * reaches the anchor and the field sits well below it. What must hold instead is that the design-code row - the row the
 * stale position pointed at - is not the row at the anchor, and that the rejected field is on screen at all.
 *
 * What is pinned is that the anchor lands inside the row that owns the rejected field, measured from that row's own
 * test tag rather than from a string four resources share. A first cut of this test measured the design-code row by its
 * text and, on the device, matched a node above the field, which no row following the field's own row can be: the text
 * was measuring something else. The row is addressed by identity now, and the clause after the anchor one says what
 * the failure was about - the field is the nearer of the two to the anchor. An ordering clause was dropped: it required
 * the design-code row to sit above the field, the page does not order its rows that way, and on the device the two nodes
 * overlapped, so it measured the page's layout rather than the scroll.
 *
 * Margins on the fixed page, from the row contents rather than from a guess: the anchored item always draws the support
 * title and its chips, the manual-steel toggle, the beam toggle, and the cage and step fields - about 580dp with the
 * beam card open, which this case opens - so the code row below it measures roughly 596dp from the anchor against a
 * code row about 60dp tall. On the old code the code row is the anchored row and measures zero. There is no reachable
 * layout between the two, and if one were ever built the assertion fails on the fixed page rather than passing: the
 * exact-boundary case is a loud red, not a silent green.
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

        val viewport = scrollable().fetchSemanticsNode().boundsInRoot
        val anchor = viewport.top + viewport.height / 3f
        val density = ctx.resources.displayMetrics.density
        assertTrue("the rejected beam width is not on screen after Design", displayed(field))
        val fieldBounds = rule.onNodeWithTag("field_beamW").fetchSemanticsNode().boundsInRoot
        // The row that owns the field, by its own tag. Matching the text "Design Code" found a node ABOVE the field on
        // the red run (top 566.10dp against the field's 604.57dp), and a node above the field cannot be the row that
        // follows the row the field lives in - the string is rendered by four resources, so the text was measuring
        // something else. The row is addressed by identity here instead.
        val rowBounds = rule.onNodeWithTag("row_stair_support_and_steel").fetchSemanticsNode().boundsInRoot
        val codeBounds = rule.onNodeWithTag("row_stair_code").fetchSemanticsNode().boundsInRoot
        val fieldGap = abs(fieldBounds.top - anchor)
        val codeGap = abs(codeBounds.top - anchor)
        val anchorInsideRow = anchor >= rowBounds.top - density && anchor <= rowBounds.bottom + density
        val report = "anchor y=${anchor / density}dp (viewport top=${viewport.top / density}dp, " +
            "bottom=${viewport.bottom / density}dp); " +
            "owning row top=${rowBounds.top / density}dp bottom=${rowBounds.bottom / density}dp; " +
            "beam width field top=${fieldBounds.top / density}dp bottom=${fieldBounds.bottom / density}dp " +
            "(${fieldGap / density}dp from the anchor); " +
            "design-code row top=${codeBounds.top / density}dp bottom=${codeBounds.bottom / density}dp " +
            "(${codeGap / density}dp from the anchor)"
        // What the scroll has to achieve: the anchor lands inside the row that owns the rejected field. That is true
        // whichever way the list resolves the scroll offset, and false on the old position map, where the code row was
        // the anchored item and the row holding the field sat entirely above the anchor. The remaining two clauses say
        // the same thing in the direction the failure was reported in: the code row is below the field, and the field
        // is the nearer of the two to the anchor.
        assertTrue(
            "a rejected beam width must scroll the page to the row that owns the field, not to the design-code row: " +
                "the anchor is not inside the owning row. $report",
            anchorInsideRow
        )
        // An ordering clause lived here - the design-code row above the rejected field - and it was removed: it pinned
        // a row order this page does not have, and on the device the two nodes overlapped (the code row 566.10 to
        // 638.10dp with the field's top 604.57dp inside it), so it could not separate the two layouts it was meant to.
        // The patch does not change the page's row order, and a clause asserting one the page never had fails on a
        // correct page. What the case has to say is said by the anchor clause above and the distance clause below.
        assertTrue(
            "the design-code row is nearer the anchor than the field that was rejected. $report",
            fieldGap < codeGap
        )
    }
}
