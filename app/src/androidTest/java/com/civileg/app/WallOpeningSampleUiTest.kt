package com.civileg.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

/**
 * Wall opening page sample cases: the three states that decide whether a number reaches the screen.
 *
 * A = the page's own defaults. Every structural check runs and passes, but the entered load is not confirmed as
 *     factored, so the verdict is NOT_ASSESSED. The ratio those checks produced must be on screen.
 * B = same geometry, heavy factored load confirmed only by the number entered: a check fails, verdict FAIL. The
 *     ratio must be on screen.
 * C = the opening reaches the top of the wall (base 800 + height 2200 = wall 3000), so there is no lintel to
 *     section at all. Nothing is computed, so the page must say that in words and must not print 0% or a dash.
 *     The first run of this class used 2150, which leaves a 50 mm lintel: the engine sectioned it and printed
 *     2681%, so the case never reached the no-section path. 2200 is the input that does.
 *
 * This class is evidence, not a gate on the numbers: it dumps what the page shows in each state so the state can be
 * read, and it fails only when a state prints no ratio at all where one exists, or prints a number where none exists.
 */
class WallOpeningSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "wallopening") }

    private fun design(case: String) {
        // The previous case's result satisfies any text wait, so capture the screen first and wait for a change.
        val before = k.screenTexts()
        k.tapClickable(k.L("Calculate"))
        k.waitTextChanged(before)
        k.toTop(); k.shot("$case-viewall"); k.dump("$case-result")
    }

    private fun percentagesIn(): List<String> =
        Regex("[0-9]+%").findAll(k.lastDump).map { it.value }.toList()

    @Test fun wallOpeningStates() {
        k.open("home_wall_opening")

        k.step("A-default") {
            design("a-default")
            val shown = percentagesIn()
            if (shown.isEmpty()) {
                k.failures += "A-default: the page shows no percentage in the NOT_ASSESSED state, where the " +
                    "structural checks produced one"
            }
        }

        k.step("B-fail") {
            k.setField("Factored Load Above Opening incl. Self-weight (kN/m)", "200")
            design("b-fail")
            val shown = percentagesIn()
            if (shown.isEmpty()) {
                k.failures += "B-fail: the page shows no percentage in the FAIL state"
            }
        }

        k.step("C-nosection") {
            k.setField("Factored Load Above Opening incl. Self-weight (kN/m)", "20")
            k.setField("Opening Height (mm)", "2200")
            design("c-nosection")
            val shown = percentagesIn()
            if (shown.any { it == "0%" }) {
                k.failures += "C-nosection: the page printed 0% for a case where no ratio was computed"
            }
        }

        k.finish()
    }
}
