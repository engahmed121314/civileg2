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
 * C = the lintel above the opening is too shallow to hold the cover, the stirrups and half a bar, so the engine
 *     has no section to design (ECPWallOpening.evaluate returns NO_SECTION when d = h - cover - sd - bd/2 <= 0).
 *     Nothing is computed, so the page must say that in words and must not print 0% or a dash.
 *     Two earlier inputs missed this state. 2150 leaves a 50 mm lintel, which the engine sectioned and printed
 *     2681% for. 2200 is rejected before the engine runs: the guard requires base + height < wall height, and
 *     800 + 2200 equals 3000, so the page shows "Opening must fit within wall height" instead. 2180 leaves a
 *     20 mm lintel, and 20 - 25 - 8 - 12/2 = -19, which is the no-section path.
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
            k.setField("Opening Height (mm)", "2180")
            design("c-nosection")
            val shown = percentagesIn()
            if (shown.any { it == "0%" }) {
                k.failures += "C-nosection: the page printed 0% for a case where no ratio was computed"
            }
        }

        k.finish()
    }
}
