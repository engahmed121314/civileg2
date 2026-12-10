package com.civileg.app

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.os.LocaleListCompat
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import com.civileg.app.viewmodel.ColumnTrace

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

    private fun design(case: String) {
        // Waiting on "PDF Report" is satisfied by the previous case's screen; wait for the
        // screen itself to move so the dump cannot read a pre-design state (same pattern as FlatSlab).
        val before = k.screenTexts()
        k.tapClickable(k.L("Design Column Now"))
        k.waitTextChanged(before)
        k.toTop(); k.shot("$case-viewall"); k.dump("$case-result")
        // The card first, then what the card says. Every case that comes through here ends in the result card, and a
        // card that was never drawn has to read as that one fact rather than as the strings it would have carried.
        // The dump is what is checked: a matcher can only see a composed node, and this card sits below the fold.
        k.expectCard(case, k.E("column_applied_pu"))
        k.shotCard("$case-results", k.R_("column_applied_pu"))
        k.shotCard("$case-boq", k.R_("column_boq_title"))
    }

    /**
     * The same press as [design], with its own record kept in 6-diagnostic.txt: when each step happened, whether the
     * screen changed before the wait gave up, and the view model's event log (handler entered, engine returned, a later
     * edit clearing the result). It asserts nothing and the card assertion stays in [design]'s path: the case still goes
     * through expectCard, so a missing card fails exactly as before.
     */
    private fun designRecorded(case: String) {
        val t0 = android.os.SystemClock.elapsedRealtime()
        val log = StringBuilder()
        fun at(what: String) { log.append("t=").append(android.os.SystemClock.elapsedRealtime()).append(" (+").append(android.os.SystemClock.elapsedRealtime() - t0).append(" ms) test ").append(what).append('\n') }
        ColumnTrace.reset(); ColumnTrace.enabled = true
        try {
            val before = k.screenTexts()
            at("before tap, ${before.size} texts on screen")
            k.tapClickable(k.L("Design Column Now"))
            at("tap returned")
            var changed = false
            val deadline = System.currentTimeMillis() + 5000
            while (System.currentTimeMillis() < deadline) {
                rule.waitForIdle()
                if (k.screenTexts() != before) { changed = true; break }
                android.os.SystemClock.sleep(120)
            }
            at(if (changed) "screen text changed after the press" else "screen text did NOT change within 5000 ms")
            k.toTop(); k.shot("$case-viewall"); at("screenshot taken")
            k.dump("$case-result"); at("dump finished")
            k.expectCard(case, k.E("column_applied_pu"))
            k.shotCard("$case-results", k.R_("column_applied_pu"))
            k.shotCard("$case-boq", k.R_("column_boq_title"))
            at("card checks done")
        } finally {
            ColumnTrace.enabled = false
            k.write("$case-diagnostic.txt", log.toString() + "--- view model events ---\n" + ColumnTrace.dump() + "\n")
        }
    }

    @Test fun columnOwnerCases() {
        k.open("home_column_biaxial")
        k.step("1-ecp-default") {
            k.tapClickable(k.L("Egyptian Code (ECP)"))
            k.setField("Width (t) mm", "300"); k.setField("Depth (t) mm", "300")
            k.setField("Column Height (m)", "3.0"); k.setField("Axial dead load D, without the column's own weight (kN)", "350"); k.setField("Live Load L (kN)", "350")
            design("1")
            k.expect("1", "Eq 4-12-a", "required As = 1260 mm2")
            k.export("1-ecp-default", k.L("PDF Report"))
            // Diagnostic only, no assertion: the export is what is being measured, so the screen immediately after
            // the tap says which way it went - a "PDF Error" line means the writer threw, an unchanged page means
            // the export never started.
            k.dump("1-after-export")
        }
        k.step("2-ecp-axial-governs") {
            k.setField("Axial dead load D, without the column's own weight (kN)", "400"); k.setField("Live Load L (kN)", "400"); design("2")
            k.expect("2", "Eq 4-12-a", "required As = 1890 mm2")
            k.expectAbsent("2", "needs As = 1049 mm2", "required As = 1260 mm2")
            k.export("2-ecp-axial-governs", k.L("PDF Report"))
        }
        k.step("3-ecp-fail") {
            k.setField("Width (t) mm", "250"); k.setField("Depth (t) mm", "250")
            k.setField("Axial dead load D, without the column's own weight (kN)", "600"); k.setField("Live Load L (kN)", "600")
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
            k.setField("Axial dead load D, without the column's own weight (kN)", "350"); k.setField("Live Load L (kN)", "350"); design("4")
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
            k.setField("Axial dead load D, without the column's own weight (kN)", "500"); k.setField("Live Load L (kN)", "187.5")
            k.setField("Depth (t) mm", "400")
            k.setField("Moment Mx from D (kN.m)", "20"); k.setField("Moment Mx from L (kN.m)", "7.5")
            k.setField("Moment My from D (kN.m)", "10"); k.setField("Moment My from L (kN.m)", "10")
            designRecorded("6")
            k.expect("6", "960")
            // e = 49.4 mm is above max(0.05t, 20 mm) = 20 mm, so the page states the Eq 4-12-a limit as a plain fact
            // and leaves the axial capacity row out; the Eq 4-12-a axial DESIGN note is not printed either. The wording
            // must never be "NOT ASSESSED" - that reads as a verdict the page did not make.
            k.expect("6", "Eq 4-12-a covers", "no axial capacity is derived")
            k.expectAbsent("6", "axial load needs As", "NOT ASSESSED")
        }
        k.finish()
    }

    /**
     * The load-combination chip row on the Arabic page, as a device screenshot rather than an argument.
     *
     * The page opens on DEAD_LIVE, the longest label the row can print - "ميت + حي (1.4D+1.6L / 1.2D+1.6L)" - so the
     * page at rest is already the widest case the page can produce. The image is the evidence that the label is whole:
     * a label cut at the card edge still appears complete in the semantics dump, so the dump cannot show the defect the
     * row was opened for, and only the frame can.
     */
    @Test fun columnChipRowArabic() {
        k.step("chips-ar") {
            // try/finally rather than runCatching: a failure in the case has to fail it, and the locale has to go back
            // either way.
            try {
                rule.runOnUiThread { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("ar")) }
                rule.activityRule.scenario.recreate(); rule.waitForIdle()
                k.open("home_column_biaxial")
                k.waitVisible(k.L("Design Column Now"), 30000)
                k.toTop(); k.shot("column-chips-ar"); k.dump("column-chips-ar")
                // The four ECP combinations and the row's own label, in the Arabic the page prints.
                k.expect("chips-ar", "تركيب الأحمال", "(1.4D+1.6L / 1.2D+1.6L)", "ميت + حي + رياح", "ميت + حي + زلزال")
                // The frame is the whole point of the case, so its absence fails here instead of being noticed later.
                assertTrue("column-chips-ar.png was not written", File(k.out, "column-chips-ar.png").length() > 0)
            } finally {
                rule.runOnUiThread { AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList()) }
                rule.activityRule.scenario.recreate(); rule.waitForIdle()
            }
        }
        k.finish()
    }
}
