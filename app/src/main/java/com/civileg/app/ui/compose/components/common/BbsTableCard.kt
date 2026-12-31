package com.civileg.app.ui.compose.components.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.civileg.app.ui.components.AppText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.civileg.app.domain.calculations.utils.BbsEntry
import androidx.compose.ui.res.stringResource
import com.civileg.app.R
import java.util.Locale

/**
 * On-screen Bar Bending Schedule shared by the element screens. Entries come straight from
 * [com.civileg.app.domain.calculations.utils.BbsGenerator], so the table and the exported BBS use one source.
 */
@Composable
fun BbsTableCard(
    entries: List<BbsEntry>,
    modifier: Modifier = Modifier,
    title: String = "Bar Bending Schedule",
    /**
     * The schedule does not list every bar group the design holds, so its total is a partial figure.
     *
     * Said in the label rather than in a sentence under the table: the design screens carry numbers, and the note
     * that names the missing group belongs in the PDF.
     */
    totalIsPartial: Boolean = false,
    /**
     * Why this page has no schedule, when it has none: printed where the table would be. A card that simply does not
     * appear reads as a design that needed no bars, and a reader cannot tell that from an engine that refused to issue
     * one. The tank's circular case is where the two were indistinguishable.
     */
    noneWhy: String? = null,
    /**
     * What the partial total leaves out, when [totalIsPartial] is set: the group's name and its bar. "Partial" is a
     * label; this is the reason, and the engineer reading the page is the one who needs it. The PDF prints the same
     * sentence from the same list.
     */
    partialWhy: String? = null
) {
    if (entries.isEmpty()) {
        if (noneWhy != null) {
            Card(
                modifier = modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.ListAlt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        AppText(
                            text = title,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    AppText(
                        text = noneWhy,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        return
    }
    val totalWeight = entries.sumOf { it.totalWeightKg }
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.ListAlt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                AppText(
                    text = title,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            HeaderRow()
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 4.dp),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)
            )
            entries.forEach { entry ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Cell(entry.barMark, 0.5f, TextAlign.Start)
                    // A saved bar outside the current catalog keeps its diameter and carries a star; the note under
                    // the table says what the star means, in the app's language, once rather than on every row.
                    Cell("Ø${entry.diameter}" + if (entry.catalogMarker != null) " *" else "", 0.6f)
                    Cell("%02d".format(entry.shapeCode), 0.5f)
                    Cell("${entry.count}", 0.5f, TextAlign.Center)
                    Cell("${format(entry.totalLengthPerBar / 1000.0)} m", 0.9f, TextAlign.Center)
                    Cell("${format(entry.totalWeightKg)} kg", 1.0f)
                }
            }
            val catalogNote = entries.mapNotNull { it.catalogMarker }.firstOrNull()
            if (catalogNote != null) {
                AppText(
                    text = "* $catalogNote",
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
                Spacer(modifier = Modifier.height(4.dp))
            }
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 4.dp),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                AppText(
                    when {
                        totalIsPartial -> stringResource(R.string.bx_total_partial)
                        isArabicUi() -> stringResource(R.string.bx_total)
                        else -> "Total"
                    },
                    fontSize = 12.sp, fontWeight = FontWeight.Bold
                )
                AppText(
                    "${format(totalWeight)} kg",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (totalIsPartial && partialWhy != null) {
                Spacer(modifier = Modifier.height(6.dp))
                AppText(
                    text = partialWhy,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun HeaderRow() {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val ar = isArabicUi()
        Cell(if (ar) stringResource(R.string.bx_h_bar) else "Bar", 0.5f, TextAlign.Start, bold = true)
        Cell("Ø", 0.6f, bold = true)
        Cell(if (ar) stringResource(R.string.bx_h_shape) else "Shape", 0.5f, bold = true)
        Cell(if (ar) stringResource(R.string.bx_h_qty) else "Qty", 0.5f, TextAlign.Center, bold = true)
        Cell(if (ar) stringResource(R.string.bx_h_len) else "Length", 0.9f, TextAlign.Center, bold = true)
        Cell(if (ar) stringResource(R.string.bx_h_wt) else "Weight", 1.0f, bold = true)
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Cell(
    text: String,
    weight: Float,
    align: TextAlign = TextAlign.End,
    bold: Boolean = false
) {
    AppText(
        text = text,
        modifier = Modifier.weight(weight),
        fontSize = 11.sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        textAlign = align
    )
}

private fun format(value: Double): String = String.format(Locale.US, "%.2f", value)
