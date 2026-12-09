package com.civileg.app

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.os.LocaleListCompat
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * Column page sample (ECP 203-2025, fcu 25, fy 400, 300 x 300 unless stated, H 3.0 m, no moments).
 * The page takes service dead load D and live load L and forms Pu with the ECP combination 1.4 D + 1.6 L.
 *  CASE1 D 350, L 350: Pu = 490 + 560 = 1050 kN, design Pu = 1050 + 1.4 x 25 x 0.09 x 3.0 = 1059.45 kN.
 *        Eq 4-12-a alone would ask (1059450 - 787500) / 259.25 = 1049 mm2, but with no moment entered the
 *        member is designed for Pu x e_min = 21.19 kN.m and the P-M check at the ECP 203-2025 3-2-1-2 Eq 3-16
 *        factors (e/t = 20/300 = 0.0667, gamma_c 1.7167, gamma_s 1.3161) needs 1260 mm2, which is the larger
 *        demand and so governs. The page prints that P-M figure and no Eq 4-12-a demand note.
 *  CASE2 D 400, L 400: Pu = 560 + 640 = 1200 kN, design Pu 1209.45. Eq 4-12-a alone gives 1628 mm2; the same
 *        P-M check at the Eq 3-16 factors needs 1890 mm2, so 1890 is what the page prints and no demand note appears.
 *  CASE3 250 x 250, D 600, L 600: Pu = 840 + 960 = 1800 kN, required steel 4859 mm2 is above the 4% maximum (2500 mm2):
 *        the page stops with "No valid bar layout ... increase the section" and shows no result or drawing.
 *  CASE4 input change: back to the CASE1 loads, the CASE2 steel figure (1890) must be gone and 1260 back.
 *  CASE6 300 x 400, D 500, L 187.5 (Pu 700 + 300 = 1000), moments Mx = 1.4 x 20 + 1.6 x 7.5 = 40, My = 1.4 x 10 + 1.6 x 10 = 30 kN.m:
 *        e is above e_min, so the P-M steel governs, 960 mm2 (hand check in ECPColumnAxialSteelTest), and Eq 4-12-a is not shown.
 *  CASE5 Live load left blank: the field shows the required-value error and no result appears.
 */
class ColumnSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "column") }

    /**
     * The expectations in this class are English, so the class pins English. It restores the language the SUITE
     * started in, not the one it found when it began: the stored language is process state that outlives the class,
     * so a class that restores "what I found" hands the next class whatever the class before it chose.
     */
    @Before
    fun pinEnglish() {
        LanguagePin.pin(rule.activity, "en")
        rule.waitForIdle()
    }

    @After
    fun restoreSuiteLanguage() {
        LanguagePin.restore(rule.activity)
        rule.waitForIdle()
    }

    /**
     * The page will not design until the tension-face exposure class and the Table 2-21 condition are answered,
     * and neither is preselected: a cover read from a class nobody chose is a number the engineer did not enter.
     * These two are the page's own first class and first condition row. The chip label is a Kotlin string on the
     * enum, not a resource, and the language is pinned to English above, so it is matched as written.
     */
    private fun answerCover() {
        k.tapClickable(hasText("1 - first"))
        k.tapClickable(hasText("severe dryness, relative humidity below 30 percent"))
    }

    /**
     * Tap Design and capture the screen.
     *
     * [waitFor] names the node that proves the design finished. A text change is not proof: the button press itself
     * changes the page (the keyboard closes, a validation note appears, a section expands), so a case that waited only
     * for "the text moved" captured the form again and its result assertions reported missing rows on a result that had
     * never been drawn. Cases whose design ends in a card pass the card's anchor; the two that end in a validation note
     * (3 draws no result card at all, 5 refuses on a missing load) pass nothing, because for them the note IS the
     * finished state and the dump is what proves it.
     */
    private fun design(case: String, waitFor: SemanticsMatcher? = null, pressByAction: Boolean = false) {
        // Waiting on "PDF Report" is satisfied by the previous case's screen; wait for the
        // screen itself to move so the dump cannot read a pre-design state (same pattern as FlatSlab).
        val before = k.screenTexts()
        // pressByAction is a diagnostic, not the normal path: it invokes the button's click action instead of tapping
        // its centre, so a case that presses and sees nothing can say whether the touch arrived. Cases that already
        // reach their result keep the touch, because a touch is the only thing that proves the button is reachable.
        if (pressByAction) k.pressAction(k.L("Design Column Now")) else k.tapClickable(k.L("Design Column Now"))
        k.waitTextChanged(before)
        if (waitFor != null) {
            // A result that never appears is dumped from the top, not from wherever the wait left the page. The wait
            // swipes down looking for the card, so its dump covers the bottom of the form; the page's own reason for
            // refusing - the "Required: ..." note and the field it names - sits at the top, above the window the
            // failing dump covers. This dump is written before the failure is rethrown, so the artifact says why.
            try {
                k.waitVisible(waitFor, 30000)
            } catch (e: AssertionError) {
                k.toTop(); k.shot("$case-no-result-top"); k.dump("$case-no-result-top")
                throw e
            }
        }
        k.toTop(); k.shot("$case-viewall"); k.dump("$case-result")
        k.shotCard("$case-results", k.R_("column_applied_pu"))
        k.shotCard("$case-boq", k.R_("column_boq_title"))
    }

    @Test fun columnOwnerCases() {
        // The expectations below are English: an engine note is printed in English and the clause note is
        // localized, so a device that came up in Arabic would render the clause note in Arabic and this test would
        // report a failure about the device rather than about the page. Pin the language through the app's own
        // switch, which is what SettingsScreen calls: it writes the key the page reads for its own labels and it
        // re-derives the activity's resources in attachBaseContext. AppCompatDelegate cannot do that here, because
        // MainActivity wraps its base context with LocaleHelper and the stored language wins.
        k.open("home_column_biaxial")
        k.step("1-ecp-default") {
            k.tapClickable(k.L("Egyptian Code (ECP)"))
            answerCover()
            k.setField("Width (t) mm", "300"); k.setField("Depth (t) mm", "300")
            k.setField("Column Height (m)", "3.0"); k.setField("Dead Load D (kN)", "350"); k.setField("Live Load L (kN)", "350")
            design("1")
            // The engine settles which note this case prints: at e = e_min the Eq 4-12-a demand is 1049 mm2 and the
            // P-M check needs 1260 mm2, so the P-M figure governs and the Eq 4-12-a demand note is not printed.
            // ECPColumn prints that note only when the axial steel binds (axialSteelBinding), which it does not here.
            k.expect("1", "steel from the P-M interaction", "required As = 1260 mm2")
            k.expectAbsent("1", "axial load needs As")
            // With both cover questions answered the refusal is gone; the result card below is what the rest of
            // this case asserts, so if it ever comes back the first expectation fails with a reason.
            k.expectAbsent("1", "No design yet")
            k.export("1-ecp-default", k.L("PDF Report"))
            // Diagnostic only, no assertion: the export is what is being measured, so the screen immediately after
            // the tap says which way it went - a "PDF Error" line means the writer threw, an unchanged page means
            // the export never started.
            k.dump("1-after-export")
        }
        k.step("2-ecp-axial-governs") {
            k.setField("Dead Load D (kN)", "400"); k.setField("Live Load L (kN)", "400"); design("2")
            // Same at 1209 kN: Eq 4-12-a alone gives 1628 mm2, the P-M check needs 1890, so 1890 is the figure printed
            // and the Eq 4-12-a demand note is not. ECPColumnAxialSteelTest pins the 1890 from the engine.
            k.expect("2", "steel from the P-M interaction", "required As = 1890 mm2")
            k.expectAbsent("2", "axial load needs As")
            k.expectAbsent("2", "needs As = 1049 mm2", "required As = 1260 mm2")
            k.export("2-ecp-axial-governs", k.L("PDF Report"))
        }
        k.step("3-ecp-fail") {
            k.setField("Width (t) mm", "250"); k.setField("Depth (t) mm", "250")
            k.setField("Dead Load D (kN)", "600"); k.setField("Live Load L (kN)", "600")
            k.tapClickable(k.L("Design Column Now"))
            k.waitVisible(k.L("increase the section", substring = true), 30000)
            k.toTop(); k.shot("3-viewall"); k.dump("3-result")
            // The one case that draws no result card, so it is also the one that exercises the note path.
            k.shotCard("3-results", k.R_("column_applied_pu"))
            k.shotCard("3-boq", k.R_("column_boq_title"))
            // Required steel exceeds the 4% maximum: the page stops with the layout error and draws nothing.
            k.expect("3", "increase the section", "limit: 4 bars of dia 25", "required 4859 mm2 exceeds the maximum steel 2500 mm2")
            k.expectAbsent("3", "Eq 4-12-a")
        }
        k.step("4-input-change") {
            k.setField("Width (t) mm", "300"); k.setField("Depth (t) mm", "300")
            k.setField("Dead Load D (kN)", "350"); k.setField("Live Load L (kN)", "350"); design("4")
            k.expect("4", "required As = 1260 mm2")
            k.expectAbsent("4", "required As = 1890 mm2", "needs As = 4859 mm2")
        }
        k.step("5-live-load-required") {
            k.setField("Width (t) mm", "300"); k.setField("Depth (t) mm", "300")
            k.clearField("Live Load L (kN)")
            k.tapClickable(k.L("Design Column Now"))
            k.waitVisible(k.L("Required: enter a value"), 30000)
            k.toTop(); k.dump("5-result")
            k.expect("5", "Required: enter a value")
            k.expectAbsent("5", "Eq 4-12-a")
        }
        k.step("6-moments-factored") {
            k.setField("Dead Load D (kN)", "500"); k.setField("Live Load L (kN)", "187.5")
            k.setField("Depth (t) mm", "400")
            k.setField("Moment Mx from D (kN.m)", "20"); k.setField("Moment Mx from L (kN.m)", "7.5")
            k.setField("Moment My from D (kN.m)", "10"); k.setField("Moment My from L (kN.m)", "10")
            design("6", k.R_("column_applied_pu"), pressByAction = true)
            k.expect("6", "960")
            // e = 49.4 mm is above max(0.05t, 20 mm) = 20 mm, so the page states the Eq 4-12-a limit as a plain fact
            // and leaves the axial capacity row out; the Eq 4-12-a axial DESIGN note is not printed either. The wording
            // must never be "NOT ASSESSED" - that reads as a verdict the page did not make.
            k.expect("6", "Eq 4-12-a covers", "no axial capacity is derived")
            k.expectAbsent("6", "axial load needs As", "NOT ASSESSED")
        }
        k.finish()
    }
}
