package com.civileg.app.ui.compose.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.civileg.app.ui.components.AppText
import kotlin.math.round

/**
 * A value in a range the code bounds, entered in a number box with a minus and a plus on its sides.
 *
 * This is the second kind of control from the 7 December rule: a bounded input is either a choice of the values the
 * code allows, or a number box with its limits carried on the box. Cover is the second kind - a value in a continuous
 * range with a code floor - and a short list would refuse the 60 mm a user legitimately needs. Bar size is the first
 * kind and stays a choice, because a bar catalogue really is a list.
 *
 * The floor is the code's own, passed in by the page from the code it is on, so the widget never invents a range. The
 * minus button stops at the floor rather than moving a typed value onto it: a silent clamp is a design the engineer
 * did not ask for. There is no ceiling unless the caller passes one, because no held census row gives cover one.
 */
@Composable
fun BoundedNumberField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    min: Double,
    step: Double,
    modifier: Modifier = Modifier,
    max: Double? = null
) {
    val current = value.toDoubleOrNull()
    Column(modifier = modifier) {
        AppText(label, style = MaterialTheme.typography.labelMedium)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalIconButton(
                onClick = { if (current != null) onValueChange(fmt(current - step)) },
                enabled = current != null && current - step >= min
            ) { Icon(Icons.Default.Remove, contentDescription = "Decrease") }
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            FilledTonalIconButton(
                onClick = { if (current != null) onValueChange(fmt(current + step)) },
                enabled = current != null && (max == null || current + step <= max)
            ) { Icon(Icons.Default.Add, contentDescription = "Increase") }
        }
    }
}

private fun fmt(v: Double): String = if (v == round(v)) v.toInt().toString() else v.toString()
