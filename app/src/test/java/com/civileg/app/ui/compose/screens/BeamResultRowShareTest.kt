package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The beams card gives a long value its share of the row instead of the label's leftovers.
 *
 * The defect this guards was photographed on the beams page: the result row was two unweighted children under
 * Arrangement.SpaceBetween, Compose measured the label first at its own width, and the value was handed what was left.
 * A value that is a sentence - the deflection row's note, and the engine's refusal for a face it did not design -
 * collapsed into one glyph per line down the card.
 *
 * What this measures is the share, not the wrapping. [ResultRow] gives the label 0.45 of the row and the value 0.55,
 * and the split is decided before anything is measured, so the value's width is 0.55 of the row whatever the text is.
 * The assertion is a band around that share rather than a floor, because the row without the weights fails it from
 * both sides: with real glyph metrics the label takes most of the row and the value is a sliver, and with the stub
 * metrics this harness resolves the label measures almost nothing and the value takes the whole row. A floor would
 * pass that second case; the band does not.
 *
 * The line count and the characters a line are printed and not asserted, deliberately: Robolectric's glyph metrics
 * are stubs, so 286 characters measure a few pixels and fit one line in any box, and a line-count assertion here
 * would be measuring the font stub rather than the row. Wrapping cannot be proved off a device; that step is a
 * screen. What is proved here is which child is measured against which width, which is the change this guards.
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

    private val refusal =
        "Section needs compression steel: K = 0.1983 is over the singly reinforced limit K_max = 0.1173 " +
            "at fcu = 30 N/mm2 and fy = 500 N/mm2 (ECP 203 4-2-1-2-د, Table 4-1 and Eq 4-4). No steel is " +
            "issued for this row: the design needs a doubly reinforced section, which this path does not design."

    @Test
    fun theValueKeepsItsShareOfTheRowWhenTheLabelIsLong() {
        rule.setContent {
            MaterialTheme {
                Box(modifier = Modifier.width(360.dp)) {
                    BeamResultRow("التسليح العلوي للكمرة الكابولية عند وجه الدعم", refusal)
                }
            }
        }

        val row = rule.onRoot().fetchSemanticsNode().size.width
        val node = rule.onNodeWithTag("resultRowValue", useUnmergedTree = true).fetchSemanticsNode()
        val valueWidth = node.size.width
        val layouts = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
        val layout = layouts.firstOrNull()
            ?: throw AssertionError("the value node carries no TextLayoutResult, so nothing was measured")

        val share = valueWidth.toFloat() / row.toFloat()
        println(
            "BeamResultRowShareTest: row=${row}px value=${valueWidth}px share=${"%.3f".format(share)} " +
                "lines=${layout.lineCount} charsPerLine=${refusal.length / layout.lineCount} " +
                "characters=${refusal.length} (lines and characters are diagnostics, not assertions)"
        )

        assertTrue(
            "the value took ${valueWidth}px of a ${row}px row (share ${"%.3f".format(share)}): the row wants about " +
                "0.55, and the unweighted row gives a sliver when the label is measured first and the whole row when " +
                "the metrics are stubs",
            share in 0.45f..0.65f
        )
    }
}
