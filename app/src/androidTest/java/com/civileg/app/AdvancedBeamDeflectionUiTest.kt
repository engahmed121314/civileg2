package com.civileg.app

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The deflection the Advanced Design beam page presents, for a beam that must fail it and one that must pass it.
 *
 * Codes exercised: ECP, SBC and ACI, each through the page's own code chip and its Calculate button, rectangular
 * simply supported beam (the page's default kind). Nothing here calls an engine: the numbers are read off the
 * Deflection card the user sees, so it is the presented result that is asserted.
 *
 * The distributed load in kN/m is the same number in N/mm, so the deflection formulas take it unchanged. A page that
 * divides it by 1000 shows a deflection a thousand times too small, and no beam can fail. The expectations are hand
 * numbers: the uncracked deflection 5 w L^4 / (384 Ec Ig) is a floor under the real immediate deflection (Ie never
 * exceeds Ig), and the long-term value the card prints is at least that floor times the long-term multiplier
 * (ECP 3.0, SBC 3.5, ACI 3.0, as the engines apply them). Ec is the engines' own input: ECP 4400 sqrt(fcu) = 24099.79,
 * SBC and ACI 4700 sqrt(0.8 fcu) = 23025.20 (the cylinder conversion the engines use; this test does not check it).
 * The floors are worked on the entered service load D + L.
 *
 *  OVER-LIMIT  300 x 700, fcu 30, span 9.0 m, D 20 + L 15 = 35 kN/m, Ig = 8.575e9 mm4.
 *     ECP floor 43.406 mm against L/250 = 36.0.  SBC floor 53.004 mm against L/240 = 37.5.
 *     ACI floor 45.432 mm against L/240 = 37.5.  Each floor alone is above its limit, so the page must show a
 *     deflection above the limit and the "a check did not pass" banner. Before the units fix the card showed about
 *     0.04 mm.
 *  CONTROL     300 x 700, fcu 30, span 5.0 m, D 10 + L 5 = 15 kN/m.
 *     ECP floor 1.772 mm against 20.0.  SBC floor 2.164 mm against 20.8.  ACI floor 1.855 mm against 20.8.
 *     The card must show a deflection on the right scale (at or above the floor) and under the limit. The control
 *     asserts the two numbers; it does not assert the banner, because the banner also reads flexure, shear and crack
 *     width, which this test does not hand-check.
 */
class AdvancedBeamDeflectionUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "advanced-beam-deflection") }

    private fun stripBidi(s: String): String =
        s.filterNot { it.code in 0x200E..0x200F || it.code in 0x202A..0x202E || it.code in 0x2066..0x2069 }

    /** The text equals one of the two language forms after bidi control characters are stripped. */
    private fun either(en: String, ar: String): SemanticsMatcher =
        SemanticsMatcher("text is '$en' or '$ar'") { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any {
                val t = stripBidi(it.text).trim()
                t == en || t == ar
            } == true
        }

    private fun field(en: String, ar: String): SemanticsMatcher {
        val label = either(en, ar)
        return (label and hasSetTextAction()) or (hasSetTextAction() and hasAnyDescendant(label))
    }

    private fun setField(en: String, ar: String, value: String) {
        val m = field(en, ar)
        k.scrollTo(m)
        rule.onAllNodes(m)[0].performTextReplacement(value)
        rule.waitForIdle()
    }

    private fun chooseCode(code: String) {
        val m = hasText(code) and hasClickAction()
        k.scrollTo(m)
        rule.onAllNodes(m)[0].performClick()
        rule.waitForIdle()
    }

    /** Arabic-Indic digits and separators read as the Latin number the card shows. */
    private fun number(text: String): Double {
        val sb = StringBuilder()
        for (c in text) {
            when {
                c in '\u0660'..'\u0669' -> sb.append('0' + (c - '\u0660'))
                c in '\u06F0'..'\u06F9' -> sb.append('0' + (c - '\u06F0'))
                c == '\u066B' || c == ',' -> sb.append('.')
                c.isDigit() || c == '.' || c == '-' -> sb.append(c)
            }
        }
        return sb.toString().toDouble()
    }

    private val deflectionTitle = either("Deflection", "الترخيم")
    private val failBanner = either("A check did not pass", "أحد الفحوص لم يجتز")

    /** Every text on screen in tree order, unmerged, so a label and the value beside it stay in sequence. */
    private fun texts(): List<String> =
        rule.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes().flatMap { n ->
            n.config.getOrNull(SemanticsProperties.Text)?.map { stripBidi(it.text).trim() } ?: emptyList()
        }

    /** The value printed on the row after the first [label] that follows the Deflection card's title. */
    private fun deflectionRow(en: String, ar: String): String {
        k.scrollTo(deflectionTitle)
        val all = texts()
        val title = all.indexOfFirst { it == "Deflection" || it == "الترخيم" }
        assertTrue("the Deflection card is not on the page after Calculate", title >= 0)
        val at = (title + 1 until all.size).firstOrNull { all[it] == en || all[it] == ar }
        assertTrue("no '$en' row after the Deflection card title", at != null)
        return all[at!! + 1]
    }

    private fun designOnPage(case: String, code: String, fy: String, span: String, dead: String, live: String): Pair<Double, Double> {
        k.write("$case-record.txt", "case=$case code=$code fy=$fy span_m=$span dead_kN_m=$dead live_kN_m=$live width_mm=300 depth_mm=700 fcu=30\nstage=inputs set, Calculate about to be pressed\n")
        chooseCode(code)
        setField("Span (m)", "البحر (m)", span)
        setField("Width (mm)", "العرض (mm)", "300")
        setField("Depth (mm)", "العمق (mm)", "700")
        setField("fy (MPa)", "fy (MPa)", fy)
        setField("Dead (kN/m)", "الحمل الميت (kN/m)", dead)
        setField("Live (kN/m)", "الحمل الحي (kN/m)", live)
        val calc = either("Calculate", "احسب")
        k.tapClickable(calc)
        rule.waitForIdle()
        val calculated = number(deflectionRow("Calculated", "المحسوب"))
        val allowable = number(deflectionRow("Allowable", "المسموح"))
        // The frame of the Deflection card as rendered, taken before any assertion so a failing case still has it.
        k.shotCard("$case-deflection-card", deflectionTitle)
        k.write("$case-record.txt", "case=$case code=$code fy=$fy span_m=$span dead_kN_m=$dead live_kN_m=$live width_mm=300 depth_mm=700 fcu=30\n" +
            "stage=values read off the Deflection card\ncard_calculated_mm=$calculated\ncard_allowable_mm=$allowable\n")
        return calculated to allowable
    }

    private fun overLimit(code: String, fy: String, floor: Double, allowed: Double) {
        val case = code.lowercase() + "-over"
        val (calculated, allowable) = designOnPage(case, code, fy, "9.0", "20", "15")
        val bannerShown = runCatching { k.scrollTo(failBanner) }.isSuccess && k.exists(failBanner)
        k.write("$case-record.txt", "case=$case code=$code fy=$fy span_m=9.0 dead_kN_m=20 live_kN_m=15 width_mm=300 depth_mm=700 fcu=30\n" +
            "stage=all four reads done, assertions follow\ncard_calculated_mm=$calculated\ncard_allowable_mm=$allowable\n" +
            "hand_floor_mm=$floor\nexpected_allowable_mm=$allowed\n" +
            "allowable_matches=${Math.abs(allowed - allowable) <= 0.05}\nat_or_above_floor=${calculated >= floor - 0.05}\n" +
            "above_limit=${calculated > allowable}\nfail_banner_shown=$bannerShown\n")
        assertEquals("$code allowable deflection shown on the card", allowed, allowable, 0.05)
        assertTrue(
            "$code over-limit beam: the card shows $calculated mm, below the hand floor $floor mm for the uncracked " +
                "section. A deflection a thousand times too small is the unit defect.",
            calculated >= floor - 0.05
        )
        assertTrue("$code over-limit beam: $calculated mm is not above the $allowed mm limit", calculated > allowable)
        assertTrue("$code over-limit beam: the banner does not say a check did not pass", bannerShown)
    }

    private fun control(code: String, fy: String, floor: Double, allowed: Double) {
        val case = code.lowercase() + "-control"
        val (calculated, allowable) = designOnPage(case, code, fy, "5.0", "10", "5")
        k.write("$case-record.txt", "case=$case code=$code fy=$fy span_m=5.0 dead_kN_m=10 live_kN_m=5 width_mm=300 depth_mm=700 fcu=30\n" +
            "stage=all reads done, assertions follow\ncard_calculated_mm=$calculated\ncard_allowable_mm=$allowable\n" +
            "hand_floor_mm=$floor\nexpected_allowable_mm=$allowed\n" +
            "allowable_matches=${Math.abs(allowed - allowable) <= 0.05}\nat_or_above_floor=${calculated >= floor - 0.05}\n" +
            "under_limit=${calculated < allowable}\n")
        assertEquals("$code allowable deflection shown on the card", allowed, allowable, 0.05)
        assertTrue(
            "$code control beam: the card shows $calculated mm, below the hand floor $floor mm for the uncracked section",
            calculated >= floor - 0.05
        )
        assertTrue("$code control beam: $calculated mm is not under the $allowed mm limit", calculated < allowable)
    }

    @Test fun overLimitBeamIsShownOverTheLimitUnderEachCode() {
        k.open("home_advanced_design")
        k.step("ecp-over") { overLimit("ECP", "400", 43.406, 36.0) }
        k.step("sbc-over") { overLimit("SBC", "420", 53.004, 37.5) }
        k.step("aci-over") { overLimit("ACI", "420", 45.432, 37.5) }
        k.finish()
    }

    @Test fun controlBeamIsShownOnTheRightScaleAndUnderTheLimitUnderEachCode() {
        k.open("home_advanced_design")
        k.step("ecp-control") { control("ECP", "400", 1.772, 20.0) }
        k.step("sbc-control") { control("SBC", "420", 2.164, 20.8) }
        k.step("aci-control") { control("ACI", "420", 1.855, 20.8) }
        k.finish()
    }
}
