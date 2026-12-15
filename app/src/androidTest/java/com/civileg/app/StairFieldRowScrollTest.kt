package com.civileg.app

import android.content.res.Configuration
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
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
 * The tolerance is the design-code row's own height, measured from the row itself, rather than a distance picked for
 * the viewport: `scrollItemToCenter` puts the anchored row's top exactly at the anchor, so a row at the anchor measures
 * zero and any row that is not there measures at least its own height away. The second clause says the same thing in
 * the direction that matters - the rejected field's row has to be the nearer of the two - so a layout where the code
 * row sat closer to the anchor than the field would fail rather than pass on the first clause alone. A row that is not
 * on screen at all is not at the anchor either, and that case is named rather than left to the comparison.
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
        assertTrue(
            "the Design button has to stay on screen while the field is pushed above it, or the press cannot be made",
            displayed(hasText(ar(R.string.stair_design_now)))
        )

        rule.onNodeWithText(ar(R.string.stair_design_now)).performClick()
        rule.waitUntil(20_000) { displayed(field) }
        rule.waitForIdle()

        val viewport = scrollable().fetchSemanticsNode().boundsInRoot
        val anchor = viewport.top + viewport.height / 3f
        val density = ctx.resources.displayMetrics.density
        assertTrue("the rejected beam width is not on screen after Design", displayed(field))
        val fieldNode = rule.onNodeWithTag("field_beamW").fetchSemanticsNode()
        val fieldBounds = fieldNode.boundsInRoot
        // The design-code row is the row the old position map sent the page to. Its own height is the tolerance: a row
        // at the anchor measures zero from it, and a row that is not there measures at least its own height. Nothing
        // here depends on how tall the viewport is.
        val fieldGap = abs(fieldBounds.top - anchor)
        // Every node that carries the text, not just the first: the string is shared (DesignCodeSelectorRow renders it,
        // and three other resources read "Design Code"), so a match list is the only way to tell a form row from a
        // result line. The failure below prints signed bounds and the matched text so one run identifies the node.
        val codeMatcher = hasText(ar(R.string.sw_design_code))
        val codeNodes = runCatching { rule.onAllNodes(codeMatcher).fetchSemanticsNodes() }.getOrDefault(emptyList())
        val codeNode = codeNodes.firstOrNull()
        val codeBounds = codeNode?.boundsInRoot
        val codeText = codeNode?.config?.getOrNull(SemanticsProperties.Text)?.joinToString(" | ") { it.text }
        val codeGap = codeBounds?.let { abs(it.top - anchor) } ?: Float.MAX_VALUE
        val codeHeight = codeBounds?.let { it.bottom - it.top } ?: 0f
        // Walk the matched node's ancestors and name each one, so a run says where the text lives instead of leaving it
        // to be guessed from a height. Nothing on the page changes; this only describes the tree the test already holds.
        fun describe(node: SemanticsNode?, depth: Int = 0): String {
            if (node == null || depth > 6) return ""
            val tag = node.config.getOrNull(SemanticsProperties.TestTag)
            val role = node.config.getOrNull(SemanticsProperties.Role)
            val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString("|") { it.text }
            val b = node.boundsInRoot
            val me = "  " + "  ".repeat(depth) + "#$depth tag=$tag role=$role text=\"$text\" " +
                "top=${b.top / density}dp bottom=${b.bottom / density}dp"
            return me + "\n" + describe(node.parent, depth + 1)
        }
        val report = "anchor y=${anchor / density}dp (viewport top=${viewport.top / density}dp, " +
            "bottom=${viewport.bottom / density}dp); " +
            "beam width field top=${fieldBounds.top / density}dp bottom=${fieldBounds.bottom / density}dp " +
            "(${fieldGap / density}dp from the anchor); " +
            "\"Design Code\" matches=${codeNodes.size} " +
            "top=${codeBounds?.let { it.top / density }}dp bottom=${codeBounds?.let { it.bottom / density }}dp " +
            "text=\"$codeText\" (${codeGap / density}dp from the anchor, ${codeHeight / density}dp tall)\n" +
            "matched node ancestry:\n" + describe(codeNode)
        assertTrue(
            "a rejected beam width must not leave the design-code row at the page's anchor: the page scrolled by a " +
                "stale item position instead of by the row that owns the rejected field. $report",
            codeGap > codeHeight && fieldGap < codeGap
        )
    }
}
