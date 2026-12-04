package com.civileg.app.ui.compose.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.civileg.app.R
import com.civileg.app.domain.calculations.provenance.ComputedValue
import com.civileg.app.domain.calculations.provenance.formatComputedValue
import com.civileg.app.ui.components.AppText

/**
 * An input the app filled itself. Shows the value in the normal field, a chip saying it is computed (or edited by the
 * user), the source line under it, and a reset button once the user has replaced it. Editing never hides the computed
 * number: the source line and the reset button stay.
 */
@Composable
fun ComputedField(
    value: ComputedValue,
    label: String,
    onChange: (ComputedValue) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    // Rebuilt when the computed number or the override changes from outside (recompute, reset).
    var text by remember(value.computed, value.userValue) { mutableStateOf(formatComputedValue(value.value)) }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PremiumInputField(
            value = text,
            label = label,
            onValueChange = { raw ->
                text = raw
                val clean = normalizeNumericInput(raw).trim()
                if (clean.isEmpty()) {
                    onChange(value.reset())
                } else {
                    clean.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { onChange(value.override(it)) }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            suffix = value.unit.ifBlank { null }
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(
                shape = RoundedCornerShape(50),
                color = if (value.isOverridden) MaterialTheme.colorScheme.tertiaryContainer
                else MaterialTheme.colorScheme.secondaryContainer
            ) {
                AppText(
                    stringResource(if (value.isOverridden) R.string.computed_chip_edited else R.string.computed_chip),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    fontSize = 11.sp,
                    color = if (value.isOverridden) MaterialTheme.colorScheme.onTertiaryContainer
                    else MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
            val inputsText = if (value.inputs.isEmpty()) "" else " (" + value.inputs.joinToString(", ") + ")"
            AppText(
                stringResource(R.string.computed_source, value.sourceLabel) + inputsText,
                modifier = Modifier.weight(1f),
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (value.isOverridden) {
                TextButton(onClick = { onChange(value.reset()) }, enabled = enabled) {
                    AppText(stringResource(R.string.computed_reset), fontSize = 11.sp)
                }
            }
        }
    }
}
