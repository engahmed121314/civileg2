package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.civileg.app.R
import com.civileg.app.domain.plan2d.MemberDesign
import com.civileg.app.domain.plan2d.MemberDesignStore
import com.civileg.app.domain.plan2d.PlanLoadPath
import com.civileg.app.ui.components.AppText
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * The beams of the plan, each showing the design the beam page saved for it.
 *
 * The plan computes no beam: this card reads the store and prints what the page wrote. A beam with no entry
 * says it has no design yet, which is not the same sentence as a beam that was designed and failed a check -
 * and a beam whose design was incomplete says which inputs it was waiting for.
 */
@Composable
fun PlanMemberCard(
    beams: List<PlanLoadPath.BeamRow>,
    designs: Map<String, MemberDesignStore.Entry>,
    keyOf: (PlanLoadPath.BeamRow) -> String,
    onOpenMember: (PlanLoadPath.BeamRow) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AppText(
                stringResource(R.string.plan_member_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            AppText(
                stringResource(R.string.plan_member_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (beams.isEmpty()) {
                AppText(stringResource(R.string.plan_member_empty), style = MaterialTheme.typography.bodyMedium)
            }
            beams.forEach { beam ->
                val entry = designs[keyOf(beam)]
                HorizontalDivider()
                Row(modifier = Modifier.fillMaxWidth()) {
                    AppText(
                        stringResource(R.string.plan_member_row, beam.mark, fmt1(beam.lengthMm / 1000.0)),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    AppText(
                        stringResource(verdictLabel(entry?.result?.verdict)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                // Only a design that exists has numbers to print. A refusal prints its missing inputs, and a
                // beam nobody designed prints nothing but the sentence above.
                entry?.result?.let { r ->
                    val numbers = listOfNotNull(
                        r.utilization?.let { stringResource(R.string.plan_member_ratio, fmt2(it)) },
                        r.steelKg?.let { stringResource(R.string.plan_member_steel, fmt1(it)) },
                        r.concreteM3?.let { stringResource(R.string.plan_member_concrete, fmt2(it)) }
                    )
                    if (numbers.isNotEmpty()) {
                        AppText(
                            numbers.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    r.reason?.takeIf { it.isNotBlank() }?.let {
                        AppText(
                            stringResource(R.string.plan_member_incomplete_reason, it),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (entry.designedAtMs > 0L) {
                        val when_ = remember(entry.designedAtMs) {
                            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                .format(Date(entry.designedAtMs))
                        }
                        AppText(
                            stringResource(R.string.plan_member_saved, when_),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                TextButton(onClick = { onOpenMember(beam) }) {
                    AppText(
                        stringResource(R.string.plan_member_open),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

private fun verdictLabel(verdict: MemberDesign.Verdict?): Int = when (verdict) {
    null, MemberDesign.Verdict.NOT_DESIGNED -> R.string.plan_member_not_designed
    MemberDesign.Verdict.DESIGNED_SAFE -> R.string.plan_member_designed_safe
    MemberDesign.Verdict.DESIGNED_UNSAFE -> R.string.plan_member_designed_unsafe
    MemberDesign.Verdict.DESIGNED_INCOMPLETE -> R.string.plan_member_designed_incomplete
}

private fun fmt1(v: Double): String = String.format(Locale.US, "%.1f", v)
private fun fmt2(v: Double): String = String.format(Locale.US, "%.2f", v)
