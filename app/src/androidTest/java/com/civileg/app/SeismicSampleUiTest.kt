package com.civileg.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

/** Real seismic page: owner cases A-F with frames after every Analyze and chip tap, text dumps and PDFs. */
class SeismicSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "seismic") }

    private fun analyze(case: String) {
        k.tapClickable(k.L("Analyze Base Shear"))
        k.waitVisible(k.L("Seismic Analysis Results") or hasTestTag("seismic_calc_errors"), 30000)
        k.toTop()
    }
    private fun building(floors: String, height: String, w: String, i: String?, r: String?) {
        k.setField("Number of Floors", floors); k.setField("Avg Floor Height (m)", height); k.setField("Total Seismic Weight (kN)", w)
        if (i != null) k.setField("Importance Factor (I)", i)
        if (r != null) k.setField("Response Mod. (R)", r)
    }
    private fun ecp(zone: String, soil: String, ct: String) {
        k.tapClickable(hasText("ECP 201 - Egyptian Code"))
        k.pick("Seismic Zone", zone); k.pick("Soil Category", soil); k.pick("Ct (structural system, ECP 201)", ct)
    }
    private fun views(case: String) {
        for ((i, v) in listOf("All", "Elevation", "Spectrum", "Forces").withIndex().sortedBy { if (it.index == 0) 9 else it.index }) {
            k.step("$case-view-$v") {
                k.scrollTo(hasTestTag("seismic_view_mode_$i")); rule.onNodeWithTag("seismic_view_mode_$i").performScrollTo().performClick()
                rule.waitForIdle(); android.os.SystemClock.sleep(700)
                rule.onNodeWithTag("seismic_view_mode_$i").assertIsSelected()
                rule.onNodeWithTag("seismic_drawing_mode_$i").assertExists()
                k.shot("$case-view-$v"); k.dump("$case-view-$v")
            }
        }
        runCatching { k.scrollTo(hasTestTag("seismic_view_mode_0")); rule.onNodeWithTag("seismic_view_mode_0").performScrollTo().performClick(); rule.waitForIdle() }
    }
    private fun results(case: String) {
        k.shot("$case-results"); k.dump("$case-results")
        runCatching { k.scrollTo(k.L("Seismic Analysis Results")); rule.waitForIdle(); k.shot("$case-results-card") }
    }

    @Test fun seismicCases() {
        k.open("home_seismic")
        k.step("A-ecp-zone3") {
            ecp("Zone 3", "Class C", "0.075"); building("5", "3.0", "5000", "1.0", "5.0"); k.shot("A-inputs")
            analyze("A"); results("A"); k.expect("A", "Base Shear (V)", "Fund. Period (T)", "Vertical Force Distribution", "TOTAL")
            k.expectAbsent("A", "seismic_calc_errors"); val a = k.lastDump
            views("A"); k.export("A-ecp", k.L("PDF Report")); k.export("A-ecp-dxf", hasText("DXF"), ext = "dxf", waitMs = 30000)
            java.io.File(k.out, "A-values.txt").writeText(a)
        }
        k.step("B-ecp-zone5B") {
            val a = k.lastDump
            ecp("Zone 5B", "Class D", "0.050"); building("8", "3.0", "5000", "1.0", "5.0"); analyze("B"); results("B"); views("B")
            k.export("B-ecp", k.L("PDF Report"))
            if (a == k.lastDump) k.failures += "EXPECT B: results text identical to case A"
        }
        k.step("C-ecp-golden") {
            ecp("Zone 2", "Class D", "0.075"); building("8", "4.0", "28768", "1.0", "5.0"); analyze("C"); results("C")
            k.expect("C", "96") // V about 962 kN (hand 960.85); exact figures are in C-results.txt
        }
        k.step("D-sbc") {
            k.tapClickable(hasText("SBC 301 - Saudi Code"))
            k.setField("Ss (g)", "1.0"); k.setField("S1 (g)", "0.4"); k.setField("TL (s)", "6")
            k.pick("Site class (SBC 301 Ch. 20)", "D"); k.pick("Risk category (Table 1-3)", "II  (Ie = 1.00)")
            k.pick("Seismic force-resisting system (Table 12-1)", "B4  ")
            building("18", "3.0", "50000", null, null); analyze("D"); results("D")
            k.expect("D", "Table 12-1 row B4: height limit 50.0 m in SDC D", "exceeds it"); k.expectAbsent("D", "PASS"); views("D"); k.export("D-sbc", k.L("PDF Report")); k.export("D-sbc-dxf", hasText("DXF"), ext = "dxf", waitMs = 30000)
        }
        k.step("D2-sbc-15floors") { building("15", "3.0", "50000", null, null); analyze("D2"); results("D2"); k.expect("D2", "Table 12-1 row B4: height limit 50.0 m in SDC D", "غير مقيَّم"); k.expectAbsent("D2", "exceeds it") }
        k.step("D3-sbc-C6") {
            building("18", "3.0", "50000", null, null)
            k.pick("Seismic force-resisting system (Table 12-1)", "C6  "); analyze("D3"); results("D3"); k.expect("D3", "NOT PERMITTED")
        }
        k.step("E-ecp-floors0") {
            k.tapClickable(hasText("ECP 201 - Egyptian Code"))
            // the page may never go idle once floors=0 raises its error state: tolerate idle timeouts, poll without idling
            runCatching { building("0", "3.0", "5000", "1.0", "5.0") }
            k.tapClickable(k.L("Analyze Base Shear"))
            k.waitVisible(hasTestTag("seismic_calc_errors"), 20000)
            runCatching { k.shot("E-floors0") }; runCatching { k.dump("E-floors0") }
        }
        k.step("F-asce-disabled") {
            k.toTop(); k.scrollTo(hasText("ASCE 7-16 / ACI 318"))
            val disabled = rule.onAllNodes(hasText("ASCE 7-16 / ACI 318"))[0].fetchSemanticsNode().config.contains(androidx.compose.ui.semantics.SemanticsProperties.Disabled)
            if (!disabled) throw AssertionError("ASCE 7-16 / ACI 318 chip is enabled")
            runCatching { k.shot("F-asce-disabled") }
        }
        k.finish()
    }
}
