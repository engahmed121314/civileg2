package com.civileg.app.ui.compose.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.civileg.app.domain.calculations.exposure.CoverEnvironment
import com.civileg.app.ui.components.AppText
import com.civileg.app.utils.LocaleHelper

/**
 * The environment a member stands in: a dropdown of eight short names, resolved inside the app to the durability row
 * the cover is read from.
 *
 * A bounded value is a dropdown, not a row of chips and not a free number. The names are the whole of what the user
 * sees - no table number, no clause, no "NN mm" - and the result prints the cover with the table and the row it read,
 * which is what makes a short control defensible rather than a hidden one.
 *
 * One control shape for the footing, column and wall opening pages, so the same question is asked the same way
 * everywhere and no page renders a code table as a choice.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CoverEnvironmentChoice(
    selected: String?,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null
) {
    var expanded by remember { mutableStateOf(false) }
    val current = CoverEnvironment.of(selected)
    if (label != null) {
        AppText(label, style = MaterialTheme.typography.labelMedium)
    }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = current?.let { LocaleHelper.text(it.labelAr, it.labelEn) } ?: "",
            onValueChange = {},
            readOnly = true,
            placeholder = { Text(LocaleHelper.text("اختر البيئة", "choose the environment")) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable, true),
            shape = RoundedCornerShape(12.dp)
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            CoverEnvironment.entries.forEach { env ->
                DropdownMenuItem(
                    text = { AppText(LocaleHelper.text(env.labelAr, env.labelEn)) },
                    onClick = {
                        expanded = false
                        onSelect(if (selected == env.name) null else env.name)
                    }
                )
            }
        }
    }
}
