package com.civileg.app.ui.compose.components.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.theme.AppFontSize

/**
 * Reference and method text, folded behind one line.
 *
 * A method statement, a basis note or a schedule caveat is not page content: printed inline it pushes the numbers off
 * the screen and, on an Arabic page, drops a paragraph of English into the middle of the results. The line says what
 * is behind the fold; the reader opens it when they want it. The body is the engine's own wording, not a rewrite, so
 * nothing is lost by folding it.
 */
@Composable
fun BasisDisclosure(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    initiallyOpen: Boolean = false
) {
    var open by rememberSaveable { mutableStateOf(initiallyOpen) }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { open = !open }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppText(
                text = title,
                fontSize = AppFontSize.Small,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        AnimatedVisibility(visible = open) {
            AppText(
                text = body,
                fontSize = AppFontSize.Caption,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }
    }
}
