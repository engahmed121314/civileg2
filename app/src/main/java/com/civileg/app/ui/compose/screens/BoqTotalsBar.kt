// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.civileg.app.R
import com.civileg.app.domain.boq.BuildUpTotals
import java.util.Locale

/**
 * The totals, in one bar for both pages.
 *
 * The estimate tab and the build-up sheet add money up in the same place and show it the same way:
 * one subtotal per currency, a combined total only when there is one currency to print it in, and the
 * rows that are missing named by their gap. Neither page prints a figure in no currency, and neither
 * counts an unpriced row as a zero.
 */
@Composable
fun BoqTotalsBar(
    totals: BuildUpTotals?,
    arabic: Boolean,
    modifier: Modifier = Modifier,
    action: (@Composable RowScope.() -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (totals == null) {
                Text(stringResource(R.string.boqbu_empty), style = MaterialTheme.typography.bodySmall)
                return@Column
            }
            totals.subtotals.forEach { subtotal ->
                Text(
                    stringResource(R.string.boqbu_subtotal) + " " + subtotal.currency + ": " +
                        totalsMoney(subtotal.amount),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            val combined = totals.combined
            if (combined != null) {
                Text(
                    stringResource(R.string.boqbu_total) + ": " + totalsMoney(combined) + " " +
                        totals.currency.orEmpty(),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            } else {
                Text(
                    totals.block?.let { if (arabic) it.labelAr else it.labelEn }
                        ?: stringResource(R.string.boqbu_total_none),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Text(
                stringResource(R.string.boqbu_unpriced_count, totals.unpricedCount) + " · " +
                    stringResource(R.string.boqbu_priced_not_measured_count, totals.pricedNotMeasuredCount),
                style = MaterialTheme.typography.labelSmall
            )
            if (totals.gaps.isNotEmpty()) {
                Text(
                    stringResource(R.string.boqbu_gaps) + ": " +
                        totals.gaps.joinToString(", ") { gap ->
                            (if (arabic) gap.kind.labelAr else gap.kind.labelEn) + " (" + gap.count + ")"
                        },
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
        action?.let { it() }
    }
}

/** Money always carries its two decimals, so a column of figures lines up and reads as money. */
private fun totalsMoney(value: Double): String = String.format(Locale.US, "%.2f", value)
