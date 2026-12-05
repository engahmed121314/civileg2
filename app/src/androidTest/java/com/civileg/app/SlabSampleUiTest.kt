package com.civileg.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

/**
 * Solid slab owner spec: the ECP default case with a PDF, the live-load limit as one
 * standing line with no result, and an input change that moves the page.
 *
 * The live-load limit is the ECP 203/2025 Table 6-1 simplified two-way method's own
 * limit of 5 kN/m2: above it the page says so and designs nothing.
 */
class SlabSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "slab") }

    private fun design(case: String) {
        // Waiting on a result row is satisfied by the previous case's screen, so wait for the page text to move.
        val before = k.screenTexts()
        k.tapClickable(k.L("Design Slab Now"))
        k.waitTextChanged(before)
        k.toTop(); k.shot("$case-viewall"); k.dump("$case-result")
    }

    @Test fun slabOwnerCases() {
        k.open("home_slab")
        k.step("1-ecp-default") {
            k.tapClickable(hasText("ECP 203"))
            design("1")
            k.expect("1", "Design Results")
            k.export("1-ecp-default", k.L("PDF Report"))
        }
        k.step("2-live-load-above-the-method-limit") {
            k.setField("Live Load (kN/m²)", "6.0")
            design("2")
            // One standing line with the entered load and the method's limit, and no result behind it.
            k.expect("2", "6.0 kN/m2 is above the 5.0 kN/m2 limit")
            k.expectAbsent("2", "Design Results")
        }
        k.step("3-back-inside-the-method") {
            k.setField("Live Load (kN/m²)", "3.0")
            design("3")
            k.expect("3", "Design Results")
            k.expectAbsent("3", "is above the 5.0 kN/m2 limit")
        }
        k.step("4-input-change") {
            k.setField("Thickness (t) mm", "200")
            design("4")
            k.expect("4", "Design Results")
        }
        k.finish()
    }
}
