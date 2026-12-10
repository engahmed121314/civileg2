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
import androidx.compose.material.icons.filled.Info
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
import com.civileg.app.domain.calculations.InputGuard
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
    title: String = "Bar Bending Schedule"
) {
    if (entries.isEmpty()) return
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
                    Cell("Ø${entry.diameter}", 0.6f)
                    Cell("%02d".format(entry.shapeCode), 0.5f)
                    Cell("${entry.count}", 0.5f, TextAlign.Center)
                    Cell("${format(entry.totalLengthPerBar / 1000.0)} m", 0.9f, TextAlign.Center)
                    Cell("${format(entry.totalWeightKg)} kg", 1.0f)
                }
            }
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 4.dp),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                AppText(if (isArabicUi()) stringResource(R.string.bx_total) else "Total", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                AppText(
                    "${format(totalWeight)} kg",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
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

/**
 * The schedule a page could not issue, and the input that stopped it.
 *
 * A missing table with no sentence reads as a page with nothing to show; this reads as a takeoff that refused. The
 * reason comes from the exception the generator threw: an [InputGuard.InputRefusal] carries a rule code and the field
 * key, and this card turns those into the reader's own language, so the engine stays locale-free and the Arabic page
 * reads Arabic. Anything else falls back to the exception's own message.
 *
 * Neutral, not red: a refusal because a field is empty is the user not having finished entering data, and the fix is in
 * their hands. Red is for a design that failed a code check.
 */
@Composable
fun BbsNotIssuedCard(
    memberMark: String,
    throwable: Throwable?,
    modifier: Modifier = Modifier
) {
    if (throwable == null) return
    BbsNotIssuedCard(memberMark, refusalSentence(throwable), modifier)
}

/** The same card for a state that is not an exception: a schedule the page withheld, said in its own words. */
@Composable
fun BbsNotIssuedCard(
    memberMark: String,
    reason: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                AppText(
                    text = stringResource(R.string.bbs_refused_title, memberMark),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            AppText(text = reason, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** One sentence for the refusal, in the reader's language where the engine gave a code. */
@Composable
private fun refusalSentence(throwable: Throwable): String = when (throwable) {
    is InputGuard.InputRefusal -> {
        val field = inputFieldLabel(throwable.field)
        when (throwable.rule) {
            InputGuard.Rule.NOT_POSITIVE -> stringResource(R.string.input_refused_not_positive, field)
            InputGuard.Rule.NON_NEGATIVE -> stringResource(R.string.input_refused_non_negative, field)
            InputGuard.Rule.OUT_OF_RANGE -> stringResource(R.string.input_refused_out_of_range, field)
            else -> stringResource(R.string.input_refused_required, field)
        }
    }
    else -> throwable.message ?: throwable.javaClass.simpleName
}

/**
 * The field key the engine refused, as the reader sees it. A key with no label yet is printed as the engine names it:
 * that is honest but untranslated, so a page that starts refusing on a new field adds its label here in the same commit.
 */
@Composable
private fun inputFieldLabel(field: String): String = when (field) {
    "pileDiameter" -> stringResource(R.string.field_pile_diameter)
    "pileLength" -> stringResource(R.string.field_pile_length)
    "pileCover" -> stringResource(R.string.field_pile_cover)
    "capCover" -> stringResource(R.string.field_cap_cover)
    "longitudinalBars" -> stringResource(R.string.field_longitudinal_bars)
    "longitudinalDiameter" -> stringResource(R.string.field_longitudinal_diameter)
    "tiesDiameter" -> stringResource(R.string.field_ties_diameter)
    "tiesSpacing" -> stringResource(R.string.field_ties_spacing)
    "capBars" -> stringResource(R.string.field_cap_bars)
    "capDiameter" -> stringResource(R.string.field_cap_diameter)
    "capWidth" -> stringResource(R.string.field_cap_width)
    "capLength" -> stringResource(R.string.field_cap_length)
    "distance" -> stringResource(R.string.field_strap_distance)
    "footing1Length" -> stringResource(R.string.field_footing_length)
    "panelLength" -> stringResource(R.string.field_panel_length)
    "panelWidth" -> stringResource(R.string.field_panel_width)
    "cover" -> stringResource(R.string.field_cover)
    "mainDiameter" -> stringResource(R.string.field_main_diameter)
    "mainSpacing" -> stringResource(R.string.field_main_spacing)
    "secondaryDiameter" -> stringResource(R.string.field_secondary_diameter)
    "secondarySpacing" -> stringResource(R.string.field_secondary_spacing)
    "wallLength" -> stringResource(R.string.field_wall_length)
    "wallHeight" -> stringResource(R.string.field_wall_height)
    "stemThickness" -> stringResource(R.string.field_stem_thickness)
    "baseWidth" -> stringResource(R.string.field_base_width)
    "stemDiameter" -> stringResource(R.string.field_stem_diameter)
    else -> field
}
