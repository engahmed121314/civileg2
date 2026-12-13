package com.civileg.app.ui.compose.components.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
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
 *
 * The mark is the same one the beam input header and the column cover card use: the same info icon, closed by default,
 * one line of title. Three screens, three private implementations for now - they must stay visually identical, because
 * a page that opens reference text differently from the page beside it reads as two apps.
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
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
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
