package com.civileg.app.ui.compose.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.civileg.app.R
import com.civileg.app.domain.calculations.ValidationNotes
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.theme.AppFontSize

/**
 * The one place a page shows what the validator found, on every page that has a result.
 *
 * Two blocks, never merged: a result that contradicts itself (the page says safe while a check it ran says
 * otherwise) is drawn in red and says so in its header, and a result that stands but deserves a second look is
 * drawn in amber. Merging them would let a warning read as a contradiction, or worse, a contradiction read as a
 * warning.
 *
 * Every item already carries its basis from [ValidationNotes] - the validator is an app consistency checker, not
 * a code checker, and each line says so. This card prints the list; it does not compose or label anything, so a
 * page cannot show a differently-worded version of what the report prints.
 */
@Composable
fun ValidationWarningsCard(notes: ValidationNotes.Notes, modifier: Modifier = Modifier) {
    if (notes.inconsistent && notes.errors.isNotEmpty()) {
        NoteBlock(
            items = notes.errors.map { it.display },
            header = stringResource(R.string.result_inconsistent),
            accent = Color(0xFFD32F2F),
            container = Color(0x1AD32F2F),
            modifier = modifier
        )
    }
    if (notes.warnings.isNotEmpty()) {
        NoteBlock(
            items = notes.warnings.map { it.display },
            header = stringResource(R.string.warnings),
            accent = Color(0xFFF57C00),
            container = Color(0x1AFF9800),
            modifier = modifier
        )
    }
}

/**
 * The engine's own findings about the result it produced - a failed check, a missing input, a qualification - in
 * the same block the validator's warnings use, because to the person reading the page they are the same kind of
 * thing: something about this result they have to see. The caller passes the display side of the engine's pair
 * list, so an Arabic page shows Arabic; the English twin is what the sheet and the report print.
 */
@Composable
fun EngineWarningsCard(items: List<String>, modifier: Modifier = Modifier) {
    if (items.isEmpty()) return
    NoteBlock(
        items = items,
        header = stringResource(R.string.warnings),
        accent = Color(0xFFF57C00),
        container = Color(0x1AFF9800),
        modifier = modifier
    )
}

@Composable
private fun NoteBlock(
    items: List<String>,
    header: String,
    accent: Color,
    container: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = container),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = accent)
                Spacer(modifier = Modifier.width(8.dp))
                AppText(header, fontWeight = FontWeight.Bold, color = accent)
            }
            Spacer(modifier = Modifier.height(6.dp))
            items.forEach { item ->
                AppText(
                    "• " + item,
                    fontSize = AppFontSize.Small,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}
