package com.civileg.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

/**
 * Capture only. This file exists to produce frames of master's behaviour for two rows that have never had one:
 * a designed strap footing sheet (notes block and bar bending schedule) and the beam reinforcement details where a
 * bent-up bar would be drawn.
 *
 * It asserts nothing. Every step is wrapped so a missing field or a slow page still leaves the frames that did land,
 * and the run's purpose is the `actual-drawing-samples` artifact, not a verdict. Written by the integrator at the
 * parent's instruction; it changes no product code, it is not a lane's test, and it is never merged.
 */
class SheetCaptureTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "sheetcapture") }

    @Test fun strapSheetAfterDesign() {
        k.open("home_strap_footing")
        k.step("inputs") {
            k.setField("P1 (Edge) kN", "900")
            k.setField("P2 (Int) kN", "1600")
            k.setField("Distance C/C (m)", "4.5")
            k.setField("Width (b1)", "400")
            k.setField("Depth (a1)", "400")
            k.setField("Width (b2)", "500")
            k.setField("Depth (a2)", "500")
            k.setField("Soil Capacity (kPa)", "200")
            k.setField("Strap Beam Width (mm)", "400")
            k.setField("Main Bar Diameter (mm)", "16")
            k.setField("Cover (mm)", "75")
            k.toTop()
        }
        k.step("design") {
            k.tapClickable(k.R_("calculate"))
            k.waitVisible(k.R_("export_pdf"), 60000)
        }
        k.step("capture") {
            k.toTop(); k.shot("strap-1-top"); k.dump("strap-1-dump")
            k.scrollTo(k.R_("lbl_design_results")); k.shot("strap-2-results")
            k.scrollTo(k.R_("strap_steps_title")); k.shot("strap-3-steps")
            k.scrollTo(k.R_("strap_bbs_title")); k.shot("strap-4-bbs")
            k.scrollTo(k.R_("strap_boq_title")); k.shot("strap-5-boq")
            repeat(4) { k.smallUp(); rule.waitForIdle(); k.shot("strap-6-tail-${it + 1}") }
            k.write("strap-failures.txt", if (k.failures.isEmpty()) "none" else k.failures.joinToString("\n"))
        }
    }

    @Test fun beamReinforcementDetails() {
        k.open("home_beam")
        k.step("design") {
            k.tapClickable(k.R_("calculate"))
            k.waitVisible(k.R_("pdf_report"), 60000)
        }
        k.step("capture") {
            k.toTop(); k.shot("beam-1-top")
            repeat(10) { k.smallUp(); rule.waitForIdle(); k.shot("beam-2-scroll-${it + 1}") }
            k.dump("beam-1-dump")
            k.write("beam-failures.txt", if (k.failures.isEmpty()) "none" else k.failures.joinToString("\n"))
        }
    }
}
