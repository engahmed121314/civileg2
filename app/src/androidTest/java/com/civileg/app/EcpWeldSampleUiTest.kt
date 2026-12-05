package com.civileg.app

import androidx.annotation.StringRes
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import java.util.Locale

/**
 * ECP fillet-weld page proof: the connection tab of the steel screen, under ECP, two cases.
 *
 * KIND: case 1 is a HAND-PINNED CORRECTNESS check of the page's own ECP 205 LRFD chapter 9 strength step, and
 * case 2 is the Table 9.6 minimum-size refusal. Neither number comes from calling the engine here - both are
 * written out below by hand, so a page that changes its arithmetic cannot move its own expected value with it.
 *
 * Case 1, s = 6 mm, L = 200 mm, both joined parts 10 mm, Fu = 362.85 MPa (ECP 205 LRFD chapter 9, printed pages
 * 9-16 to 9-22):
 *   Eq 9.7, design strength per mm of weld:  0.7 s (0.4 Fu) = 0.7 x 6 x (0.4 x 362.85) = 609.588 N/mm
 *   9.6.4.2, effective length:                L - 2 s = 200 - 12 = 188 mm
 *   capacity:                                 609.588 x 188 = 114 602.5 N = 114.6 kN
 *   effective throat area:                    0.7 s x effective length = 4.2 x 188 = 789.6 mm2
 *   Table 9.6 on the thicker part (10 mm):     minimum size 5 mm, so s = 6 mm is admissible
 *   9.6.3 c on the thinner part (10 mm):       maximum size 8.5 mm, so s = 6 mm is admissible
 *   9.6.3 d:                                    effective length 188 mm is over max(4 s, 50) = 50 mm
 *   9.6.4.1 with Table 9.2:                    Fu 362.85 MPa = 3.70 t/cm2 is the St 37 band, whose matching
 *                                              deposit is 4.15 t/cm2 = 406.98 MPa; E70XX is 482 MPa, so the
 *                                              filler metal matches and the check passes
 *
 * Case 2, the same input with the other joined part at 20 mm: the thicker part is now 20 mm, Table 9.6 asks for
 * 8 mm there, and s = 6 mm is refused. Nothing else about the case changes.
 *
 * The AISC form the page prints for ACI and SBC is a different strength statement - Fw = 0.60 FEXX on a 0.707
 * throat - so case 1 asserts the ECP lines are there and those two AISC lines are not. The page never prints the
 * token "J2"; the AISC branch is those two formulas (SteelDesignScreen.kt, the else branch of the formula block).
 *
 * Judged against fix/ecp-weld-full f485ce8c9 ("ECP weld path completed: joint type, both connected parts,
 * matching filler metal"). The joint type, the second joined part and the Fu field only exist from that commit;
 * on master before it the form has one thickness and no Fu, and this test cannot run.
 */
class EcpWeldSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "ecp-weld") }
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    private fun en(@StringRes id: Int): String {
        val c = android.content.res.Configuration(context.resources.configuration)
        c.setLocale(Locale.ENGLISH)
        return context.createConfigurationContext(c).getString(id)
    }

    /**
     * Taps a tab in the screen's scrollable tab row. The row composes every tab, so the node exists even when it
     * is clipped at the row's edge; performScrollTo brings it into view first, the same way ReachabilityUiTest
     * reaches every tab, and only then is it clicked.
     */
    private fun tapTab(name: String) {
        val m = k.R_(name)
        k.scrollTo(m)
        runCatching { rule.onAllNodes(m)[0].performScrollTo() }
        rule.waitForIdle()
        k.tapClickable(m)
    }

    private fun design(case: String) {
        val before = k.screenTexts()
        k.tapClickable(k.R_("steel_design_connection"))
        k.waitTextChanged(before, 20000)
        k.toTop(); k.shot("$case-view"); k.dump("$case-result")
    }

    @Test fun ecpWeldConnectionCases() {
        k.open("home_steel")

        k.step("0-connection-tab-under-ecp") {
            tapTab("steel_connections_tab")
            k.tapClickable(k.L("ECP"))
            k.tapClickable(k.R_("steel_conn_welded"))
            k.toTop()
            k.dump("0-form")
            // The three inputs chapter 9 needs and the AISC form does not: the base metal Fu (Eq 9.7 and
            // 9.6.4.2), the second joined part (Table 9.6 on the thicker, 9.6.3 c on the thinner) and the joint
            // type (9.6.3 f and g). Without these labels on the form the page is not on the ECP weld path and
            // every number asserted below would be the AISC one.
            k.expect("0",
                en(R.string.steel_weld_size_hint),
                en(R.string.steel_weld_length_hint),
                en(R.string.steel_fu_plate_hint),
                en(R.string.steel_other_part_thickness_hint),
                en(R.string.steel_weld_joint))
        }

        k.step("1-capacity-eq-9-7") {
            k.setField(en(R.string.steel_weld_size_hint), "6")
            k.setField(en(R.string.steel_weld_length_hint), "200")
            k.setField(en(R.string.steel_applied_force_hint), "100")
            k.setField(en(R.string.steel_plate_thickness_hint), "10")
            k.setField(en(R.string.steel_fu_plate_hint), "362.85")
            k.setField(en(R.string.steel_other_part_thickness_hint), "10")
            design("1")
            k.expect("1",
                "114.6 kN",       // capacity, hand: 609.588 N/mm x 188 mm
                "609.6 N/mm",     // Eq 9.7 per mm, hand: 0.7 x 6 x (0.4 x 362.85)
                "789.6",          // effective throat area, hand: 4.2 x 188
                "188 مم",         // effective length, hand: 200 - 2 x 6
                "Eq 9.7",
                "9.6.4.2",
                en(R.string.steel_status_safe))
            // The ACI and SBC branch of the same card prints these two lines instead. Neither may be here.
            k.expectAbsent("1", "0.60 × FEXX", "0.707 × weld size")
        }

        k.step("2-table-9-6-minimum-size") {
            val before = k.lastDump
            k.setField(en(R.string.steel_other_part_thickness_hint), "20")
            design("2")
            // Table 9.6, read on the thicker part joined: over 18 mm asks 8 mm. s is still 6 mm, so the page
            // must refuse the size and name both numbers and the part the table was read on.
            k.expect("2",
                "حجم اللحام (6 مم) أقل من الحد الأدنى (8 مم) حسب ECP 205 LRFD Table 9.6 لسماكة الجزء الأسمك (20 مم)",
                en(R.string.steel_status_unsafe))
            if (k.lastDump == before) k.failures += "INPUT CHANGE 2: the page printed the same result after the thicker part went from 10 to 20 mm"
        }

        k.finish()
    }
}
