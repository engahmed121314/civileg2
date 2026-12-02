package com.civileg.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

/** Real flat slab page: owner cases 1-8, frames after every Design, text dumps and PDFs. Editing a field clears the result, so Design is tapped after each edit. */
class FlatSlabSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "flatslab") }

    private fun design(case: String) {
        k.tapClickable(k.L("Design Flat Slab"))
        rule.waitUntil(30000) { k.exists(k.L("Flat Slab Calculation Steps")) || k.exists(hasText("FAIL", substring = true)) }
        rule.waitForIdle(); k.shot("$case-result-top"); k.dump("$case-result")
    }
    private fun defaults() {
        k.setField("Lx (m)", "6.0"); k.setField("Ly (m)", "7.5"); k.setField("Slab Thk (mm)", "250")
        k.setField("Col Width (mm)", "400"); k.setField("Col Depth (mm)", "400")
        k.setField("fy (MPa)", "400"); k.setField("Live Load (kN/m²)", "3.0"); k.setField("Finish (kN/m²)", "2.0"); k.setField("Cover (mm)", "25")
    }

    @Test fun flatSlabCases() {
        k.open("home_flat_slab")
        k.step("1-ecp-default") {
            k.tapClickable(hasText("ECP 203")); k.tapClickable(hasText("INTERIOR")); defaults(); k.setField("f'cu (MPa)", "30"); k.shot("1-inputs"); design("1")
            k.expect("1", "503.9", "641.6", "846.1", "INCOMPLETE", "3-b"); k.expectAbsent("1", "SAFE")
            k.export("1-ecp-default", k.L("PDF Report"))
        }
        k.step("2-ecp-slab100") { k.setField("Slab Thk (mm)", "100"); design("2"); k.expect("2", "FAIL") }
        k.step("3a-lx7") {
            k.setField("Slab Thk (mm)", "250"); k.setField("Lx (m)", "7.0"); design("3a"); k.expect("3a", "7150", "4360")
        }
        k.step("3b-col500") {
            k.setField("Lx (m)", "6.0"); k.setField("Col Width (mm)", "500"); k.setField("Col Depth (mm)", "500"); design("3b"); k.expect("3b", "3800")
        }
        k.step("4-drop") {
            k.setField("Col Width (mm)", "400"); k.setField("Col Depth (mm)", "400")
            k.setChecked(k.L("Drop Panel Configuration"), true)
            k.setField("Drop Thickness (mm)", "75"); k.setField("Drop Width X (mm)", "2000"); k.setField("Drop Length Y (mm)", "2500"); design("4")
            k.expect("4", "2500", "2000"); k.export("4-drop", k.L("PDF Report"))
            k.setChecked(k.L("Drop Panel Configuration"), false)
        }
        k.step("5-live25") { k.setField("Live Load (kN/m²)", "25"); design("5"); k.expect("5", "INCOMPLETE", "3-b") }
        k.step("6-prices") {
            k.setField("Live Load (kN/m²)", "3.0")
            k.setField("Concrete price per m³ (optional)", "3000"); k.setField("Steel price per kg (optional)", "30"); design("6")
            k.export("6-priced", k.L("PDF Report"))
            k.clearField("Concrete price per m³ (optional)"); k.clearField("Steel price per kg (optional)"); design("6-noprice")
            k.export("6-unpriced", k.L("PDF Report"))
        }
        k.step("7-sbc") { k.tapClickable(hasText("SBC 304")); design("7"); k.export("7-sbc", k.L("PDF Report")) }
        k.step("8-aci") { k.tapClickable(hasText("ACI 318")); design("8"); k.export("8-aci", k.L("PDF Report")) }
        k.finish()
    }
}
