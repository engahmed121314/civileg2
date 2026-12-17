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
import com.civileg.app.domain.plan2d.PlanMemberRows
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
    /** The beams the take-down derived, or null when it has not run - a different sentence from an empty plan. */
    beams: List<PlanLoadPath.BeamRow>?,
    designs: Map<String, MemberDesign.Stored>,
    keyOf: (PlanLoadPath.BeamRow) -> String,
    /** The inputs the plan derives for a beam now, so a design made on other inputs can be called out. */
    fingerprintOf: (PlanLoadPath.BeamRow) -> MemberDesign.Fingerprint?,
    onOpenMember: (PlanLoadPath.BeamRow) -> Unit,
    modifier: Modifier = Modifier
) {
    // The rows are built in the domain, where the four states, the "no numbers without a design" rule and the
    // stale comparison are tested; this composable only formats what it is handed.
    //
    // Rebuilt every recomposition rather than remembered: the inputs can change without the beam list changing -
    // a code change moves no load and no section - and a remembered row would then keep saying the design is
    // current. Fifty-one rows of arithmetic is cheaper than a stale verdict.
    val rows = PlanMemberRows.build(beams.orEmpty(), designs, keyOf, fingerprintOf)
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
            if (beams == null) {
                // The take-down has not run, so there is no member to open: saying "no beams" would blame the
                // plan for an input the page is still waiting for.
                AppText(stringResource(R.string.plan_member_no_takedown), style = MaterialTheme.typography.bodyMedium)
            } else if (rows.isEmpty()) {
                AppText(stringResource(R.string.plan_member_empty), style = MaterialTheme.typography.bodyMedium)
            }
            beams.orEmpty().zip(rows).forEach { (beam, row) ->
                HorizontalDivider()
                Row(modifier = Modifier.fillMaxWidth()) {
                    AppText(
                        stringResource(R.string.plan_member_row, row.mark, fmt1(row.spanM)),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    AppText(
                        stringResource(verdictLabel(row.verdict)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                // Only a design that exists has numbers to print. A refusal prints its missing inputs, and a
                // beam nobody designed prints nothing but the sentence above.
                if (row.hasNumbers) {
                    val numbers = listOfNotNull(
                        row.utilization?.let { stringResource(R.string.plan_member_ratio, fmt2(it)) },
                        row.steelKg?.let { stringResource(R.string.plan_member_steel, fmt1(it)) },
                        row.concreteM3?.let { stringResource(R.string.plan_member_concrete, fmt2(it)) }
                    )
                    if (numbers.isNotEmpty()) {
                        AppText(
                            numbers.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                // A design made on other inputs is still shown - it is the page's answer - but it is never
                // presented as an answer to what the plan asks now.
                val stored = row.fingerprint
                val current = row.currentFingerprint
                if (row.stale && stored != null && current != null) {
                    AppText(
                        stringResource(
                            R.string.plan_member_stale,
                            fmt2(stored.deadKn), fmt2(stored.liveKn),
                            fmt0(stored.widthMm), fmt0(stored.depthMm), stored.code,
                            fmt2(current.deadKn), fmt2(current.liveKn),
                            fmt0(current.widthMm), fmt0(current.depthMm), current.code
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                row.reason?.let { reason ->
                    AppText(
                        stringResource(R.string.plan_member_incomplete_reason, reason),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val stamp = row.designedAtMs
                if (stamp != null && stamp > 0L) {
                    val when_ = remember(stamp) {
                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(stamp))
                    }
                    AppText(
                        stringResource(R.string.plan_member_saved, when_),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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

private fun verdictLabel(verdict: MemberDesign.Verdict): Int = when (verdict) {
    MemberDesign.Verdict.NOT_DESIGNED -> R.string.plan_member_not_designed
    MemberDesign.Verdict.DESIGNED_SAFE -> R.string.plan_member_designed_safe
    MemberDesign.Verdict.DESIGNED_UNSAFE -> R.string.plan_member_designed_unsafe
    MemberDesign.Verdict.DESIGNED_INCOMPLETE -> R.string.plan_member_designed_incomplete
}

private fun fmt0(v: Double): String = String.format(Locale.US, "%.0f", v)
private fun fmt1(v: Double): String = String.format(Locale.US, "%.1f", v)
private fun fmt2(v: Double): String = String.format(Locale.US, "%.2f", v)
