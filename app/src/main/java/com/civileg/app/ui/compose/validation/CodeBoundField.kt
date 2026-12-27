// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.validation

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.civileg.app.R
import com.civileg.app.domain.validation.CodeBound
import com.civileg.app.domain.validation.FieldIssue
import com.civileg.app.domain.validation.FormValidator
import com.civileg.app.domain.validation.IssueCode
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.compose.components.DesignInputField
import com.civileg.app.ui.theme.AppFontSize
import java.util.Locale

/**
 * One input the code bounds, built to the shape Ahmed set on 7 December: a choice of the values the code allows,
 * and an entry that carries its own lower and upper limit, with the clause and the printed page on the screen
 * rather than in a validation message that appears after the fact.
 *
 * The rule this control enforces is the whole reason it exists: a value outside the bound is REFUSED at the field,
 * with the clause as the reason, and it is never moved to the nearest allowed value. A silent clamp is a design the
 * engineer did not ask for, and this page would then design on a number he never typed.
 *
 * [bound] null is not an error state: it is the honest state for a field no held code bounds. The control then shows
 * a plain entry with [unboundedReason] under it, so an unbounded field looks different from a bounded one and says
 * why it is free instead of being given a plausible-looking limit.
 */
@Composable
fun CodeBoundedNumberField(
    form: FormValidationState,
    id: String,
    value: String,
    label: String,
    bound: CodeBound?,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    step: Double? = null,
    unboundedReason: String? = null
) {
    if (bound == null) {
        Column(modifier = modifier.fillMaxWidth()) {
            ValidatedNumberField(form, id, value, label, onValueChange, Modifier.fillMaxWidth())
            if (unboundedReason != null) {
                AppText(
                    unboundedReason,
                    fontSize = AppFontSize.Tiny,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        return
    }

    var showSource by remember { mutableStateOf(false) }
    val parsed = FormValidator.parseNumber(value)
    val outsideNow = parsed != null && bound.isOutside(parsed)
    val issue: FieldIssue? = form.issues[id]
    // Held in plain vals so the stepper can read them inside its click lambdas without a nullable comparison.
    val minV: Double? = bound.min
    val maxV: Double? = bound.max
    val stepSize: Double? = step
    val range = stringResource(R.string.code_bound_range, num(minV), num(maxV))
    val citation = stringResource(R.string.code_bound_clause, bound.code, bound.clause)
    // The refusal names the clause, so the reason on the field is the same sentence a reader would find in the code.
    val refusal = stringResource(
        R.string.code_bound_refusal,
        num(minV),
        num(maxV),
        bound.code + " " + bound.clause
    )
    val reason: String? = when {
        issue != null && issue.code == IssueCode.OUT_OF_RANGE -> refusal
        issue != null -> issue.reasonText()
        outsideNow -> refusal
        else -> null
    }
    // Held in a plain val so the semantics lambda reads a value, not a smart cast of a composable expression.
    val reasonForSemantics = reason

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.06f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.30f))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    AppText(
                        label,
                        fontSize = AppFontSize.Medium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(2.dp))
                    // The bound, on the screen, before anything is typed.
                    AppText(range, fontSize = AppFontSize.Small, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    // The code and the clause, one line, reachable without opening anything.
                    AppText(citation, fontSize = AppFontSize.Tiny, color = MaterialTheme.colorScheme.primary)
                }
                IconButton(
                    onClick = { showSource = true },
                    modifier = Modifier.testTag("bound_info_" + id)
                ) {
                    Icon(
                        Icons.Default.Info,
                        contentDescription = stringResource(R.string.code_bound_info_desc),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (stepSize != null) {
                    val stepBy = stepSize
                    // The next value the button would set, worked out before the click so the lambda holds a value.
                    val downTarget: Double? = if (parsed == null) minV else parsed - stepBy
                    val canStepDown = downTarget == null || minV == null || downTarget >= minV
                    FilledTonalIconButton(
                        onClick = { downTarget?.let { onValueChange(num(it)) } },
                        enabled = canStepDown,
                        modifier = Modifier.testTag("bound_down_" + id)
                    ) {
                        Icon(
                            Icons.Default.Remove,
                            contentDescription = stringResource(R.string.code_bound_step_down),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                }
                DesignInputField(
                    value = value,
                    label = stringResource(R.string.code_bound_entry_label),
                    onValueChange = onValueChange,
                    modifier = Modifier
                        .weight(1f)
                        .validated(form, id)
                        .semantics { reasonForSemantics?.let { error(it) } },
                    isError = reason != null,
                    supportingText = reason
                )
                if (stepSize != null) {
                    val stepBy = stepSize
                    val upTarget: Double? = if (parsed == null) minV else parsed + stepBy
                    val canStepUp = upTarget == null || maxV == null || upTarget <= maxV
                    Spacer(Modifier.width(6.dp))
                    FilledTonalIconButton(
                        onClick = { upTarget?.let { onValueChange(num(it)) } },
                        enabled = canStepUp,
                        modifier = Modifier.testTag("bound_up_" + id)
                    ) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = stringResource(R.string.code_bound_step_up),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }

    if (showSource) {
        AlertDialog(
            onDismissRequest = { showSource = false },
            confirmButton = {
                TextButton(onClick = { showSource = false }) {
                    AppText(stringResource(R.string.code_bound_close))
                }
            },
            title = { AppText(stringResource(R.string.code_bound_dialog_title, label), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppText(stringResource(R.string.code_bound_allowed, num(minV), num(maxV)), fontSize = AppFontSize.Small)
                    AppText(citation, fontSize = AppFontSize.Small, color = MaterialTheme.colorScheme.primary)
                    AppText(
                        stringResource(R.string.code_bound_source_note),
                        fontSize = AppFontSize.Tiny,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        )
    }
}

/**
 * One line above the fields saying which of them the code bounds. Without it a reader has to infer the difference
 * from the shape of the control, and the difference is the point: a bounded input is a choice with a limit, a free
 * input is his value and nothing else.
 */
@Composable
fun CodeBoundsLegend(modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppText("■", fontSize = AppFontSize.Tiny, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(6.dp))
            AppText(
                stringResource(R.string.code_bounds_legend_bounded),
                fontSize = AppFontSize.Tiny,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppText("□", fontSize = AppFontSize.Tiny, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(6.dp))
            AppText(
                stringResource(R.string.code_bounds_legend_free),
                fontSize = AppFontSize.Tiny,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** A bound's number as a reader writes it: 20, not 20.0. */
private fun num(v: Double?): String =
    if (v == null) "-" else if (v == Math.floor(v) && Math.abs(v) < 1e9) v.toLong().toString()
    else String.format(Locale.ROOT, "%s", v)

/**
 * The same rule as [CodeBoundedNumberField] in the room a dense input grid has: the number with minus and plus tight
 * against it, the bound on one short line under it, and the refusal under that.
 *
 * Ahmed's rule of 7 December is that an input the code bounds is a choice or a number box with minus and plus on its
 * sides, and that the bound is visible before he types: a page that only refuses him teaches the limit by refusing
 * him. The full control renders a card per field, which restyles a compact editor; this keeps the affordance and the
 * citation and drops the card. [bound] null is the honest state for a field no held code bounds, and then the line
 * says nothing rather than showing a number nobody can cite.
 *
 * Stepping never crosses the bound: the button that would leave the range is disabled. That is not a clamp of what he
 * typed - a typed value outside the bound is still refused, never moved - it is the control declining to offer a value
 * the code does not allow.
 */
@Composable
fun CompactCodeBoundedNumberField(
    value: String,
    label: String,
    bound: CodeBound?,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    step: Double = 5.0
) {
    val parsed = FormValidator.parseNumber(value)
    val outside = parsed != null && bound != null && bound.isOutside(parsed)
    val minV: Double? = bound?.min
    val maxV: Double? = bound?.max
    val downTarget: Double? = parsed?.minus(step) ?: minV
    val upTarget: Double? = parsed?.plus(step) ?: minV
    val canStepDown = downTarget != null && (minV == null || downTarget >= minV)
    val canStepUp = upTarget != null && (maxV == null || upTarget <= maxV)
    val boundLine: String? = bound?.let {
        val range = stringResource(R.string.code_bound_range, numText(it.min), numText(it.max))
        val clause = stringResource(R.string.code_bound_clause, it.code, it.clause)
        range + " · " + clause
    }
    val refusal: String? = if (outside && bound != null) {
        stringResource(
            R.string.code_bound_refusal,
            numText(bound.min),
            numText(bound.max),
            bound.code + " " + bound.clause
        )
    } else null

    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton(
                onClick = { downTarget?.let { onValueChange(numText(it)) } },
                enabled = canStepDown,
                modifier = Modifier.size(32.dp).testTag("compact_down_" + label)
            ) {
                Icon(Icons.Default.Remove, contentDescription = stringResource(R.string.code_bound_step_down), modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(4.dp))
            DesignInputField(
                value = value,
                label = label,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f),
                isError = refusal != null,
                supportingText = null
            )
            Spacer(Modifier.width(4.dp))
            FilledTonalIconButton(
                onClick = { upTarget?.let { onValueChange(numText(it)) } },
                enabled = canStepUp,
                modifier = Modifier.size(32.dp).testTag("compact_up_" + label)
            ) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.code_bound_step_up), modifier = Modifier.size(16.dp))
            }
        }
        refusal?.let {
            AppText(it, fontSize = AppFontSize.Tiny, color = MaterialTheme.colorScheme.error)
        }
        if (refusal == null && boundLine != null) {
            AppText(boundLine, fontSize = AppFontSize.Tiny, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A bound's number as the control prints it: a whole number without a decimal tail. */
private fun numText(v: Double?): String = when {
    v == null -> ""
    v % 1.0 == 0.0 -> v.toLong().toString()
    else -> v.toString()
}
