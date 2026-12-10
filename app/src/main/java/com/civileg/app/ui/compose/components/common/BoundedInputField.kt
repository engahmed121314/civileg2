package com.civileg.app.ui.compose.components.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.civileg.app.ui.components.AppText
import java.util.Locale

/**
 * A numeric input whose floor and ceiling are stated on the field and reachable by a button.
 *
 * The bound is not a new rule invented here: it is the range the caller passes in, and the caller
 * passes the range the engine already enforces (InputGuard.inRange) or the range the app's own table
 * already carries. The field still lets a value outside the range be typed, because refusing it is
 * the engine's job and a silent clamp would hide what the user asked for; what this control adds is
 * that the range is visible, and that minus and plus move inside it instead of requiring the number
 * to be remembered.
 */
@Composable
fun BoundedInputField(
    value: String,
    label: String,
    max: Double,
    unit: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    min: Double? = null,
    step: Double? = null,
    isInteger: Boolean = false,
    issue: String? = null
) {
    val parsed = value.trim().toDoubleOrNull()
    val below = min != null && parsed != null && parsed < min
    val outside = parsed != null && (below || parsed > max)
    // A floor that does not exist in the engine is not printed as if it did: with no [min] the line
    // reads as a ceiling only, and no minus button appears to walk down to a number nobody sourced.
    val boundText = if (min == null) "≤ ${fmt(max)} $unit".trim()
                    else "${fmt(min)} – ${fmt(max)} $unit".trim()

    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                label = { AppText(label) },
                singleLine = true,
                isError = outside || issue != null,
                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp),
                modifier = Modifier.weight(1f)
            )
            // No step, no buttons: a stepper is a claim that the values between two numbers mean
            // something. Where no table or grade list backs one, the field is typed and that is all.
            if (step != null && min != null) {
                StepButton(text = "-", enabled = parsed == null || parsed > min) {
                    onValueChange(fmt(stepFrom(parsed, min, max, -step, isInteger)))
                }
            }
            if (step != null) {
                StepButton(text = "+", enabled = parsed == null || parsed < max) {
                    onValueChange(fmt(stepFrom(parsed, min, max, step, isInteger)))
                }
            }
        }
        AppText(
            text = boundText,
            fontSize = 10.sp,
            color = if (outside) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, top = 2.dp)
        )
        // [issue] is the form's own reason for refusing this field, passed straight through so a page
        // that moves from a validated field to a bounded one keeps every message it had.
        if (issue != null) {
            AppText(
                text = issue,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 4.dp, top = 1.dp)
            )
        }
    }
}

/** Steps from the current value, clamped to the stated range; a blank field starts at the floor. */
private fun stepFrom(current: Double?, min: Double, max: Double, delta: Double, isInteger: Boolean): Double {
    if (current == null) return min
    val next = (current + delta).coerceIn(min, max)
    return if (isInteger) Math.round(next).toDouble() else next
}

private fun fmt(v: Double): String =
    if (v == Math.floor(v) && !v.isInfinite()) v.toInt().toString()
    else String.format(Locale.US, "%.1f", v)

@Composable
private fun StepButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .padding(start = 6.dp)
            .size(44.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
    ) {
        Text(text = text, fontSize = 18.sp)
    }
}
