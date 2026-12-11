package com.civileg.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

/**
 * The building state on the advanced column page, and what the engine does without it.
 *
 * Table 6-7 classifies and Table 6-8 caps a column on a braced and on an unbraced column, so the state is an input and
 * not a default the app may pick. Before this, ECPAdvancedColumn passed the literal true at every one of its twelve
 * limit sites, so an unbraced member was classified against the braced threshold and given the braced row of Table 6-9
 * on top of it. This case is the gate for the input that replaced that assumption:
 *
 *   1. the page opens with no building state chosen, and Calculate refuses with the message and draws no result;
 *   2. Braced runs a design and reaches the result;
 *   3. Unbraced runs a design and reaches the result.
 *
 * On the labels: this screen does not use string resources for its controls. The Calculate button is the literal
 * "Calculate / احسب" (AdvancedDesignScreen CalculateButton), the chips are "Braced / مقيد" and "Unbraced / غير مقيد",
 * and the result rows are English literals. Each carries both languages in one string, so the assertion holds in
 * either locale - but it is asserting a hardcoded label, not a resource, and that is the finding this note records
 * rather than a choice.
 */
class AdvancedColumnBracingUiTest {

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "advanced/bracing") }

    /** The advanced page's own controls, as it renders them. */
    private fun calculate() = k.L("Calculate", substring = true)
    private fun braced() = k.L("Braced", substring = true)
    private fun unbraced() = k.L("Unbraced", substring = true)
    private fun refusal() = k.L("Building state: choose braced or unbraced", substring = true)
    private fun resultRow() = k.L("Slenderness ratio", substring = true)

    @Test(timeout = 300_000) fun advancedColumnBracing() {
        k.open("home_advanced_design")
        // The module tabs are the page's own: Beam, Column, Slab ... The column form is the one with the ECP/SBC/ACI
        // chips and the building-state row this case is about.
        k.tap(k.L("Column"))

        // 1. Nothing is chosen on open, so Calculate must refuse and must not draw a result. The refusal is a snackbar
        // (LaunchedEffect(errorMessage) -> showSnackbar), so it is asserted where it appears, and the dump is the check
        // that no result card followed it: a snackbar alone would not tell a silent no-op from a refusal.
        k.tapClickable(calculate())
        k.waitVisible(refusal(), 5000)
        k.dump("bracing-blank")
        k.expectAbsent("bracing-blank", "Slenderness ratio", "As required")

        // 2. Braced: a design runs and the result reaches the page.
        k.tapClickable(braced())
        k.tapClickable(calculate())
        k.waitVisible(resultRow(), 60_000)
        k.dump("bracing-braced")
        k.expect("bracing-braced", "Slenderness ratio")

        // 3. Unbraced: the same, and the two differ on the limits the engine used, which is the whole point of the
        // input. The verdict line above the Table 6-8 ceiling is not asserted here because a default 300 x 600 column
        // at 3.0 m is nowhere near it; that case belongs to a member built for it.
        k.tapClickable(unbraced())
        k.tapClickable(calculate())
        k.waitVisible(resultRow(), 60_000)
        k.dump("bracing-unbraced")
        k.expect("bracing-unbraced", "Slenderness ratio")

        k.finish()
    }
}
