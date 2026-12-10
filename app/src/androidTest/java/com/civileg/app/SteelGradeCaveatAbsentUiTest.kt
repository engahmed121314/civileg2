package com.civileg.app

import android.content.res.Configuration
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.Locale

/**
 * The pages that carry fy as a strength, not a grade, open with no caveat.
 *
 * Those pages never read Table 4-1, so their engine cannot refuse an unprinted grade: a wrong default there is
 * invisible in the design. What makes it visible is the caveat line, which appears beside the field whenever the typed
 * grade is not one of the seven Table 4-1 prints. A page that opens on a printed grade shows no caveat, so this test
 * fails the day a default goes back to 360, 280 or 520 - the one thing that can go wrong on these pages.
 *
 * Each test waits for the fy field's own label before checking for the caveat. Without that the check would pass on a
 * page that never rendered the field, which proves nothing.
 *
 * Not covered here, and why: RebarToolScreen and QuickToolsScreen carry fy inside individual tools rather than on the
 * page, so on a fresh open the field may not be on screen at all and the same check would be vacuous until each tool's
 * entry point is driven. Those two go with part 3, next to the four refusal pages.
 */
class SteelGradeCaveatAbsentUiTest {

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun ar(id: Int): String {
        val c = Configuration(ctx.resources.configuration); c.setLocale(Locale("ar"))
        return ctx.createConfigurationContext(c).getString(id)
    }

    private fun count(tag: String) = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().size

    /** Open a design-hub page and wait until its fy field label is on screen. */
    private fun openAndWaitForFyField(titleRes: Int, fyLabel: String) {
        rule.waitForIdle()
        // The one-time sponsorship prompt is up from the third launch of an install and swallows the first click.
        if (rule.onAllNodesWithText(ar(R.string.donation_decline)).fetchSemanticsNodes().isNotEmpty())
            rule.onNodeWithText(ar(R.string.donation_decline)).performClick()
        rule.onNodeWithText(ar(R.string.nav_design_hub)).performClick()
        rule.waitUntil(20000) {
            runCatching { rule.onAllNodesWithText(ar(titleRes)).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
        }
        rule.onNodeWithText(ar(titleRes)).performClick()
        rule.waitUntil(20000) {
            runCatching { rule.onAllNodesWithText(fyLabel).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
        }
        rule.waitForIdle()
    }

    private fun assertNoCaveatOnOpen(page: String, fyLabel: String) {
        assertTrue("$page did not show its fy field, so the caveat check proves nothing",
            rule.onAllNodesWithText(fyLabel).fetchSemanticsNodes().isNotEmpty())
        assertTrue(
            "$page opened on a steel grade ECP 203 Table 4-1 does not print: the caveat is showing on a fresh open",
            count("steel_grade_caveat") == 0
        )
    }

    @Test fun `raft foundation opens with no caveat`() {
        val fy = ar(R.string.steel_fy_mpa)
        openAndWaitForFyField(R.string.raft_title, fy)
        assertNoCaveatOnOpen("Raft Foundation", fy)
    }

    @Test fun `strip footing opens with no caveat`() {
        // StripFoundationScreen labels this field with a literal, not a resource, so the label is the same in both locales.
        val fy = "fy (MPa)"
        openAndWaitForFyField(R.string.strip_title, fy)
        assertNoCaveatOnOpen("Strip Footing", fy)
    }

    @Test fun `soil structure opens with no caveat`() {
        // SoilStructureScreen labels this field with a literal Arabic string.
        val fy = "\u0625\u062c\u0647\u0627\u062f \u0627\u0644\u062e\u0636\u0648\u0639 fy (MPa)"
        openAndWaitForFyField(R.string.home_soil_structure, fy)
        assertNoCaveatOnOpen("Soil-Structure Interaction", fy)
    }
}
