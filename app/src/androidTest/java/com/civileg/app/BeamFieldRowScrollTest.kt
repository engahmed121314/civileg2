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

        // A value the validator refuses, then the field is put off screen so the scroll has work to do. Without that
        // precondition the case could pass on a page that never scrolled at all.
        val field = hasTestTag("field_barDiameter")
        scrollTo(field)
        rule.onNodeWithTag("field_barDiameter").performTextReplacement("0")
        rule.waitForIdle()
        scrollTo(hasText(ar(R.string.beam_design_now)))
        assertTrue(
            "the bar diameter was still on screen after scrolling to the Design button, so the scroll under test " +
                "would have nothing to do and a green result would prove nothing",
            !displayed(field)
        )

        rule.onNodeWithText(ar(R.string.beam_design_now)).performClick()
        rule.waitUntil(20_000) { displayed(field) }
        rule.waitForIdle()

        val viewport = scrollable().fetchSemanticsNode().boundsInRoot
        val anchor = viewport.top + viewport.height / 3f
        val fieldTop = rule.onNodeWithTag("field_barDiameter").fetchSemanticsNode().boundsInRoot.top
        // The row that sits between the form and the field, and the row the old position map sent the page to. It is
        // on screen whichever of the two rows the page anchored, so its absence is not a way for this case to pass.
        val exposureTop = rule.onNodeWithText(ar(R.string.beam_exposure_class)).fetchSemanticsNode().boundsInRoot.top
        val density = ctx.resources.displayMetrics.density
        val fieldGap = kotlin.math.abs(fieldTop - anchor) / density
        val exposureGap = kotlin.math.abs(exposureTop - anchor) / density
        assertTrue(
            "a rejected bar diameter must leave the row that owns it at the page's anchor, a third of the viewport " +
                "down, because that is where the page scrolls a rejected field. Measured from that anchor: the field's " +
                "row is ${fieldGap}dp away and the exposure row is ${exposureGap}dp away. The field's row has to be the " +
                "closer one; when the exposure row is, the page scrolled by a stale item position instead of by the row.",
            fieldGap < exposureGap
        )
    }
}
