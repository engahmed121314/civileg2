package com.civileg.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNode
import org.junit.Rule
import org.junit.Test

/**
 * A failed column design must leave the failed field on the page. Sequence: design with auto-optimise on, turn it
 * off in the rebar card (the bar count stays empty), edit the width (that clears the result), press Design.
 *
 * Before the card rule (shown when a result exists OR manual bars are on) the rebar card was inside the result
 * block, so the summary counted an error on a field that was not on the page and the scroll went nowhere. The
 * first assertion (the summary exists) holds on that code, so the test fails on the second one: the field the
 * message points at is not displayed. The scroll is the page's own: a failed Design scrolls to the first bad field,
 * so nothing here scrolls by hand; the test does not call toTop or scroll before it asserts.
 *
 * Instrumented, not run in this environment.
 */
class ColumnRebarCardUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "column-rebar-card") }

    @Test fun aFailedManualBarFieldIsOnThePageAfterTheResultIsCleared() {
        k.open("home_column_biaxial")
        k.step("rebar-card-stays") {
            k.setField("Width (t) mm", "300"); k.setField("Depth (t) mm", "300")
            k.setField("Column Height (m)", "3.0"); k.setField("Dead Load D (kN)", "350"); k.setField("Live Load L (kN)", "350")
            k.tapClickable(k.L("Design Column Now"))
            k.waitVisible(k.L("Custom Rebar"))
            k.tapClickable(k.L("Custom Rebar"))           // auto-optimise off; bar count stays empty
            k.setField("Width (t) mm", "310")              // clears the result
            k.tapClickable(k.L("Design Column Now"))      // fails: manual bars required
            rule.waitForIdle()
            rule.onNodeWithTag("form_error_summary").assertExists()     // holds on the old code too
            rule.onNode(k.L("Number of Bars")).assertIsDisplayed()      // the field the message points at
            rule.onNode(k.L("Custom Rebar")).assertIsDisplayed()
        }
    }
}
