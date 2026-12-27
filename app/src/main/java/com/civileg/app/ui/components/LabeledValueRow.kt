// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * A label and its value on one line, each given a share of the width so neither can be squeezed to nothing.
 *
 * The row this replaces gave the label `weight(1f)` and left the value unweighted. Compose measures an unweighted
 * child at its own width first and hands the weighted child what is left, so a value long enough to want the whole
 * row left the label a few pixels - and a label at a few pixels wraps one glyph per line down the edge. That is what
 * a strip footing result card did on a device: the short-valued rows read correctly and the rows whose value was long
 * (an end-pressure row joining three columns into one string) collapsed into a column of isolated characters.
 *
 * Both children are weighted here, so the split is decided before anything is measured, and a value too long for its
 * share wraps inside it rather than taking the label's width. A short value leaves the space empty instead of giving
 * it to the label: a row whose label drifts across the card when the number is short is the same defect seen from the
 * other side.
 *
 * The shares are deliberately not equal: a label is a name and a value is the thing being read, and a name that gets
 * half the row forces a two-line value on every row of a card.
 */
@Composable
fun LabeledValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    labelShare: Float = 0.45f,
    valueShare: Float = 0.55f
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AppText(
            label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(labelShare)
        )
        AppText(
            value,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(valueShare)
        )
    }
}
