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
            k.dump("A-result")
            k.expect("A", "INCOMPLETE: not all checks could be run", "40Φ10 @ 200 mm (layout only, not a capacity result)",
                "1.042", "1.104", "10Φ10 @ 200 mm", "12Φ16", "128 mm", "2413 mm²", "2400 mm²")
            k.expect("A notes", "Vertical: 40Φ10 @ 200 mm c/c (As = 3142 mm², req = 3000 mm²)",
                "Horizontal: 10Φ10 @ 200 mm c/c (As = 785 mm², req = 750 mm²)",
                "Boundary element: Special Confined Boundary Element", "  BE rebar: 12Φ16 @ 128 mm")
            k.expectAbsent("A", "PASS")
            k.export("A-ecp", k.R_("sw_export_pdf"))
            k.export("A-ecp-dxf", hasText("DXF"), ext = "dxf", waitMs = 30000)
        }
        case("B-stale") {
            k.setField("Shear Vu (kN)", "900"); k.shot("B-stale-banner")
            k.dump("B-stale"); k.expect("B", "Inputs changed since this result")
            k.tapClickable(k.R_("sw_export_pdf")); rule.waitForIdle(); k.shot("B-export-blocked")
            k.dump("B-export-blocked"); k.expect("B export", "recalculate (drawing shows the last calculation)")
            design(); k.shot("B-recalculated"); k.dump("B-recalculated"); k.expect("B recalc", "1.172", "1.355", "10Φ12 @ 200 mm")
            k.export("B-ecp-vu900", k.R_("sw_export_pdf"))
            k.export("B-ecp-vu900-dxf", hasText("DXF"), ext = "dxf", waitMs = 30000)
        }
        case("A2-vu1500") { k.setField("Shear Vu (kN)", "1500"); design(); k.shot("Vu1500"); k.dump("Vu1500"); k.expect("Vu1500", "1.953", "1.992", "10Φ16 @ 200 mm", "Horizontal: 10Φ16 @ 200 mm c/c (As = 2011 mm², req = 1957 mm²)") }
        case("C-vu2000") { k.setField("Shear Vu (kN)", "2000"); design(); k.shot("C-fail"); k.dump("C-fail"); k.expect("C", "FAIL: a check failed", "2.604", "2.460", "10Φ10 @ 200 mm") }
        case("D-pu1000") { k.setField("Shear Vu (kN)", "800"); k.setField("Axial Pu (kN)", "1000"); design(); k.shot("D-pu1000"); k.dump("D-pu1000"); k.expect("D", "1.042", "1.116", "10Φ14 @ 200 mm", "Horizontal: 10Φ14 @ 200 mm c/c (As = 1539 mm², req = 1438 mm²)", "Pu < 0.05 fcu Ac: concrete term neglected, 6-8-3-5 c") }
        case("E-fcu40") { k.setField("Axial Pu (kN)", "5000"); k.setField("f'cu (MPa)", "40"); design(); k.shot("E-fcu40"); k.dump("E-fcu40"); k.expect("E", "1.042", "1.187", "10Φ10 @ 200 mm") }
        case("F-sbc") {
            base("SBC"); design(); k.shot("F-sbc-sigma"); k.dump("F-sbc-sigma")
            k.expect("F sbc", "INCOMPLETE",
                "Vertical: 39Φ10 @ 103 mm c/c (As = 3063 mm², req = 0 mm²)",
                "Vc = 1037.5 kN, Vs = 536.2 kN, φVn = 1180.2 kN (Vu = 800.0 kN)",
                "Wall shear, SBC 304-CR-18 18.10.4: d = 0.8 lw = 3200 mm, Vn = 1883.6 kN (cap 4338.0 kN), phi*Vn(0.75) = 1412.7 kN vs Vu = 800.0 kN. Entered strength used as f'c, lambda = 1.",
                "Horizontal: 10Φ10 @ 205 mm c/c (As = 766 mm², req = 750 mm²)",
                "Special boundary element required by 18.10.6.3 (extreme fibre stress 7.9 MPa > 0.2 f'c = 6.0 MPa, gross section); detailing 18.10.6.4 not implemented")
            k.export("F-sbc", k.R_("sw_export_pdf"))
            k.setField("Moment Mu (kN.m)", "500"); k.setField("Axial Pu (kN)", "1000"); design(); k.shot("F-sbc-not-required")
            k.dump("F-sbc-not-required")
            k.expect("F sbc2", "Vc = 847.1 kN", "φVn = 1037.5 kN",
                "Special boundary element not required by 18.10.6.3 (1.5 MPa <= 0.2 f'c = 6.0 MPa); end detailing 18.10.6.5 not assessed")
        }
        case("F-aci") {
            base("ACI"); design(); k.shot("F-aci-sigma"); k.dump("F-aci-sigma")
            k.expect("F aci", "ACI 318-14 evaluated from SBC 304-CR-18 text", "INCOMPLETE",
                "Vertical: 39Φ10 @ 103 mm c/c (As = 3063 mm², req = 0 mm²)",
                "Horizontal: 10Φ10 @ 205 mm c/c (As = 766 mm², req = 750 mm²)")
            k.export("F-aci", k.R_("sw_export_pdf"))
            k.setField("Moment Mu (kN.m)", "500"); k.setField("Axial Pu (kN)", "1000"); design(); k.shot("F-aci-not-required"); k.dump("F-aci-not-required")
        }
        k.finish()
    }
}
