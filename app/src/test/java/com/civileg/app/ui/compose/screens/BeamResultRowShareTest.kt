package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The beams card gives a long value its share of the row instead of the label's leftovers, whatever the value says.
 *
 * The defect this guards was photographed on the beams page: the result row was two unweighted children under
 * Arrangement.SpaceBetween, Compose measured the label first at its own width, and the value was handed what was left.
 * A value that is a sentence - the deflection row's note, and the engine's refusal for a face it did not design -
 * collapsed into one glyph per line down the card.
 *
 * What this measures is the share, not the wrapping. [BeamResultRow] gives the label 0.45 of the row and the value
 * 0.55, and the split is decided before anything is measured, so the value's width is 0.55 of the row for any text.
 * That is why the case loops: the family is every value these rows carry, from the longest sentence the engines write
 * to a two-word bar callout, and a layout that only holds for one of them is the defect wearing a fix. Each string's
 * share is printed, so a run leaves the whole set in the log.
 *
 * The band is 0.45 to 0.65 rather than a floor, because the row without the weights fails it from both sides: with
 * real glyph metrics the label takes most of the row and the value is a sliver, and with the stub metrics this
 * harness resolves the label measures almost nothing and the value takes the whole row. A floor would pass that
 * second case; the band does not, and it holds for a short value for the same reason it holds for a long one.
 *
 * The line count and the characters a line are printed and not asserted, deliberately: Robolectric's glyph metrics
 * are stubs, so a long sentence measures a few pixels and fits one line in any box, and a line-count assertion here
 * would be measuring the font stub rather than the row. Wrapping cannot be proved off a device; that step is a
 * screen. What is proved here is which child is measured against which width.
 *
 * The value is found by its test tag on the unmerged tree, not by matching its text: a wrapped text node does not
 * present a whole sentence as one semantics string, and a text match is a shape the row does not have. The label is
 * long enough to take the row on its own, which is what the old shape let it do.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BeamResultRowShareTest {

    @get:Rule
    val rule = createComposeRule()

    /** Every shape a value on these rows takes, longest first. */
    private val values = listOf(
        // The ECP flexure refusal, word for word what ECPBeam returns at the K > K_bal branch.
        "Section needs compression steel: K = 0.1983 is over the singly reinforced limit K_max = 0.1173 " +
            "at fcu = 30 N/mm2 and fy = 500 N/mm2 (ECP 203 4-2-1-2-د, Table 4-1 and Eq 4-4). No steel is " +
            "issued for this row: the design needs a doubly reinforced section, which this path does not design.",
        // BeamBarLayout's row-count problem, the longest refusal the bar layout writes.
        "14 bars of dia 25 mm need 3 rows at 5 per row; at most 2 rows are allowed (the design reference). " +
            "Use fewer, larger bars or widen the section.",
        // beam_deflection_not_run, English and Arabic: the row that was photographed wrapping one glyph per line.
        "not run: the span/depth table does not apply to this member, a computed deflection is required",
        "لم يُفحص: جدول النسبة بين البحر والعمق لا ينطبق على هذا العنصر، ويلزم حساب الترخيم",
        // A stirrup callout: the shortest value the row carries, and the one a floor would let through.
        "2-leg Ø10 @ 200 mm"
    )

    /** The value the row is showing. setContent may only be called once per test, so the loop drives this. */
    private val shown = mutableStateOf(values.first())

    /**
     * Reads the value's text layout through the accessibility action, the way AppTextTest reads one.
     *
     * Not through the semantics configuration: getOrNull on SemanticsConfiguration is not on this Compose version's
     * unit-test surface, and CI said so on 0138 ("Unresolved reference 'getOrNull' on receiver of type
     * 'SemanticsConfiguration'"). The action is the supported route and it is the one the rest of this suite uses.
     */
    private fun layoutOfValue(): TextLayoutResult {
        var captured: TextLayoutResult? = null
        rule.onNodeWithTag("resultRowValue", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action ->
                val layouts = mutableListOf<TextLayoutResult>()
                action(layouts)
                captured = layouts.firstOrNull()
            }
        return captured ?: throw AssertionError("the value node carries no TextLayoutResult, so nothing was measured")
    }

    @Test
    fun everyValueKeepsItsShareOfTheRowWhenTheLabelIsLong() {
        rule.setContent {
            MaterialTheme {
                Box(modifier = Modifier.width(360.dp)) {
                    BeamResultRow("التسليح العلوي للكمرة الكابولية عند وجه الدعم", shown.value)
                }
            }
        }

        for (value in values) {
            rule.runOnIdle { shown.value = value }
            rule.waitForIdle()

            val row = rule.onRoot().fetchSemanticsNode().size.width
            val node = rule.onNodeWithTag("resultRowValue", useUnmergedTree = true).fetchSemanticsNode()
            val valueWidth = node.size.width
            val layout = layoutOfValue()

            val share = valueWidth.toFloat() / row.toFloat()
            println(
                "BeamResultRowShareTest: characters=${value.length} row=${row}px value=${valueWidth}px " +
                    "share=${"%.3f".format(share)} lines=${layout.lineCount} " +
                    "charsPerLine=${value.length / layout.lineCount} (lines and characters are diagnostics)"
            )

            assertTrue(
                "a ${value.length}-character value took ${valueWidth}px of a ${row}px row " +
                    "(share ${"%.3f".format(share)}): the row wants about 0.55, and the unweighted row gives a sliver " +
                    "when the label is measured first and the whole row when the metrics are stubs",
                share in 0.45f..0.65f
            )
        }
    }
}
