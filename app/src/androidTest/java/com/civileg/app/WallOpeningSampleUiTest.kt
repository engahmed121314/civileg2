package com.civileg.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

/**
 * Wall opening owner spec. Fills the form, runs the calculation, dumps the result text and exports the PDF.
 * CASE1 ECP defaults (wall 5000 long, opening 1000 centred, piers 2000 each), load basis confirmed.
 * CASE2 ECP narrow piers: wall length 1800 with the same 1000 opening centres it, so each pier is 400 mm.
 *   That is below the clause 4-2-5-1 minimum max(40 db, 300) for any bar of 12 mm or more, so the verdict is FAIL
 *   and the exported PDF schedule must carry the two-row anchorage WARNING (read it on the PDF: the drawing text is not in the screen dump).
 * CASE3 ECP with the load-basis box cleared: the page must not show a pass or a failure banner for a case it cannot verify.
 * CASE4 ACI and CASE5 SBC with the box confirmed (f'c label, PDF for ACI).
 * Frames and dumps per case; PDFs for CASE1, CASE2, CASE4. Needs the design-hub wall openings card to open the page.
 */
class WallOpeningSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "wallopening") }

    /** The checkbox sits beside its label as a separate node: scroll to the label, then drive the toggleable node. */
    private fun loadBasis(on: Boolean) {
        k.scrollTo(k.R_("wo_load_basis_confirm"))
        k.setChecked(isToggleable(), on)
    }

    private fun design(case: String) {
        k.tapClickable(k.R_("wo_calculate"))
        k.waitVisible(k.R_("wo_export_pdf"), 30000)
        k.toTop(); k.shot("$case-viewall"); k.dump("$case-result")
    }

    @Test fun wallOpeningOwnerCases() {
        k.open("home_wall_opening")
        k.step("1-ecp-defaults") {
            k.tapClickable(k.L("Egyptian Code"))
            loadBasis(true)
            design("1")
            k.expect("1", "Lintel Span / Depth", "Lintel Stirrups")
            k.expectAbsent("1", "UNSAFE (FAIL)")
            k.export("1-ecp-defaults", k.R_("wo_export_pdf"))
        }
        k.step("2-ecp-narrow-pier") {
            k.setField("Wall Length (mm)", "1800")
            loadBasis(true)
            design("2")
            k.expect("2", "Lintel Span / Depth")
            k.export("2-ecp-narrow-pier-warning", k.R_("wo_export_pdf"))
        }
        k.step("3-ecp-load-basis-cleared") {
            k.setField("Wall Length (mm)", "5000")
            loadBasis(false)
            design("3")
            k.expectAbsent("3", "UNSAFE (FAIL)")
        }
        k.step("4-aci") {
            k.tapClickable(k.L("American Code"))
            loadBasis(true)
            design("4")
            k.expect("4", "Lintel Span / Depth")
            k.export("4-aci", k.R_("wo_export_pdf"))
        }
        k.step("5-sbc") {
            k.tapClickable(k.L("Saudi Code"))
            design("5")
            k.expect("5", "Lintel Span / Depth")
        }
        k.finish()
    }
}
