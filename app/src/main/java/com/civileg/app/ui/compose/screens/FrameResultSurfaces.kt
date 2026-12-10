package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.civileg.app.R
import com.civileg.app.domain.frameview.FrameResultView
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.components.AppTextRole

/**
 * The two table surfaces: reactions and the check.
 *
 * Both print only what FrameResultViews read off the analysis. A row whose ratio the engine did not produce prints the
 * engine's own "no verdict" reason, and a member the engine did not design is listed by name under the table rather than
 * being left out, so a short table can never read as a complete check.
 */

@Composable
fun FrameReactionTable(view: FrameResultView, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Surface(
        modifier = modifier.fillMaxSize().padding(8.dp),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        if (!view.drawable) {
            Text(
                text = view.unavailableReason ?: context.getString(R.string.frame_result_no_scale),
                fontSize = 12.sp,
                modifier = Modifier.padding(12.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return@Surface
        }
        Column(modifier = Modifier.fillMaxSize().padding(10.dp)) {
            Text(
                text = context.getString(R.string.frame_reactions),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (view.combination.isBlank()) {
                    context.getString(R.string.frame_result_base_solve)
                } else {
                    view.combination
                },
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp)) {
                HeaderCell(context.getString(R.string.frame_result_col_node), 0.6f)
                HeaderCell("Fx (kN)", 1f)
                HeaderCell("Fy (kN)", 1f)
                HeaderCell("Mz (kN.m)", 1f)
            }
            Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                for (row in view.reactions) {
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
                        BodyCell("${row.nodeId}", 0.6f)
                        BodyCell(formatComputed(row.fx), 1f)
                        BodyCell(formatComputed(row.fy), 1f)
                        BodyCell(formatComputed(row.mz), 1f)
                    }
                }
                // The sum is computed from the rows above; it is the equilibrium the reader would otherwise do by hand.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .padding(vertical = 2.dp)
                ) {
                    BodyCell(context.getString(R.string.frame_result_sum), 0.6f)
                    BodyCell(formatComputed(view.reactions.sumOf { it.fx }), 1f)
                    BodyCell(formatComputed(view.reactions.sumOf { it.fy }), 1f)
                    BodyCell(formatComputed(view.reactions.sumOf { it.mz }), 1f)
                }
            }
        }
    }
}

