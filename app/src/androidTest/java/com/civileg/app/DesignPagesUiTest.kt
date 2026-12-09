package com.civileg.app

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import com.civileg.app.domain.calculations.exposure.EcpCarbonationCondition
import com.civileg.app.domain.calculations.exposure.EcpExposureClass
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.util.Locale
import android.content.res.Configuration

/**
 * Compose UI smoke tests for the main design flow, running on an emulator in
 * CI (see the ui-test job in .github/workflows/android.yml).
 *
 * The app defaults to Arabic on a fresh install (LocaleHelper), so expected
 * strings are resolved against an Arabic configuration context.
 *
 * Covered flow: launch -> bottom nav -> Design Hub -> Column design ->
 * enter values -> run design -> results appear.
 */
class DesignPagesUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @After
    fun restoreSuiteLanguage() {
        LanguagePin.restore(rule.activity)
        rule.waitForIdle()
    }

    @Before
    fun dismissDonationPromptIfShown() {
        // This class asserts the Arabic page, so it pins Arabic instead of relying on the fresh-install default.
        // The stored language is process state that outlives a test class: another class in the same run may have
        // pinned English, and the restore puts back the language the SUITE started in, not the one this class found.
        LanguagePin.pin(rule.activity, "ar")
        rule.waitForIdle()
        val decline = arString(R.string.donation_decline)
        if (rule.onAllNodesWithText(decline).fetchSemanticsNodes().isNotEmpty()) {
            rule.onNodeWithText(decline).performClick()
            rule.waitForIdle()
        }
    }

    private fun arString(@StringRes id: Int): String {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val config = Configuration(target.resources.configuration)
        config.setLocale(Locale("ar"))
        return target.createConfigurationContext(config).getString(id)
    }

    private fun scrollToText(text: String, timeoutMs: Long = 15_000) {
        rule.waitUntil(timeoutMs) {
            // Pages can host more than one scrollable (e.g. the horizontal code-chip row above the
            // vertical results list); scrollable [0] is not always the one that contains the text.
            runCatching {
                val scrollables = rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().size
                for (i in 0 until scrollables) {
                    runCatching {
                        rule.onAllNodes(hasScrollAction())[i]
                            .performScrollToNode(hasText(text))
                    }
                }
            }
            rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun scrollToTag(tag: String, timeoutMs: Long = 15_000) {
        rule.waitUntil(timeoutMs) {
            runCatching {
                val scrollables = rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().size
                for (i in 0 until scrollables) {
                    runCatching {
                        rule.onAllNodes(hasScrollAction())[i]
                            .performScrollToNode(hasTestTag(tag))
                    }
                }
            }
            rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /**
     * The column page asks for the tension-face exposure class and the Table 2-21 condition before it will
     * design, and neither is preselected. These are the page's own first class and first condition row. The
     * chip label is a Kotlin string on the enum, not a resource, so it is matched in either language rather
     * than against the device's.
     */
    private fun answerCover() {
        val cls = EcpExposureClass.FIRST
        val condition = EcpCarbonationCondition.SEVERE_DRYNESS
        clickAnyOf("${cls.number} - ${cls.labelEn}", "${cls.number} - ${cls.labelAr}")
        clickAnyOf(condition.labelEn, condition.labelAr)
    }

    private fun clickAnyOf(en: String, ar: String, timeoutMs: Long = 15_000) {
        val m = hasText(en) or hasText(ar)
        rule.waitUntil(timeoutMs) {
            runCatching {
                val scrollables = rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().size
                for (i in 0 until scrollables) {
                    runCatching { rule.onAllNodes(hasScrollAction())[i].performScrollToNode(m) }
                }
            }
            rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodes(m)[0].performClick()
    }

    @Test
    fun home_bottomNavigationIsVisible() {
        rule.waitForIdle()
        // The Home label also appears elsewhere on screen (e.g. header), so
        // assert on the first matching node instead of a unique one.
        rule.onAllNodesWithText(arString(R.string.nav_home))[0].assertIsDisplayed()
        rule.onAllNodesWithText(arString(R.string.nav_design_hub))[0].assertIsDisplayed()
    }

    @Test
    fun designHub_opensColumnDesign() {
        rule.onNodeWithText(arString(R.string.nav_design_hub)).performClick()
        rule.waitForIdle()
        // Two cards (Columns, Biaxial) share this title; the first is the
        // standard column design.
        rule.onAllNodesWithText(arString(R.string.home_column))[0].performClick()
        rule.waitForIdle()
        rule.onNodeWithText(arString(R.string.screen_column_title)).assertIsDisplayed()
    }

    @Test
    fun designHub_opensFrameAnalysis_defaultStateRenders() {
        // Frame screen entry at the app's real entry path and default state:
        // the drawing tab (selected by default) must render without crashing.
        rule.onNodeWithText(arString(R.string.nav_design_hub)).performClick()
        rule.waitForIdle()
        scrollToText(arString(R.string.home_frame))
        rule.onNodeWithText(arString(R.string.home_frame)).performClick()
        rule.waitForIdle()
        // Top bar title is only composed if the drawing tab rendered.
        rule.onNodeWithText(arString(R.string.frame_title)).assertIsDisplayed()

        // The results tab must also render at empty/default state.
        rule.onNodeWithText(arString(R.string.frame_tab_results)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(arString(R.string.frame_title)).assertIsDisplayed()
    }

    /**
     * Type into the field that carries a label.
     *
     * A labelled OutlinedTextField does not carry its own label as text: DesignInputField renders the label as a
     * separate AppText inside the field's decoration box, so the node with the text-set action never has the label in
     * its own text. The matcher has to look at the descendants, which is the shape SampleKit.setField already uses.
     *
     * The scroll is not decoration either. The width field sits below the cover questions on the column page, and a
     * LazyColumn does not compose what is off screen, so an uncomposed field is not a missing field - it is below the
     * fold. If a phone user has to scroll to reach the width field, that is worth knowing, and this line is where it
     * shows up.
     */
    private fun typeIntoLabelledField(@StringRes label: Int, value: String) {
        val text = arString(label)
        scrollToText(text)
        rule.onNode(hasSetTextAction() and hasAnyDescendant(hasText(text))).performTextReplacement(value)
    }

    @Test
    fun columnDesign_enterValues_producesResult() {
        // Navigate: bottom tab -> Design Hub -> column card.
        rule.onNodeWithText(arString(R.string.nav_design_hub)).performClick()
        rule.waitForIdle()
        rule.onAllNodesWithText(arString(R.string.home_column))[0].performClick()
        rule.waitForIdle()
        answerCover()

        // Enter section width and moderate service loads (D 300, L 100 give Pu = 1.4 x 300 + 1.6 x 100 = 580 kN
        // for ECP, inside what 400x300 can carry, so a real result must appear).
        typeIntoLabelledField(R.string.column_width_t_mm, "400")
        typeIntoLabelledField(R.string.column_dead_load_d, "300")
        typeIntoLabelledField(R.string.column_live_load_l, "100")

        // Run the design.
        val designNow = arString(R.string.column_design_now)
        scrollToText(designNow)
        rule.onNodeWithText(designNow).performClick()

        // A computed result section must appear.
        val consultantRatio = arString(R.string.consultant_ratio)
        scrollToText(consultantRatio)
        rule.onNodeWithText(consultantRatio).assertIsDisplayed()
    }

    @Test
    fun columnDesign_overloadedSection_showsNoFitVerdict() {
        // Navigate: bottom tab -> Design Hub -> column card.
        rule.onNodeWithText(arString(R.string.nav_design_hub)).performClick()
        rule.waitForIdle()
        rule.onAllNodesWithText(arString(R.string.home_column))[0].performClick()
        rule.waitForIdle()
        answerCover()

        // 400x300 with D 1200, L 500 (Pu = 1.4 x 1200 + 1.6 x 500 = 2480 kN) needs more steel than fits the perimeter at 70 mm clear
        // spacing (the design reference), so the page must SAY that
        // instead of failing silently.
        typeIntoLabelledField(R.string.column_width_t_mm, "400")
        typeIntoLabelledField(R.string.column_dead_load_d, "1200")
        typeIntoLabelledField(R.string.column_live_load_l, "500")

        val designNow = arString(R.string.column_design_now)
        scrollToText(designNow)
        rule.onNodeWithText(designNow).performClick()

        // The verdict appears right under the design button, below the fold of the long
        // form, so scroll until it is composed before asserting.
        scrollToTag("column_calc_errors")
        rule.onNodeWithTag("column_calc_errors").assertIsDisplayed()
    }
}
