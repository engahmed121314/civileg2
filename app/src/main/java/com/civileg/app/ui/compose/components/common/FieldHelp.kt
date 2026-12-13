package com.civileg.app.ui.compose.components.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.civileg.app.R
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.components.AppTextBlock
import com.civileg.app.ui.theme.AppFontSize

/**
 * The one way this app shows prose.
 *
 * A page a user types into prints fields and their labels. A results card prints numbers and verdicts. Everything
 * that explains one of those - a clause note, a table a field selects from, a paragraph about a case the code does
 * not cover, an engine note - sits behind a named control, and the control opens it in full. Nothing is shortened
 * and nothing is deleted: the text is the only place those clause numbers and table values exist, so a reader who
 * wants them must get every word of them.
 *
 * Three affordances, one per kind of block:
 *  - [InfoDot] beside a field or a card title: a clause note or a paragraph about that field.
 *  - [PickerField]: a table a field selects from. The table is visible while the picker is open, and the field
 *    shows the chosen row once it is chosen.
 *  - [CollapsibleProse]: a prose block with no field of its own - a page's assumptions, or a result's warnings and
 *    code notes. One line until the reader opens it.
 */

/**
 * The question mark beside a field. It opens [text] over [title] in a dialog, scrollable, with every word the page
 * used to print inline.
 */
@Composable
fun InfoDot(
    title: String,
    text: String,
    modifier: Modifier = Modifier
) {
    var open by remember { mutableStateOf(false) }
    IconButton(
        onClick = { open = true },
        modifier = modifier.size(32.dp)
    ) {
        Icon(
            imageVector = Icons.Outlined.HelpOutline,
            contentDescription = stringResource(R.string.common_info_dot_cd, title),
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = {
                AppText(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    AppText(text, style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = {
                TextButton(onClick = { open = false }) {
                    AppText(stringResource(R.string.close))
                }
            }
        )
    }
}

/**
 * A field label with its explanation beside it: the label is what the page shows, the dot holds the note.
 */
@Composable
fun LabelWithInfo(
    label: String,
    title: String,
    text: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppText(
            label,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.weight(1f, fill = false)
        )
        InfoDot(title = title, text = text)
    }
}

/**
 * A prose block with no field of its own, folded to one row: the control names what is behind it and how many lines
 * there are, and opening it prints every line unchanged.
 */
@Composable
fun CollapsibleProse(
    title: String,
    lines: List<String>,
    modifier: Modifier = Modifier,
    tone: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
    startExpanded: Boolean = false
) {
    var expanded by remember { mutableStateOf(startExpanded) }
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .clickable(role = Role.Button) { expanded = !expanded }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppText(
                "$title (${lines.size})",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = tone,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = tone
            )
        }
        if (expanded) {
            Column(modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                lines.forEach { line ->
                    AppTextBlock(
                        "• $line",
                        color = tone,
                        fontSize = AppFontSize.Small,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }
    }
}

/**
 * A field whose value is chosen from a table. Closed, it prints the label and the chosen row, or [placeholder] when
 * nothing is chosen. Open, it prints the table itself - [dialogContent] - so the values are in front of the reader at
 * the moment of choosing, and gone once the choice is made.
 *
 * [dialogContent] receives a `close` callback so a row tap can dismiss the dialog.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickerField(
    label: String,
    value: String?,
    placeholder: String,
    dialogTitle: String,
    modifier: Modifier = Modifier,
    valueColor: Color = Color.Unspecified,
    dialogContent: @Composable (close: () -> Unit) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth()) {
        AppText(label, style = MaterialTheme.typography.labelMedium)
        Card(
            onClick = { open = true },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppText(
                    value ?: placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (value == null) MaterialTheme.colorScheme.onSurfaceVariant else valueColor,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = {
                AppText(dialogTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    dialogContent { open = false }
                }
            },
            confirmButton = {
                TextButton(onClick = { open = false }) {
                    AppText(stringResource(R.string.close))
                }
            }
        )
    }
}

/**
 * One selectable row inside a [PickerField] dialog: the row's own label, and a tick when it is the chosen one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickerRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppText(
                label,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            if (selected) {
                AppText("✓", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
        }
    }
}
