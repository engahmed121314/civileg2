package com.civileg.app.ui.compose.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.civileg.app.ui.components.AppText

/**
 * A detailing choice: the options the page offers, one of them already chosen, and the chosen value printed with
 * the rest of the design data.
 *
 * A detailing decision - a cover, a bar size - is a decision about the user's reinforcement that reaches the
 * drawing and the quantities. It is not an engineering default he can leave alone, so it is offered as a choice
 * with a value selected rather than as a free field pre-filled with a number he never took.
 */
@Composable
fun ChoiceRow(
    label: String,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        AppText(label, style = MaterialTheme.typography.labelMedium)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { option ->
                FilterChip(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    label = { AppText(option, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }
    }
}
