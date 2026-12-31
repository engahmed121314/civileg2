package com.civileg.app

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.os.LocaleListCompat
import org.junit.Assert.assertTrue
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

    private fun design(
        case: String,
        cardAnchor: SemanticsMatcher = k.R_("column_applied_pu"),
        boqAnchor: SemanticsMatcher? = k.R_("column_boq_title")
    ) {
        // Waiting on "PDF Report" is satisfied by the previous case's screen; wait for the
        // screen itself to move so the dump cannot read a pre-design state (same pattern as FlatSlab).
        val before = k.screenTexts()
        k.tapClickable(k.L("Design Column Now"))
        k.waitTextChanged(before)
        k.toTop(); k.shot("$case-viewall"); k.dump("$case-result")
        // The card the frame anchors on is the caller's, because not every case designs a column: the refusal case
        // exists to pin a page that prints "No layout fits", and it has no results card and no bill of quantities to
        // photograph. It used to call this and shot both, so the frame it wrote was a note saying the anchor was not
        // laid out - evidence for a card the page never had.
        k.shotCard("$case-results", cardAnchor)
        if (boqAnchor != null) k.shotCard("$case-boq", boqAnchor)
    }

    @Test fun columnOwnerCases() {
        k.open("home_column_biaxial")
        k.step("1-ecp-default") {
            k.tapClickable(k.L("Egyptian Code (ECP)"))
            // An ECP column is not designed until both slenderness choices are made: the page refuses and prints which
            // one is missing, so without these two taps every expectation below reads as missing text.
            // Braced, not Unbraced: an unbraced column takes the second-order moment and asks 2678 mm2 of a 300 x 300,
            // past the 2513 mm2 its perimeter can carry, so the page stops with "no layout fits" and prints no result.
            // Braced is the state this case's own arithmetic (1260 mm2) was written for, and the unbraced state is
            // pinned by columnUnbracedReportsNoLayoutFits below. hasText is exact, so the braced label cannot also
            // match the unbraced chip whose text contains it.
            // RN, not L: the case draws in Arabic (the dump for this page is Arabic), so an English literal matches
            // nothing and the tap does nothing - which is exactly how the first cut of this fix read as a page that
            // still refused. RN reads the resource in the language the page was composed with.
            k.tapClickable(k.RN("column_bracing_braced")); k.tapClickable(k.RN("column_end_fixed_fixed"))
            k.setField("Width (b) mm", "300"); k.setField("Depth (t) mm", "300")
            k.setField("Clear Height Between Beam Faces (m)", "3.0"); k.setField("Dead Load D (kN)", "350"); k.setField("Live Load L (kN)", "350")
            design("1")
            k.expect("1", "Eq 4-12-a", "required As = 1260 mm2")
            k.export("1-ecp-default", k.L("PDF Report"))
            // Diagnostic only, no assertion: the export is what is being measured, so the screen immediately after
            // the tap says which way it went - a "PDF Error" line means the writer threw, an unchanged page means
            // the export never started.
            k.dump("1-after-export")
        }
        k.step("2-ecp-axial-governs") {
            k.setField("Dead Load D (kN)", "400"); k.setField("Live Load L (kN)", "400"); design("2")
            k.expect("2", "Eq 4-12-a", "required As = 1890 mm2")
            k.expectAbsent("2", "needs As = 1049 mm2", "required As = 1260 mm2")
            k.export("2-ecp-axial-governs", k.L("PDF Report"))
        }
        k.step("3-ecp-fail") {
            k.setField("Width (b) mm", "250"); k.setField("Depth (t) mm", "250")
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
            k.setField("Width (b) mm", "300"); k.setField("Depth (t) mm", "300")
            k.setField("Dead Load D (kN)", "350"); k.setField("Live Load L (kN)", "350"); design("4")
            k.expect("4", "required As = 1260 mm2")
            k.expectAbsent("4", "required As = 1890 mm2", "needs As = 4859 mm2")
        }
        k.step("5-live-load-required") {
            k.setField("Width (b) mm", "300"); k.setField("Depth (t) mm", "300")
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
            design("6")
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
     * The same 300 x 300 and the same loads, with the frame unbraced instead of braced.
     *
     * An unbraced column takes the second-order moment, so the steel it needs (2678 mm2) is past the 2513 mm2 an
     * eight-bar perimeter at 70 mm clear spacing can carry. The page must say so with both numbers instead of
     * printing a result or failing silently, and this is the state a case that only ever visited the braced column
     * could not see.
     */
    @Test fun columnUnbracedReportsNoLayoutFits() {
        k.open("home_column_biaxial")
        k.step("unbraced-no-fit") {
            k.tapClickable(k.L("Egyptian Code (ECP)"))
            k.tapClickable(k.RN("column_bracing_unbraced")); k.tapClickable(k.RN("column_end_fixed_fixed"))
            k.setField("Width (b) mm", "300"); k.setField("Depth (t) mm", "300")
            k.setField("Clear Height Between Beam Faces (m)", "3.0")
            k.setField("Dead Load D (kN)", "350"); k.setField("Live Load L (kN)", "350")
            // The refusal card, anchored on the sentence it prints: this case photographs a page that refuses, and
            // there is no results card or bill of quantities on it. Substring, because the page prints the sentence
            // with the section's own number after it.
            design("unbraced", cardAnchor = k.L("No layout fits", substring = true), boqAnchor = null)
            // The sentence, with the number the section can actually carry: 2513 is the most steel that fits, and a
            // page that prints "increase the section" without it leaves the reader unable to tell a tight section
            // from a wrong engine.
            //
            // The requirement figure is deliberately not pinned here any more. It read "below As required = 2678 mm2"
            // until the steel centroid in the P-M diagram moved from a flat 50 mm to the 60 the cover gives, which
            // lowers the capacity and raises the requirement - and 2678 could not be re-derived from this sample's own
            // inputs, because this case runs the unbraced slenderness path rather than the single-section sizing the
            // other column pins were derived through. A figure that no one can reproduce from the comment is exactly
            // what this file was pinned with before, so it comes out rather than being replaced by another guess. What
            // the page must still say is asserted above and below.
            k.expect(
                "unbraced",
                "No layout fits",
                "the most steel that can be placed is 8 dia 20 = 2513 mm2",
                "increase the section"
            )
            k.expectAbsent("unbraced", "Eq 4-12-a")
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
    /**
     * The M1/M2 field, and the braced limit the criterion gives when it is filled.
     *
     * SBC 304 and ACI 318 6.2.5 give a column braced against sidesway 34 + 12(M1/M2), capped at 40, and 22 to one that
     * is not. The page had no end-moment input, so every non-ECP column was checked against 22 - the criterion's own
     * value at M1/M2 = -1, its conservative end - and a double-curvature column could never be credited with the limit
     * the clause gives it. The field is what closes that, and this case is the frame that shows it: the field with a
     * ratio in it, and the note the engine prints for that ratio.
     *
     * A case of its own rather than a line inside columnOwnerCases, and the reason is not tidiness: that case designs an
     * ECP column, and the field is not in the tree at all on ECP (`!ecpSlenderness && bracing == "BRACED"`). It cannot
     * be set there without switching that case's code, which would change every figure it asserts. So this one run is
     * the price of photographing the field, and it is one run.
     *
     * 0.0 rather than -1.0: -1 forms 22, which is what the page printed before the patch, so a frame of 22 would prove
     * nothing. 0 forms 34.0, which cannot appear on a tree without the field.
     */
    @Test fun columnBracedEndMomentRatio() {
        k.step("end-moment-ratio") {
            k.open("home_column_biaxial")
            k.waitVisible(k.L("Design Column Now"), 30000)
            // SBC, not ECP: the field exists only on the non-ECP side, and only for a braced column.
            k.tapClickable(k.RN("code_saudi"))
            k.tapClickable(k.RN("column_bracing_braced"))
            k.setField("Width (b) mm", "300"); k.setField("Depth (t) mm", "300")
            k.setField("Clear Height Between Beam Faces (m)", "3.0")
            k.setField("Dead Load D (kN)", "350"); k.setField("Live Load L (kN)", "350")
            // The field carries its hint as its label and has no test tag, so the hint is the only handle. Resolved in
            // the language the page is composed in, for the same reason the chip taps above use RN.
            k.setField(arabicText(R.string.column_end_moment_ratio_hint), "0.0")
            k.tapClickable(k.L("Design Column Now"))
            // Wait for the line the recompute prints, not for the spinner. waitGone(calculating) returns the moment the
            // spinner clears and the results land after that, so the dump that followed could still carry the previous
            // design's note - in this run it carried "Slenderness limit applied: 22 ... M1/M2 has not been entered"
            // while the recompute a moment later printed 34.0 seven times down the page. Any wait keyed on the spinner
            // loses that race however long the timeout is, so this one is keyed on the line itself: it is bounded, it
            // scrolls the results into composition while it waits, and if the line never arrives it fails naming the
            // line rather than passing on a stale dump.
            k.waitVisible(k.L("Slenderness limit applied: 34.0", substring = true), 30000)
            // The dump is what fills lastDump, and expect() reads lastDump: expecting before dumping asserted against
            // an empty string, so this case could only fail whatever the page said.
            k.dump("end-moment-ratio-result")
            // The note the engine prints for an entered ratio. Its opening cannot appear on a tree without the field,
            // and 34.0 is not the 22 the page printed before it.
            k.expect("end-moment-ratio", "Slenderness limit applied: 34.0")
            // The frame: the bracing card with the field, its sign and its value in it. The anchor is the card's own
            // title - laid out when the card is, and at the card's top - so the capture shows the card from its first
            // row instead of from the middle of a card whose top is above the window.
            k.shotCard("end-moment-ratio-bracing", k.R_("column_bracing_title"))
            assertTrue(
                "the bracing card frame was not written, so the M1/M2 field is unproved",
                File(k.out, "end-moment-ratio-bracing.png").length() > 0
            )
        }
        k.finish()
    }

    /** A string resource in the language the page is composed in, for a field whose label is its own hint. */
    private fun arabicText(@androidx.annotation.StringRes id: Int): String {
        val config = android.content.res.Configuration(k.context.resources.configuration)
        config.setLocale(java.util.Locale("ar"))
        return k.context.createConfigurationContext(config).getString(id)
    }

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
