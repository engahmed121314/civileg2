package com.civileg.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

/** Real wall opening page: owner cases C1-C7 with a frame after every Calculate, text dumps and PDFs for C1, C3, C5. */
class WallOpeningSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "wallopening") }
    private val confirmText = "I confirm the load above is the factored"

    private fun inputs(code: String, h: String, t: String, w: String, oh: String, off: String, len: String, fc: String, fy: String, load: String, confirm: Boolean) {
        k.tapClickable(k.L(code))
        k.setField("Wall Height (mm)", h); k.setField("Wall Thickness (mm)", t); k.setField("Wall Length (mm)", len)
        k.setField("Opening Offset from Base (mm)", off); k.setField("Opening Width (mm)", w); k.setField("Opening Height (mm)", oh)
        k.setField(if (code == "Egyptian Code") "f'cu (MPa)" else "f'c (cylinder) (MPa)", fc); k.setField("fy (MPa)", fy)
        k.setField("Factored Load Above Opening incl. Self-weight (kN/m)", load)
        k.setChecked(k.L(confirmText, substring = true), confirm)
    }
    private fun calculate(case: String) {
        k.tapClickable(k.L("Calculate"))
        k.waitVisible(k.L("Results"), 20000)
        k.toTop(); k.shot("$case-result"); k.dump("$case-result")
    }

    @Test fun wallOpeningCases() {
        k.open("home_wall_opening")
        k.step("C1-ecp") {
            inputs("Egyptian Code", "3000", "200", "1000", "1200", "900", "4000", "25", "360", "50", true); k.shot("C1-inputs"); calculate("C1")
            k.expect("C1", "L/d = 1.22  (h = 900 mm, d = 861 mm)", "0.10 / 3.73 MPa", "2T12  (226 / 38 mm²)", "T8 x 2 @ 200 mm", "T10 @ 195 mm", "T8 @ 150 mm", "1050", "6.89")
            k.export("C1-ecp", k.L("Export PDF Report"))
        }
        k.step("C2-change-pair") {
            k.setField("Opening Height (mm)", "1400"); k.shot("C2-stale"); k.dump("C2-stale")
            calculate("C2"); k.expect("C2", "NOT ASSESSED: this case cannot be verified here", "L/d = 1.59  (h = 700 mm, d = 661 mm)", "T10 @ 195 mm", "T8 @ 150 mm")
            k.expectAbsent("C2", "Lintel (Header) Reinforcement", "Lintel Stirrups", "2T12")
            k.setField("Opening Height (mm)", "1200"); calculate("C2-restored"); k.expect("C2 restored", "2T12")
        }
        k.step("C3-aci") {
            inputs("American Code", "4000", "200", "4000", "1500", "1600", "6000", "25", "400", "80", true); calculate("C3")
            k.expect("C3", "d = 859 mm", "4859", "236.10", "4T16", "T8 x 2 @ 425 mm", "T10 @ 260 mm", "T8 @ 100 mm"); k.export("C3-aci", k.L("Export PDF Report"))
        }
        k.step("C4-aci-deep") {
            inputs("American Code", "3000", "200", "1000", "1200", "900", "4000", "25", "400", "50", true); calculate("C4")
            k.expect("C4", "NOT ASSESSED:", "536", "1.16")
        }
        k.step("C5-sbc") {
            inputs("Saudi Code", "4000", "200", "4000", "1500", "1600", "6000", "25", "400", "80", true); calculate("C5")
            k.expect("C5", "4T16", "22.5.5.1", "143.3", "168.4"); k.export("C5-sbc", k.L("Export PDF Report"))
        }
        k.step("C6-ecp-fail") {
            inputs("Egyptian Code", "3000", "200", "1000", "2940", "50", "4000", "25", "360", "50", true); calculate("C6"); k.expect("C6", "UNSAFE (FAIL):")
        }
        k.step("C7-unconfirmed") {
            inputs("Egyptian Code", "3000", "200", "1000", "1200", "900", "4000", "25", "360", "50", false); calculate("C7"); k.expect("C7", "NOT ASSESSED:")
        }
        k.finish()
    }
}
