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
 * The beams card gives a long value its share of the row, so a sentence wraps to words and not to glyphs.
 *
 * The defect this guards was photographed on the beams page: the result row was two unweighted children under
 * Arrangement.SpaceBetween, Compose measured the label first at its own width, and the value was handed what was left.
 * The deflection row's note and the engine's refusal for a face it did not design are both sentences, so the value
 * collapsed into one glyph per line down the card.
 *
 * The value here is the longest sentence the two reinforcement rows can carry: the ECP flexure refusal, 286
 * characters with the numbers in it, word for word what ECPBeam.calculateFlexureReinforcement returns at the
 * K > K_bal branch (the same sentence the harness on the engine side prints for a section at K = 0.1983 against
 * K_max = 0.1173). The label is long enough to take the row on its own, which is what the old shape let it do - a
 * short label measures the same few pixels either way and cannot show the squeeze.
 *
 * The value is found by its test tag on the unmerged tree, not by matching its text. A wrapped text node does not
 * present a whole sentence as one semantics string, so a text match is a shape the row does not have and the
 * assertions below never run; the tag is on the row's own value, and LabeledValueRow carries the same kind of tag
 * for the same reason.
 *
 * Three assertions, and the unweighted row fails all three: the value keeps at least half the row, it prints on more
 * than one line, and it averages more than one character a line. The line count is bounded rather than fixed to one
 * number, because the exact count depends on the font metrics the runtime resolves; the row this guards against
 * reports one line per character, so the bounds pin the defect without pinning a font. The measured numbers are
 * printed, so a run leaves them in the log.
 *
 * What this does not prove: Robolectric is not a device. It settles the layout arithmetic - which child is measured
 * against which width - and not the font metrics or the pixel width on a real screen.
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
    fun theLongestSentenceWrapsToWordsAndKeepsItsShareOfTheRow() {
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

        println(
            "BeamResultRowShareTest: row=${row}px value=${valueWidth}px lines=${layout.lineCount} " +
                "charsPerLine=${refusal.length / layout.lineCount} characters=${refusal.length}"
        )

        assertTrue(
            "the value took ${valueWidth}px of a ${row}px row: it was measured against the label's leftovers",
            valueWidth >= (row * 0.50f).toInt()
        )
        assertTrue(
            "the value printed on ${layout.lineCount} lines for ${refusal.length} characters",
            layout.lineCount in 2..40
        )
        assertTrue(
            "the value averaged ${refusal.length / layout.lineCount} characters a line, so it wrapped per glyph",
            refusal.length / layout.lineCount >= 8
        )
    }
}
