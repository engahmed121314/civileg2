package com.civileg.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.civileg.app.ui.theme.AppShape
import com.civileg.app.ui.theme.AppSpacing

/**
 * The one text field, the one select and the one chip row.
 *
 * The shape is the one the approved page already uses: an outlined field at [AppShape.input], one line, a
 * decimal keyboard and the label in the field, and the label row above a pair of fields spaced by
 * [AppSpacing.fieldGap]. Everything the seven private wrappers did is here, so a page no longer needs its own:
 * `BeamInputField`, `TankInputField`, `StrapInputField`, `SteelInputField`, `PileInputField`,
 * `SeismicInputField` and the rebar tool's `InputField` all become this.
 *
 * @param unit printed inside the field at the end, for a value whose unit is part of the label today
 *   ("fcu (MPa)" is a label; a unit belongs at the end of the box). Caption role, so it never competes with
 *   the number.
 * @param helper one line under the field, for the value the field derives or the basis it uses - the footing
 *   strength field's conversion line is this. Note role.
 * @param error replaces [helper] when the field is rejected, and marks the field in the error colour.
 */
@Composable
fun AppInputField(
    value: String,
    label: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    unit: String? = null,
    helper: String? = null,
    error: String? = null,
    enabled: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Decimal,
    testTag: String? = null
) {
    val trailing: (@Composable () -> Unit)? = if (unit != null) {
        { AppText(unit, role = AppTextRole.Caption) }
    } else {
        null
    }
    val supporting: (@Composable () -> Unit)? = when {
        error != null -> {
            { AppText(error, role = AppTextRole.Note, color = MaterialTheme.colorScheme.error) }
        }
        helper != null -> {
            { AppText(helper, role = AppTextRole.Note) }
        }
        else -> null
    }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = if (testTag != null) modifier.testTag(testTag) else modifier,
        enabled = enabled,
        isError = error != null,
        label = { AppText(label) },
        trailingIcon = trailing,
        supportingText = supporting,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        singleLine = true,
        shape = AppShape.input
    )
}

/**
 * The one select: a bounded set the user picks from, read-only field plus menu.
 *
 * A dropdown and not chips, because a set that is long enough to scroll is not a filter row. The chips are
 * [AppChoiceRow].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> AppSelectField(
    value: T,
    options: List<T>,
    label: String,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    testTag: String? = null
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (enabled) expanded = it },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = optionLabel(value),
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            label = { AppText(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled)
                .fillMaxWidth()
                .let { if (testTag != null) it.testTag(testTag) else it },
            singleLine = true,
            shape = AppShape.input
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { AppText(optionLabel(option)) },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    }
                )
            }
        }
    }
}

/**
 * The one chip row: a genuinely small set of alternatives shown at once - a view tab, a case, a filter.
 *
 * One line, scrolls sideways when it does not fit rather than wrapping into the card below it.
 */
@Composable
fun <T> AppChoiceRow(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.inner),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEach { option ->
            FilterChip(
                selected = option == selected,
                onClick = { onSelect(option) },
                label = { AppText(label(option), style = MaterialTheme.typography.labelSmall) }
            )
        }
    }
}

/**
 * The one on/off row: a label and a switch, the whole row tappable.
 *
 * The switch carries no handler of its own, so a tap on the row and a tap on the switch cannot both fire and
 * leave the value where it started.
 */
@Composable
fun AppToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled) { onCheckedChange(!checked) },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppText(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}
