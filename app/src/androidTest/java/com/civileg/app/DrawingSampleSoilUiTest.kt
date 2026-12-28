package com.civileg.app

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * The soil-structure page's calculation steps, photographed on the actual phone-sized viewport.
 *
 * The stair page has had a sample test since it was written: open the page, enter a case, run it, and keep the frame the
 * runner saw. Every other page had only its semantics read by the sweep, so a Compose change on one of them could not be
 * proved rendered at all - the alternatives were a photograph from the owner or shipping blind.
 *
 * The frame is written by [SampleKit.shotCard], which is the one writer of page evidence: it dismisses a system dialog
 * before reading the display, refuses a frame that does not contain the card it was asked for, and records why when the
 * card was not reached. A test that read the display itself would be a second writer, with a second set of those rules
 * and no reason for them to agree.
 *
 * It writes into drawing-samples/soil, which the CI upload takes as a directory, and its line in
 * tools/ci/drawing-samples-manifest.txt is what makes the run obliged to produce it.
 *
 * The page differs from the stair page in two ways that are its own: it opens from the home module grid rather than the
 * design hub, and its fields are labelled with Arabic literals on the screen rather than with string resources, so the
 * field labels below are the page's own words.
 */
class DrawingSampleSoilUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val kit by lazy { SampleKit(rule, "soil") }
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    private fun ar(@StringRes id: Int): String {
        val config = Configuration(context.resources.configuration)
        config.setLocale(Locale("ar"))
        return com.civileg.app.utils.BidiText.isolateReferences(context.createConfigurationContext(config).getString(id))
    }

    private fun scroll(text: String) {
        rule.waitUntil(SampleKit.COMPOSE_WAIT_MS) {
            runCatching { rule.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText(text)) }
            rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
        rule.waitForIdle()
    }

    @Test fun soilActualPage_calculationSteps() {
        kit.declineDonation()
        // The page lives on the home module grid: the design hub has no card for it.
        //
        // The navigation item is matched by what it is, not by the word on it: the tree carries two nodes reading
        // الرئيسية - the bottom-bar item, which has a content description and an OnClick, and a Tab above the content,
        // which has the text and no click action. hasText alone matched both and the case failed on the ambiguity, so
        // the matcher is the content description (RD, which reads the description in either locale) and a click action.
        // An index would have picked one of them and hidden the ambiguity; this picks the item that can be pressed.
        rule.onNode(kit.RD("nav_home") and hasClickAction()).performClick()
        scroll(ar(R.string.home_soil_structure))
        kit.tap(kit.RN("home_soil_structure"))
        rule.waitForIdle()
        // Explicit values, independent of UI defaults - the same case the page artifact case states.
        for ((label, value) in listOf(
            "طول الأساس (mm)" to "3000", "عرض الأساس (mm)" to "2000",
            "سماكة الأساس (mm)" to "500", "حمل العمود (kN)" to "1200",
            "العزم (kN.m)" to "150", "سعة التربة المسموحة (kPa)" to "200",
            "الوزن النوعي للتربة (kN/m³)" to "18", "زاوية الاحتكاك (درجة)" to "30",
            "مقاومة الخرسانة fcu (MPa)" to "25", "إجهاد الخضوع fy (MPa)" to "360",
            "عرض العمود للرسم فقط (mm)" to "400", "عمق العمود للرسم فقط (mm)" to "600",
            "عمق الدفن (mm)" to "1500"
        )) kit.setField(label, value)
        kit.hideKeyboard()
        // The design control is the page's own literal, not a string resource.
        scroll("حساب")
        rule.onNodeWithText("حساب").performClick()
        rule.waitForIdle()
        // The frame has to show the section this test exists to prove: the calculation-steps card the soil steps commit
        // adds. Its header is resolved through that commit's string resource rather than typed here, so the wording
        // belongs to the screen. shotCard scrolls the card into the viewport, refuses a frame the card is not in, and
        // records its own reason when the card cannot be reached.
        val stepsHeader = ar(R.string.soil_calc_steps)
        kit.shotCard("design-page", hasText(stepsHeader, substring = true))
        // shotCard records a note rather than failing when the card is absent, which is right for a walk over many
        // pages and wrong for this one: this test exists to photograph that card, so a missing card is a failure that
        // names it, not a note nobody reads.
        val frame = File(kit.out, "design-page.png")
        assertTrue(
            "the calculation-steps card (\"$stepsHeader\") is not on the soil page after the design control was " +
                "pressed: no frame was written for it. This test photographs that card, so it needs the soil steps " +
                "commit in the same tree; a frame of the inputs would prove nothing about it.",
            frame.length() > 1000
        )
        File(kit.out, "case.txt").writeText(
            "route=soil_structure\n" +
                "path=actual MainActivity > Home > Soil-Structure Interaction > design\n" +
                "length_mm=3000\nwidth_mm=2000\nthickness_mm=500\ncolumn_load_kN=1200\nmoment_kN_m=150\n" +
                "allowable_bearing_kPa=200\ngamma_kN_m3=18\nphi_deg=30\nfcu_MPa=25\nfy_MPa=360\n" +
                "column_width_mm=400\ncolumn_depth_mm=600\nembedment_mm=1500\n" +
                "code=app initial selected code, visible in the report\n" +
                "capture=calculation-steps card, scrolled into view by SampleKit.shotCard before the frame\n" +
                "status=diagnostic sample, calculation/detailing not accepted\n" +
                "timestamp_ms=${System.currentTimeMillis()}\n"
        )
    }
}
