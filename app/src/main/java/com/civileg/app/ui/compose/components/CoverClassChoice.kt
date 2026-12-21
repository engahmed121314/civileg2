package com.civileg.app.ui.compose.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.civileg.app.ui.components.AppText

/**
 * The exposure class as a short choice: the four classes the cover tables read, by name, with "not chosen" first.
 *
 * The page used to take the class as a typed number, so entering a cover began with remembering which class the code
 * gives a member - the same defect as printing a table in a list, one step earlier. The value it writes is still the
 * class number, so nothing downstream changes.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun CoverClassChoice(
    value: String,
    onValue: (String) -> Unit,
    label: String? = null,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val chosen = com.civileg.app.domain.calculations.exposure.EcpExposureClass.entries
        .firstOrNull { it.number.toString() == value.trim() }
    Column(modifier = modifier) {
        if (!label.isNullOrEmpty()) AppText(label, style = MaterialTheme.typography.labelMedium)
        androidx.compose.material3.ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = !expanded }
        ) {
            androidx.compose.material3.OutlinedTextField(
                value = chosen?.let { com.civileg.app.utils.LocaleHelper.text(it.labelAr, it.labelEn) } ?: "",
                onValueChange = {},
                readOnly = true,
                placeholder = { Text(com.civileg.app.utils.LocaleHelper.text("اختر الفئة", "choose the class")) },
                trailingIcon = { androidx.compose.material3.ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                modifier = Modifier.fillMaxWidth().menuAnchor(androidx.compose.material3.MenuAnchorType.PrimaryNotEditable, true),
                shape = RoundedCornerShape(12.dp)
            )
            androidx.compose.material3.ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                androidx.compose.material3.DropdownMenuItem(
                    text = { AppText(com.civileg.app.utils.LocaleHelper.text("غير محدد", "not chosen")) },
                    onClick = { expanded = false; onValue("") }
                )
                com.civileg.app.domain.calculations.exposure.EcpExposureClass.entries.forEach { cls ->
                    androidx.compose.material3.DropdownMenuItem(
                        text = { AppText(com.civileg.app.utils.LocaleHelper.text(cls.labelAr, cls.labelEn)) },
                        onClick = { expanded = false; onValue(cls.number.toString()) }
                    )
                }
            }
        }
    }
}
