package com.civileg.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

/**
 * Advanced waffle page: the result states its own incompleteness, and neither row carries a status label any more.
 *
 * The page defaults are a solid slab (thickness 200, rib depth 280) and the waffle geometry requires the rib depth
 * to sit inside the total thickness, so the geometry is entered here: total 350, rib 290 (topping 60, against a
 * minimum of max(50, clear/12)), spacing 600, rib width 150, spans 6.0 x 7.5 m, on SBC 304-CR-18. Every geometry
 * check is then satisfied, so the banner can only be the partial-review one and not a failed check. The waffle
 * advanced route issues a partial review whatever the numbers are, so both cases end on the same INCOMPLETE banner;
 * what changes between them is the optional web section.
 *
 * CASE1 leaves the optional moment / d / As blank: the section card says what is not computed and what to enter.
 * CASE2 supplies all three (40 kNm/m, d 300 mm, As 600 mm2 per rib) with f'c 30 entered directly, so the section
 * check runs: a = 600 x 400 / (0.85 x 30 x 150) = 62.8 mm, c = 62.8 / 0.836 = 75.1 mm,
 * eps = .003 x (300 - 75.1) / 75.1 = .00899 >= .004, phi = 0.90, phi Mn = 0.9 x 600 x 400 x (300 - 31.4) / 1e6
 * = 58.0 kNm against 40 x 0.6 = 24 kNm per rib. The row then reads "both limits met": the check's own result, with
 * the incompleteness left to the banner.
 *
 * This page draws its labels through AdvancedLocale rather than string resources, so every label and every wording
 * assertion is matched in both languages. Both cases assert the removed phrases are gone from the dump:
 * "NOT ASSESSED:" and "full design INCOMPLETE".
 */
class WaffleAdvancedSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "waffle-advanced") }

    private val optionalNotComputed =
        "Optional section not computed: no factored analysis moment, effective depth or adopted steel has been entered. Enter all three to compute the web section."

    /** The page's own labels, in the two languages AdvancedLocale draws them in. */
    private val pairs = mapOf(
        "Thickness (mm)" to "السمك (mm)",
        "Rib width (mm)" to "عرض العصب (mm)",
        "Rib spacing (mm)" to "تباعد الأعصاب (mm)",
        "Rib depth below topping (mm)" to "عمق العصب أسفل الطبقة العليا (mm)",
        "Factored positive design moment from analysis (kNm/m)" to "عزم التصميم الموجب المضروب من التحليل (kNm/m)",
        "Adopted effective depth d (mm)" to "العمق الفعال المعتمد d (mm)",
        "Adopted tensile steel As (mm² per rib)" to "حديد الشد المعتمد As (mm² لكل عصب)",
        "Calculate" to "احسب",
        "INCOMPLETE" to "غير مكتمل",
        optionalNotComputed to "القطاع الاختياري غير محسوب: لم يتم إدخال عزم التحليل أو العمق الفعال أو حديد التسليح المعتمد. أدخل القيم الثلاث لحساب قطاع الويب.",
        "both limits met" to "الحدان محققان",
    )

    private fun either(en: String): SemanticsMatcher {
        val ar = pairs[en] ?: return hasText(en)
        return hasText(en) or hasText(ar)
    }

    /** Same target resolution as SampleKit.setField, keyed on this page's labels instead of string resources. */
    private fun field(label: String, value: String) {
        val m = (either(label) and hasSetTextAction()) or (hasSetTextAction() and hasAnyDescendant(either(label)))
        k.scrollTo(m)
        rule.onAllNodes(m)[0].performTextReplacement(value)
        rule.waitForIdle()
    }

    /** Fails the step when the wording is missing in both languages. */
    private fun expectShown(case: String, en: String) {
        val ar = pairs[en]
        if (!k.dumpHas(en) && (ar == null || !k.dumpHas(ar))) k.failures += "EXPECT $case: \"$en\" is not in the dump"
    }

    private fun calculateAndShowBanner(case: String) {
        val before = k.screenTexts()
        k.tapClickable(either("Calculate"))
        k.waitTextChanged(before)
        // The capture has to show the banner, so scroll to it rather than to the top of the form.
        k.scrollTo(either("INCOMPLETE"))
        k.shot(case)
        k.dump(case)
        expectShown(case, "INCOMPLETE")
        k.expectAbsent(case, "NOT ASSESSED:", "full design INCOMPLETE", "PASS, full design INCOMPLETE")
    }

    @Test fun waffleAdvancedStatesItsOwnAssessment() {
        k.open("home_advanced_design")
        k.step("1-blank-optional-section") {
            k.tapClickable(hasText("Waffle") or hasText("وافل"))
            k.tapClickable(hasText("SBC"))
            field("Thickness (mm)", "350")
            field("Rib depth below topping (mm)", "290")
            field("Rib spacing (mm)", "600")
            field("Rib width (mm)", "150")
            field("Short span (m)", "6.0")
            field("Long span (m)", "7.5")
            calculateAndShowBanner("1-blank-optional-section")
            expectShown("1", optionalNotComputed)
        }
        k.step("2-optional-section-supplied") {
            field("Factored positive design moment from analysis (kNm/m)", "40")
            field("Adopted effective depth d (mm)", "300")
            field("Adopted tensile steel As (mm² per rib)", "600")
            calculateAndShowBanner("2-optional-section-supplied")
            expectShown("2", "both limits met")
        }
        k.finish()
    }
}
