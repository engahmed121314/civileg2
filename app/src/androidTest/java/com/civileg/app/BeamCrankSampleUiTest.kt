package com.civileg.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

/**
 * Appearance capture for the bent-up bars: the beam page as it is actually drawn, for the two support cases the
 * crank commit adds. Nobody has looked at a crank on screen or in the DXF yet, and this test exists only to produce
 * that look.
 *
 * Both cases run the page's own defaults and change nothing but the support type, so the frames show the drawing
 * the app gives a user who opens the page and presses calculate, not a hand-built fixture. Fixed-Fixed is the case
 * where both ends keep the mirrored bar; Fixed-Hinged (one end fixed, one end hinged: the propped cantilever) is the
 * case where the bar runs from the top level at the fixed end down to the bottom layer.
 *
 * Output lands in files/drawing-samples/beam-crank/, which tools/ci/run-instrumentation-samples.sh pulls out and the
 * ui-test job uploads as the actual-drawing-samples artifact: <case>-top.png and <case>-down1..3.png for the frames,
 * <case>-report.pdf for the sheet. This test asserts nothing about appearance; it fails only when a case cannot be
 * driven at all, and the failure text says which case and which step.
 */
class BeamCrankSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "beam-crank") }

    /** Calculate, then capture the page from the top down, then export the report for the same result. */
    private fun designAndCapture(case: String) {
        k.tapClickable(k.R_("calculate"))
        k.waitVisible(k.R_("export_pdf"), 30000)
        k.toTop()
        k.shot("$case-top")
        for (i in 1..3) { k.smallUp(); k.shot("$case-down$i") }
        k.dump("$case-result")
        k.export("$case-report", k.R_("export_pdf"))
    }

    @Test fun beamCrankFixedFixedAndProppedCantilever() {
        k.open("home_beam")
        k.step("1-fixed-fixed") {
            // The page as it stands before anything is touched: this frame is the answer to whether the beam page
            // was ever open when the support selector could not be found.
            k.shot("1-fixed-fixed-before-pick")
            k.pick("Support Type", "Fixed-Fixed")
            designAndCapture("1-fixed-fixed")
        }
        k.step("2-propped-cantilever") {
            k.shot("2-propped-cantilever-before-pick")
            k.pick("Support Type", "Fixed-Hinged")
            designAndCapture("2-propped-cantilever")
        }
        k.finish()
    }
}