@Composable
fun FrameCheckTable(view: FrameResultView, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Surface(
        modifier = modifier.fillMaxSize().padding(8.dp),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        if (!view.drawable) {
            Text(
                text = view.unavailableReason ?: context.getString(R.string.frame_result_no_scale),
                fontSize = 12.sp,
                modifier = Modifier.padding(12.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return@Surface
        }
        Column(modifier = Modifier.fillMaxSize().padding(10.dp)) {
            Text(
                text = context.getString(R.string.frame_result_check_title),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            // The diagrams are the solve's own forces; these rows are read from the load envelope, and each row names the
            // combination that governed it. Saying which is which is the whole point of the line.
            // Where the numbers came from, stated per table rather than assumed: envelope, base solve, or a mix.
            val fromEnvelope = view.utilisations.count { it.fromEnvelope }
            val sourceLine = when {
                view.utilisations.isEmpty() -> R.string.frame_result_check_source_base
                fromEnvelope == view.utilisations.size -> R.string.frame_result_check_source_envelope
                fromEnvelope == 0 -> R.string.frame_result_check_source_base
                else -> R.string.frame_result_check_source_mixed
            }
            Text(
                text = context.getString(sourceLine),
                fontSize = 9.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = if (view.combination.isBlank()) {
                    context.getString(R.string.frame_result_base_solve)
                } else {
                    view.combination
                },
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp)) {
                HeaderCell(context.getString(R.string.frame_result_col_member), 0.6f)
                HeaderCell(context.getString(R.string.frame_result_col_utilisation), 1f)
                HeaderCell(context.getString(R.string.frame_result_col_verdict), 1f)
            }
            Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                for (row in view.utilisations) {
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
                        BodyCell("${row.memberId}", 0.6f)
                        BodyCell(if (row.utilisation.isNaN()) "—" else formatComputed(row.utilisation), 1f)
                        BodyCell(
                            text = when {
                                row.utilisation.isNaN() -> context.getString(R.string.frame_result_verdict_none)
                                row.safe -> context.getString(R.string.frame_result_verdict_safe)
                                else -> context.getString(R.string.frame_result_verdict_unsafe)
                            },
                            1f,
                            colour = when {
                                row.utilisation.isNaN() -> MaterialTheme.colorScheme.onSurfaceVariant
                                row.safe -> Color(0xFF2E7D32)
                                else -> Color(0xFFC62828)
                            }
                        )
                    }
                    // The basis is the engine's own words for how the ratio was reached.
                    Text(
                        text = row.basis,
                        fontSize = 9.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 2.dp, bottom = 3.dp)
                    )
                }
                if (view.notEvaluated.isNotEmpty()) {
                    Text(
                        text = context.getString(R.string.frame_result_not_evaluated),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                    )
                    for (entry in view.notEvaluated) {
                        Text(
                            text = entry,
                            fontSize = 9.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.HeaderCell(text: String, weight: Float) {
    Text(
        text = text,
        fontSize = 9.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.weight(weight),
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.BodyCell(
    text: String,
    weight: Float,
    colour: Color = Color.Unspecified
) {
    Text(
        text = text,
        fontSize = 10.sp,
        modifier = Modifier.weight(weight),
        color = if (colour == Color.Unspecified) MaterialTheme.colorScheme.onSurface else colour
    )
}

/**
 * The values table: one row per member, the extremes the drawn views paint, under the combination they were computed for.
 *
 * The combination line is the point of the surface. The page solves per combination and shows whichever one is selected,
 * so a table of numbers with no case on it cannot be checked against anything - the same table would look identical under
 * every combination. A component the engine produced no points for prints as not drawn, never as a zero.
 */
@Composable
fun FrameValuesTable(view: FrameResultView, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Surface(
        modifier = modifier.fillMaxSize().padding(8.dp),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        if (!view.drawable) {
            AppText(
                text = view.unavailableReason ?: context.getString(R.string.frame_result_no_scale),
                role = AppTextRole.Body,
                modifier = Modifier.padding(12.dp)
            )
            return@Surface
        }
        Column(modifier = Modifier.fillMaxSize().padding(10.dp)) {
            AppText(text = context.getString(R.string.frame_values_title), role = AppTextRole.Title)
            AppText(
                text = if (view.combination.isBlank()) {
                    context.getString(R.string.frame_result_base_solve)
                } else {
                    view.combination
                },
                role = AppTextRole.Caption
            )
            Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    AppText("member", role = AppTextRole.Caption, modifier = Modifier.width(60.dp))
                    AppText("M kN.m", role = AppTextRole.Caption, modifier = Modifier.weight(1f))
                    AppText("V kN", role = AppTextRole.Caption, modifier = Modifier.weight(1f))
                    AppText("N kN", role = AppTextRole.Caption, modifier = Modifier.weight(1f))
                }
                Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    for (row in view.valueRows) {
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            AppText("${row.memberId}", role = AppTextRole.Result, modifier = Modifier.width(60.dp))
                            AppText(valueText(row.momentKnM), role = AppTextRole.Result, modifier = Modifier.weight(1f))
                            AppText(valueText(row.shearKn), role = AppTextRole.Result, modifier = Modifier.weight(1f))
                            AppText(valueText(row.axialKn), role = AppTextRole.Result, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            if (view.notDrawn.isNotEmpty()) {
                AppText(
                    text = "not drawn: " + view.notDrawn.joinToString(", ") { "member $it" },
                    role = AppTextRole.Caption,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        }
    }
}

/** A computed extreme as the table prints it: no number is printed for a component the engine did not produce. */
private fun valueText(v: Double): String =
    if (!v.isFinite()) "not drawn" else if (kotlin.math.abs(v) < 0.005) "0" else "%.2f".format(v)
