package com.civileg.app

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.util.Locale
import android.content.Context
import android.content.res.Configuration
import androidx.test.espresso.Espresso
import com.civileg.app.domain.calculations.FrameAnalysisEngine
import com.civileg.app.viewmodel.FrameAnalysisViewModel
import com.civileg.app.db.FrameSettingsCodec
import com.civileg.app.domain.entities.FrameAnalysisSettings
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser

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

    @Before
    fun dismissDonationPromptIfShown() {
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
    fun designHub_opensFrameWorkspace_withItsToolsReachable() {
        // The frames route must open the workspace page. This case used to walk to the results TAB of the five-tab
        // analysis page, which is the page the route opened before 3443b903f sent it to the wrong screen, so the
        // assertion was about a page the app no longer reaches and it could not tell the two apart anyway.
        //
        // What it asserts now is what the user needs from that route: the page that carries the member tool and the
        // solve control opened, and both controls are there and reachable. Both are pressed and found by tag, not by
        // a label, because a case that matches the page's own words agrees with whatever the page happens to print.
        rule.onNodeWithText(arString(R.string.nav_design_hub)).performClick()
        rule.waitForIdle()
        scrollToText(arString(R.string.home_frame))
        rule.onNodeWithText(arString(R.string.home_frame)).performClick()
        rule.waitForIdle()

        // The member tool is the control the analysis page does not have at all: at zero members the workspace page
        // offers it as the start panel's placement button. Its presence is the page identity, not the title.
        rule.waitUntil(20_000) {
            runCatching { rule.onNodeWithTag("frame_member_placement").assertIsDisplayed() }.isSuccess
        }
        rule.onNodeWithTag("frame_member_placement").performClick()
        rule.waitForIdle()

        // The solve control is the other one: present on the canvas row, disabled until a model has two nodes and a
        // member, so the case asserts it is there and that it is disabled at the page's default state.
        rule.waitUntil(20_000) {
            runCatching { rule.onNodeWithTag("frame_solve").assertIsDisplayed() }.isSuccess
        }
        rule.onNodeWithTag("frame_solve").assertIsNotEnabled()
    }

    @Test
    fun frameReviewKeepsOneMissingAxisFromBecomingATrustedResult() {
        val (nodes, members, loads) = FrameAnalysisEngine.createSimplePortalFrame(6.0, 4.0, 20.0)
        val prefs = rule.activity.getSharedPreferences(FrameAnalysisViewModel.DRAFT_PREFS, Context.MODE_PRIVATE)
        val keys = listOf("columnBracing", "columnBracingMinor")
        val gson = Gson()
        val draft = JsonObject().apply {
            addProperty("version", 1)
            add("nodes", gson.toJsonTree(nodes))
            add("members", gson.toJsonTree(members))
            add("memberLoads", gson.toJsonTree(loads))
            add(FrameSettingsCodec.KEY, JsonParser.parseString(FrameSettingsCodec.encode(FrameAnalysisSettings())).asJsonObject.apply {
                keys.forEach { remove(it) }
            })
        }
        check(prefs.edit().putString(FrameAnalysisViewModel.DRAFT_KEY, draft.toString()).commit())
        try {
            rule.onNodeWithText(arString(R.string.nav_design_hub)).performClick()
            scrollToText(arString(R.string.home_frame))
            rule.onNodeWithText(arString(R.string.home_frame)).performClick()
            val open = "frame_settings_review_help"
            rule.waitUntil(20_000) { rule.onAllNodesWithTag(open).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText(arString(R.string.frame_review_needed)).assertIsDisplayed()
            rule.onNodeWithTag(open).performClick()

            fun confirm(key: String) = rule.onNodeWithTag("frame_settings_review_confirm_$key")
                .performScrollTo().assertIsDisplayed().performClick()
            confirm(keys.first())
            rule.onNodeWithTag("frame_settings_review_confirm_${keys.first()}").assertDoesNotExist()
            rule.onNodeWithTag("frame_settings_review_confirm_${keys.last()}").assertIsDisplayed()
            rule.onNodeWithTag("frame_results_ready", useUnmergedTree = true).assertDoesNotExist()
            confirm(keys.last())
            rule.onNodeWithText(arString(R.string.close)).performClick()
            rule.onNodeWithText(arString(R.string.frame_review_solve_again)).assertIsDisplayed()
            rule.onNodeWithTag("frame_results_ready", useUnmergedTree = true).assertDoesNotExist()

            rule.onNodeWithTag("frame_solve").performClick()
            rule.waitUntil(120_000) {
                rule.onAllNodesWithTag("frame_results_ready", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            rule.onNodeWithTag(open).assertDoesNotExist()
        } finally {
            // Leaving first lets the frame's onCleared finish its final autosave before the test wipes its fixture.
            runCatching { Espresso.pressBack(); rule.waitForIdle() }
            prefs.edit().clear().commit()
        }
    }

    @Test
    fun columnDesign_enterValues_producesResult() {
        // Navigate: bottom tab -> Design Hub -> column card.
        rule.onNodeWithText(arString(R.string.nav_design_hub)).performClick()
        rule.waitForIdle()
        rule.onAllNodesWithText(arString(R.string.home_column))[0].performClick()
        rule.waitForIdle()

        // Enter section width and moderate service loads (D 300, L 100 give Pu = 1.4 x 300 + 1.6 x 100 = 580 kN
        // for ECP, inside what 400x300 can carry, so a real result must appear).
        rule.onNode(
            hasSetTextAction() and hasText(arString(R.string.section_width_b_mm))
        ).performTextReplacement("400")
        rule.onNode(
            hasSetTextAction() and hasText(arString(R.string.column_dead_load_d))
        ).performTextReplacement("300")
        rule.onNode(
            hasSetTextAction() and hasText(arString(R.string.column_live_load_l))
        ).performTextReplacement("100")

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

        // 400x300 with D 1200, L 500 (Pu = 1.4 x 1200 + 1.6 x 500 = 2480 kN) needs more steel than fits the perimeter at 70 mm clear
        // spacing (the design reference), so the page must SAY that
        // instead of failing silently.
        rule.onNode(
            hasSetTextAction() and hasText(arString(R.string.section_width_b_mm))
        ).performTextReplacement("400")
        rule.onNode(
            hasSetTextAction() and hasText(arString(R.string.column_dead_load_d))
        ).performTextReplacement("1200")
        rule.onNode(
            hasSetTextAction() and hasText(arString(R.string.column_live_load_l))
        ).performTextReplacement("500")

        val designNow = arString(R.string.column_design_now)
        scrollToText(designNow)
        rule.onNodeWithText(designNow).performClick()

        // The verdict appears right under the design button, below the fold of the long
        // form, so scroll until it is composed before asserting.
        scrollToTag("column_calc_errors")
        rule.onNodeWithTag("column_calc_errors").assertIsDisplayed()
    }
}
