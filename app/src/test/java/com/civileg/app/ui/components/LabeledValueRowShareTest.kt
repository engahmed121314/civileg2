package com.civileg.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The result row splits its width before measuring, so a long value cannot squeeze the label.
 *
 * The defect this guards was photographed on the strip footing page: the label was the weighted child against an
 * unweighted value, a long value took the row, and the Arabic label collapsed to a few pixels and wrapped one glyph per
 * line down the edge. [LabeledValueRow] gives both sides a weight, so each is measured against its own share and
 * neither can collapse - and this is the assertion that keeps the next card from weighting a label against an
 * unweighted value.
 *
 * The label is deliberately long enough to need more than its share: a short label measures its own text and would
 * report the same few pixels whether or not it had a share, so it cannot show a squeeze. The value is one unbreakable
 * token, which is the worst case for the old shape - it cannot wrap, so it would take the whole row.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LabeledValueRowShareTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun aLongUnbreakableValueCannotSqueezeTheLabelBelowItsShare() {
        rule.setContent {
            MaterialTheme {
                Box(modifier = Modifier.width(320.dp)) {
                    LabeledValueRow(
                        label = "الحد الأدنى للتسليح الطولي في القاعدة المشتركة",
                        value = "1234567890123456789012345678901234567890",
                        modifier = Modifier.testTag("row")
                    )
                }
            }
        }
        val row = rule.onNodeWithTag("row").fetchSemanticsNode().size.width
        val label = rule.onNodeWithTag("label").fetchSemanticsNode().size.width
        assertTrue(
            "the label took ${label}px of a ${row}px row: the value was measured against the whole width",
            label >= (row * 0.40f).toInt()
        )
    }
}
