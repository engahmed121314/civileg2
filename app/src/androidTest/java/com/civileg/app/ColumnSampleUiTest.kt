package com.civileg.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

/**
 * The Pu field is the service load: the page multiplies it by the combination factor (ECP Dead + Live = 1.5)
 * before design, so the inputs below are the target design loads divided by 1.5 (800 -> 1200, 1200 -> 1800).
 * Column page sample (ECP 203-2025, fcu 25, fy 400, 300 x 300 unless stated, H 3.0 m, no moments):
 *  CASE1 input 700: factored 1050, design Pu = 1050 + 1.4 x 25 x 0.09 x 3.0 = 1059.45 kN, Eq 4-12-a needs As = (1059450 - 787500) / 259.25 = 1049 mm2.
 *  CASE2 input 800: design Pu 1209.45, As = (1209450 - 787500) / 259.25 = 1628 mm2 (the P-M diagram at e_min alone would give 1260).
 *  CASE3 250 x 250, input 1200: design Pu 1806.56, As = 4859 mm2 > the 4% limit (2500 mm2): the page stops with "No valid bar layout ... increase the section" and shows no result or drawing.
 *  CASE4 input change: back to the CASE1 input, the CASE2 steel text must be gone.
 */
class ColumnSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "column") }

    private fun design(case: String) {
        k.tapClickable(k.L("Design Column Now"))
        k.waitVisible(k.L("PDF Report"), 30000)
        k.toTop(); k.shot("$case-viewall"); k.dump("$case-result")
    }

    @Test fun columnOwnerCases() {
        k.open("home_column_biaxial")
        k.step("1-ecp-default") {
            k.tapClickable(k.L("Egyptian Code (ECP)"))
            k.setField("Width (t) mm", "300"); k.setField("Depth (t) mm", "300")
            k.setField("Column Height (m)", "3.0"); k.setField("Axial Load Pu (kN)", "700")
            design("1")
            k.expect("1", "Eq 4-12-a", "1049")
            k.export("1-ecp-default", k.L("PDF Report"))
        }
        k.step("2-ecp-axial-governs") {
            k.setField("Axial Load Pu (kN)", "800"); design("2")
            k.expect("2", "Eq 4-12-a", "1628")
            k.expectAbsent("2", "needs As = 1049 mm2")
            k.export("2-ecp-axial-governs", k.L("PDF Report"))
        }
        k.step("3-ecp-fail") {
            k.setField("Width (t) mm", "250"); k.setField("Depth (t) mm", "250")
            k.setField("Axial Load Pu (kN)", "1200")
            k.tapClickable(k.L("Design Column Now"))
            k.waitVisible(k.L("increase the section", substring = true), 30000)
            k.toTop(); k.shot("3-viewall"); k.dump("3-result")
            // Required steel exceeds the 4% maximum: the page stops with the layout error and draws nothing.
            k.expect("3", "increase the section", "limit: 4 bars of dia 25", "required 4859 mm2 exceeds the maximum steel 2500 mm2")
            k.expectAbsent("3", "Eq 4-12-a")
        }
        k.step("4-input-change") {
            k.setField("Width (t) mm", "300"); k.setField("Depth (t) mm", "300")
            k.setField("Axial Load Pu (kN)", "700"); design("4")
            k.expect("4", "1049")
            k.expectAbsent("4", "needs As = 1628 mm2", "needs As = 4859 mm2")
        }
        k.finish()
    }
}
