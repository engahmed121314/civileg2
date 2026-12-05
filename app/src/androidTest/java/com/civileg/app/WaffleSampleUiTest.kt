package com.civileg.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

/**
 * Waffle slab page sample, ECP 203-2025 unless a case says otherwise.
 * Defaults: Lx 6000, Ly 7500, rib spacing 600, rib width 150, rib height 300, topping 50, fcu 30, fy 400,
 * live 3, dead 3, cover 25, support case not selected, span basis centre-to-centre.
 *
 * CASE1 ECP on beams at the defaults. The rib shear clause 4-2-2-1-6(د)(2) allows concrete-only shear only
 *       when h <= max(250, 2.5 x topping, half the stem width) = max(250, 125, 75) = 250 mm, and the rib is
 *       300 mm, so no Vc is computed and the clause row fails. X: 4 phi12 per rib (2 + 2), As 452 / 447,
 *       d 250.5, utilization 99.1 percent on the flexure ratio only. Y: 3 phi12 per rib, As 339 / 247,
 *       d 269.0, 75.1 percent. Concrete volume 9.736 m3. Five safety rows, the clause row 300.0 / 250.0 mm
 *       failed. The PDF and the DXF of the review sheet are exported from this case.
 * CASE2 dead load 3 -> 4: X becomes 5 phi12 per rib (3 + 2), As 565 / 474, d 254.2, 87.0 percent; Y As
 *       339 / 265, 80.1 percent; the concrete volume does not move. What the old load produced must be gone.
 * CASE3 dead load back to 3, rib height 300 -> 350: shear is still withheld, the clause row is 350.0 / 250.0 mm
 *       failed, X 4 phi12 per rib (2 + 2) As 452 / 384 d 300.5 86.8 percent, Y 2 phi12 per rib As 226 / 220
 *       d 319.0 97.6 percent, concrete 10.983 m3, and the warning names this rib as 350 mm against the 250 mm limit.
 * CASE4 on columns: the page states the drop-panel and flat-slab scope, with no rib card and no volume.
 * CASE5 back on beams, live load 6: the page states the 5 kN/m2 limit, with no rib card and no number from CASE3.
 *
 * Only values and sentences the code prints literally are asserted, so the cases hold in either locale: bar and
 * steel figures, depths, ratios, the volume, the hardcoded safety-row names and the engine warnings. A label that
 * comes from a string resource is never asserted by its English text.
 *
 * The page carries no status badge and no status sentence. Every case asserts that absence: a status the page
 * did not earn is the thing this page must never print, and a scoped PASS is one of them.
 */
class WaffleSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "waffle") }

    private fun design(case: String) {
        // The design button is on screen before and after a design, so waiting on it proves nothing:
        // wait for the composed text to move, or the dump reads the previous case's result.
        val before = k.screenTexts()
        k.tapClickable(k.L("Design Waffle Slab"))
        k.waitTextChanged(before)
        k.toTop(); k.shot("$case-viewall"); k.dump("$case-result")
    }

    /** The support case is a radio: the clickable node is the radio beside the label, never the label itself. */
    private fun selectSupport(label: String) {
        val m = (hasClickAction() and hasAnySibling(k.L(label))) or
            (hasClickAction() and hasAnyDescendant(k.L(label)))
        k.scrollTo(m)
        if (!k.exists(m)) throw AssertionError("support radio not found: $label")
        rule.onAllNodes(m)[0].performClick()
        rule.waitForIdle()
    }

    /** No status text of any kind: not the engine prefix, not the removed status card, not the removed check row. */
    private fun noStatusText(case: String) {
        k.expectAbsent(
            case,
            "NOT ASSESSED",
            "غير مقيم",
            "ناجح، للفحص المحدد فقط",
            "فحص محدود لبلاطة وافل",
            "فحص العصب",
            "shear not assessed",
            "shear NOT ASSESSED",
            "flexure only, shear not assessed",
            "للانحناء فقط"
        )
    }

    @Test fun waffleOwnerCases() {
        k.open("home_waffle_slab")
        k.step("1-ecp-beams-default") {
            k.tapClickable(k.L("Egyptian Code (ECP)"))
            selectSupport("Simply supported on beams")
            design("1")
            k.expect(
                "1",
                "4 φ12 per rib (2 + 2)", "3 φ12 per rib",
                "452 / 447 mm²", "339 / 247 mm²",
                "d = 250.5 mm", "d = 269.0 mm",
                "99.1%", "75.1%",
                "9.736 m³",
                "Rib shear: concrete-only design permitted",
                "300.0 / 250.0 mm",
                "this rib is 300 mm"
            )
            noStatusText("1")
            k.export("1-pdf", k.L("Export PDF"), "pdf")
            k.export("1-dxf", k.L("Export PDF"), "dxf")
        }
        k.step("2-dead-load-4") {
            k.setField("Superimposed dead load (kN/m²)", "4")
            design("2")
            k.expect(
                "2",
                "5 φ12 per rib (3 + 2)", "565 / 474 mm²", "d = 254.2 mm",
                "87.0%", "80.1%",
                "9.736 m³"
            )
            k.expectAbsent("2", "4 φ12 per rib", "452 / 447 mm²", "99.1%", "75.1%")
            noStatusText("2")
        }
        k.step("3-rib-height-350") {
            k.setField("Superimposed dead load (kN/m²)", "3")
            k.setField("Rib height below topping (mm)", "350")
            design("3")
            k.expect(
                "3",
                "4 φ12 per rib (2 + 2)", "452 / 384 mm²", "d = 300.5 mm", "86.8%",
                "2 φ12 per rib", "226 / 220 mm²", "d = 319.0 mm", "97.6%",
                "10.983 m³",
                "350.0 / 250.0 mm",
                "this rib is 350 mm",
                "bring the rib depth to 250 mm or less"
            )
            k.expectAbsent("3", "5 φ12 per rib", "565 / 474 mm²", "9.736 m³")
            noStatusText("3")
        }
        k.step("4-on-columns") {
            selectSupport("On columns")
            design("4")
            k.expect("4", "slab carried directly on columns", "are not computed here")
            k.expectAbsent("4", "10.983 m³", "4 φ12 per rib", "2 φ12 per rib")
            noStatusText("4")
        }
        k.step("5-live-load-6") {
            selectSupport("Simply supported on beams")
            k.setField("Live load (kN/m²)", "6")
            design("5")
            k.expect("5", "live load 6.0 kN/m2 > 5")
            k.expectAbsent("5", "10.983 m³", "2 φ12 per rib", "86.8%")
            noStatusText("5")
        }
        k.finish()
    }
}
