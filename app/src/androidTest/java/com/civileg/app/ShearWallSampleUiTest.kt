package com.civileg.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

/** Real shear wall page: owner case list A-F, per-case frames, text dumps and exports. Failures are collected and asserted together. */
class ShearWallSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "shearwall") }

    private fun chip(text: String) = k.tapClickable(hasText(text))
    private fun design() {
        k.tapClickable(k.R_("sw_design_button"))
        k.waitVisible(k.R_("sw_flexural_design") or hasText("FAIL", substring = true), 20000)
        // The page keeps the old result with a stale banner while recalculating; wait for the fresh one.
        rule.waitUntil(20000) { !k.exists(hasText("Inputs changed since this result", substring = true)) }
        k.toTop()
    }
    private fun base(code: String, special: Boolean = true) {
        chip(code)
        if (special) chip("SPECIAL")
        val fc = if (code == "ECP") "f'cu (MPa)" else "f'c cylinder (MPa)"
        k.setField("Wall Length (mm)", "4000"); k.setField("Wall Thk (mm)", "300")
        k.setField("Story Height (m)", "3.0"); k.setField("No. of Stories", "10")
        k.setField("Axial Pu (kN)", "5000"); k.setField("Shear Vu (kN)", "800"); k.setField("Moment Mu (kN.m)", "3000")
        k.setField(fc, "30"); k.setField("fy (MPa)", "400"); k.setField("fyv (MPa)", "250"); k.setField("Cover (mm)", "25")
        if (code == "ECP") k.setField("d for shear (mm) - optional", "3200")
    }
    private fun case(name: String, block: () -> Unit) = k.step(name, block)

    @Test fun shearWallCases() {
        k.open("home_shear_wall")
        case("A-ecp-base") {
            base("ECP"); k.shot("A-inputs"); design(); k.shot("A-result")
            k.dump("A-result"); k.expect("A", "1.0417", "10@200", "1.1044", "NOT ASSESSED")
            k.expect("A sections", "Flexural Design", "Shear Design", "Boundary", "Wall Drawing", "Quantities")
            k.export("A-ecp", k.R_("sw_export_pdf"))
            k.export("A-ecp-dxf", hasText("DXF"), ext = "dxf", waitMs = 30000)
        }
        case("B-stale") {
            k.setField("Shear Vu (kN)", "900"); k.shot("B-stale-banner")
            k.dump("B-stale"); k.expect("B", "Inputs changed since this result")
            k.tapClickable(k.R_("sw_export_pdf")); rule.waitForIdle(); k.shot("B-export-blocked")
            k.dump("B-export-blocked"); k.expect("B export", "recalculate (drawing shows the last calculation)")
            design(); k.shot("B-recalculated"); k.dump("B-recalculated"); k.expect("B recalc", "1.1719")
            k.export("B-ecp-vu900", k.R_("sw_export_pdf"))
            k.export("B-ecp-vu900-dxf", hasText("DXF"), ext = "dxf", waitMs = 30000)
        }
        case("A2-vu1500") { k.setField("Shear Vu (kN)", "1500"); design(); k.shot("Vu1500"); k.dump("Vu1500"); k.expect("Vu1500", "1.9923") }
        case("C-vu2000") { k.setField("Shear Vu (kN)", "2000"); design(); k.shot("C-fail"); k.dump("C-fail"); k.expect("C", "FAIL", "2.6042", "2.4597") }
        case("D-pu1000") { k.setField("Shear Vu (kN)", "800"); k.setField("Axial Pu (kN)", "1000"); design(); k.shot("D-pu1000"); k.dump("D-pu1000"); k.expect("D", "1.1155") }
        case("E-fcu40") { k.setField("Axial Pu (kN)", "5000"); k.setField("f'cu (MPa)", "40"); design(); k.shot("E-fcu40"); k.dump("E-fcu40"); k.expect("E", "2.840") }
        case("F-sbc") {
            base("SBC"); design(); k.shot("F-sbc-sigma"); k.dump("F-sbc-sigma"); k.expect("F sbc", "7.92", "REQUIRED")
            k.export("F-sbc", k.R_("sw_export_pdf"))
            k.setField("Moment Mu (kN.m)", "500"); k.setField("Axial Pu (kN)", "1000"); design(); k.shot("F-sbc-not-required")
            k.dump("F-sbc-not-required"); k.expect("F sbc2", "1.46")
        }
        case("F-aci") {
            base("ACI"); design(); k.shot("F-aci-sigma"); k.dump("F-aci-sigma"); k.expect("F aci", "ACI 318-14 evaluated from SBC 304-CR-18 text", "REQUIRED")
            k.export("F-aci", k.R_("sw_export_pdf"))
            k.setField("Moment Mu (kN.m)", "500"); k.setField("Axial Pu (kN)", "1000"); design(); k.shot("F-aci-not-required"); k.dump("F-aci-not-required")
        }
        k.finish()
    }
}
