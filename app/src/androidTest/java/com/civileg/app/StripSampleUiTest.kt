package com.civileg.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * Strip footing owner spec. The screen defaults are first edited into the hand-checked column case:
 * L 6000, B 1000, h 700, soil 250 kPa, fcu 30, fy 400, cover 50, two 400x400 columns at x 1000 and 5000,
 * Pu 840 / Ps 600 each (service 200 kPa, net allowable 232.5, M+ 89.6 / M- 420 kN.m).
 * CASE1 ECP rigid (Esoil 20, K 20000: Kr 5.740, beta 0.2919, spacing 4000 vs 5995), CASE2 ECP not rigid
 * (Esoil 2000, K 200000: Kr 0.057 fails and spacing 4000 vs 3372 fails, both 6-7-3-2 conditions unmet),
 * CASE3 ECP blank soil values (input prompt, no verdict), CASE4 SBC, CASE5 ACI
 * (shear 325/447, punching 0.44/1.36), CASE6 thickness pair 700 -> 500 (ACI shear 381/307 = a known failure).
 * Frames and dumps per case; PDFs for CASE1 and CASE3. Needs the design-hub strip card to open the page.
 */
class StripSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "strip") }

    /** Several fields share one label (one row per column); this addresses them by index, scrolling until the target is composed. */
    private fun setFieldAt(label: String, index: Int, value: String) {
        val m = (k.L(label) and hasSetTextAction()) or (hasSetTextAction() and hasAnyDescendant(k.L(label)))
        var tries = 0
        while (rule.onAllNodes(m).fetchSemanticsNodes().size <= index && tries++ < 40) { k.smallUp(); rule.waitForIdle() }
        k.scrollTo(m)
        if (rule.onAllNodes(m).fetchSemanticsNodes().size <= index) { k.failures += "FIELD $label[$index]: not enough matches"; return }
        rule.onAllNodes(m)[index].performTextReplacement(value)
        rule.waitForIdle()
    }

    private fun design(case: String) {
        k.tapClickable(k.R_("calculate"))
        k.waitVisible(k.R_("export_pdf"), 30000)
        k.toTop(); k.shot("$case-viewall"); k.dump("$case-result")
        k.shotCard("$case-results", k.R_("strip_end_pressure"))
        // No separate quantities card exists on this page either: the strip screen prints concrete
        // volume and steel weight with the raft resources (StripFoundationScreen.kt:221-222), inside the
        // result card the frame above already covers. The note says where they are.
        k.noteOnly("$case-boq", "strip has no separate quantities card: concrete volume and steel weight are rows of the result card, framed by $case-results")
    }

    @Test fun stripOwnerCases() {
        k.open("strip_title")
        k.step("0-setup-hand-case") {
            k.setField("Width B (mm, across)", "1000")
            k.setField("Thickness (mm)", "700")
            k.setField("Allowable soil (kPa)", "250")
            k.setField("fcu (MPa)", "30")
            k.setField("fy (MPa)", "400")
            k.setField("Cover (optional)", "50")
            // Drop the third default column, then place the two hand-checked columns.
            val rm = k.R_("raft_remove")
            k.scrollTo(rm)
            rule.onAllNodes(rm).onLast().performClick(); rule.waitForIdle()
            setFieldAt("x (mm)", 0, "1000"); setFieldAt("x (mm)", 1, "5000")
            setFieldAt("Pu (kN)", 0, "840"); setFieldAt("Pu (kN)", 1, "840")
            setFieldAt("Ps (kN)", 0, "600"); setFieldAt("Ps (kN)", 1, "600")
            k.toTop()
        }
        k.step("1-ecp-rigid") {
            k.tapClickable(k.L("Egyptian Code"))
            k.setField("Soil modulus Esoil (MPa, optional)", "20")
            k.setField("Subgrade modulus K (kN/m3, optional)", "20000")
            design("1")
            k.expect("1", "Rigid", "Design is safe", "Kr = 5.740", "beta = 0.2919", "mean column spacing 4000 mm",
                "M+ 90 / M- 420 kN.m", "414 / 458 kN", "200.0 / 200.0 kPa")
            // The three required-against-provided steel rows, which this page has never printed: bottom, top and
            // transverse, each "As required / provided (mm2/m)". Framed here rather than inside design() so the extra
            // capture is taken once, on a case that designs and whose figures are already pinned above - the other
            // cases would pay emulator time for a card they do not add to.
            //
            // The three keys are resolved by name, so on a tree without the rows this fails here naming the missing
            // row rather than writing a frame of the card as it used to look.
            for (row in listOf("strip_as_long_bottom", "strip_as_long_top", "strip_as_transverse"))
                k.waitVisible(k.R_(row), 30000)
            k.shotCard("1-steel-required-provided", k.R_("strip_as_long_bottom"))
            assertTrue(
                "the steel card frame was not written, so the required-against-provided rows are unproved",
                File(k.out, "1-steel-required-provided.png").length() > 0
            )
            k.export("1-ecp-rigid", k.R_("export_pdf"))
        }
        k.step("2-ecp-not-rigid") {
            k.setField("Soil modulus Esoil (MPa, optional)", "2000")
            k.setField("Subgrade modulus K (kN/m3, optional)", "200000")
            design("2")
            k.expect("2", "NEITHER 6-7-3-2 condition is met", "Kr = 0.057")
            k.expectAbsent("2", "Design is safe")
        }
        k.step("3-ecp-blank-prompt") {
            k.clearField("Soil modulus Esoil (MPa, optional)")
            k.clearField("Subgrade modulus K (kN/m3, optional)")
            design("3")
            k.expect("3", "Enter the soil modulus Esoil and the subgrade modulus K to complete the rigidity check")
            k.expectAbsent("3", "Design is safe"); k.expectAbsent("3", "INCOMPLETE")
            k.export("3-ecp-prompt", k.R_("export_pdf"))
        }
        k.step("4-sbc") {
            k.tapClickable(k.L("Saudi Code")); design("4")
            k.expect("4", "SBC 304: a one-way shallow foundation (13.3.2.1)", "M+ 90 / M- 420 kN.m")
            k.expectAbsent("4", "Rigid-method check (6-7-3-2)")
        }
        k.step("5-aci") {
            k.tapClickable(k.L("American Code")); design("5")
            k.expect("5", "325 / 447 kN", "0.44 / 1.36 MPa", "200.0 / 200.0 kPa")
            k.expectAbsent("5", "Rigid-method check (6-7-3-2)")
        }
        k.step("6-aci-thickness-pair") {
            k.setField("Thickness (mm)", "500"); design("6a")
            k.expect("6a", "381 / 307 kN", "FAIL", "Design is not safe, see the checks")
            k.setField("Thickness (mm)", "700"); design("6b")
            k.expect("6b", "325 / 447 kN")
        }
        k.finish()
    }
}
