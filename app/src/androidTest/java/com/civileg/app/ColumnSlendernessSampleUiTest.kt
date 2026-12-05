package com.civileg.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

/**
 * The columns page's slenderness row, in pixels: with the ECP code chosen and neither bracing nor an end condition
 * picked, the row must say it was not assessed and name what is missing. It must not print a number with a short or
 * slender tag, which is what the page did before the row branched on the assessment state - a verdict on a check the
 * page was never given the inputs for.
 *
 * Case 2 is the other half of the same rule: once both inputs are chosen the row goes back to being a real figure,
 * so the not-assessed branch cannot be satisfied by a row that is simply always not assessed.
 *
 * ECP, 300 x 300, H 3.0 m, D 350, L 350 - the same sample the column page's own test uses, so the only thing that
 * differs between the two cases is the two slenderness inputs.
 */
class ColumnSlendernessSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "column-slenderness") }

    private fun design(case: String) {
        val before = k.screenTexts()
        k.tapClickable(k.L("Design Column Now"))
        k.waitTextChanged(before)
        k.toTop(); k.shot("$case-viewall"); k.dump("$case-result")
    }

    @Test fun slendernessRowSaysWhenItWasNotAssessed() {
        k.open("home_column_biaxial")
        k.step("1-blank-inputs") {
            k.tapClickable(k.L("Egyptian Code (ECP)"))
            k.setField("Width (t) mm", "300"); k.setField("Depth (t) mm", "300")
            k.setField("Column Height (m)", "3.0")
            k.setField("Dead Load D (kN)", "350"); k.setField("Live Load L (kN)", "350")
            design("1-blank")
            // The row's own wording, in English or in the page's language: either is a row that says it was not assessed.
            if (!(k.dumpHas("Not assessed") || k.dumpHas("غير محسوب"))) k.expect("1-blank", "Not assessed")
        }
        k.step("2-inputs-chosen") {
            k.tapClickable(k.L("Braced"))
            k.tapClickable(k.L("Fixed - Fixed"))
            design("2-chosen")
            k.expectAbsent("2-chosen", "Not assessed", "غير محسوب")
        }
        k.finish()
    }
}
