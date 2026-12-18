package com.civileg.app.ui.compose.components.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.civileg.app.R
import com.civileg.app.ui.components.AppText

/** The panel's tag, so a page's case opens the button, dumps the panel and closes it by name. */
const val SOURCE_PANEL_TAG = "source_panel"

/** The close control's tag inside the panel. */
const val SOURCE_PANEL_CLOSE_TAG = "source_panel_close"

/**
 * One source a card holds: the row it belongs to (a step's title, a check's name) and the sentence itself.
 *
 * The label is what keeps the panel usable when a card holds more than one source - a bare list of five clause
 * sentences does not say which step each one answers.
 */
data class CardSource(val label: String, val text: String)

/**
 * The sources a card holds, in the card's own order, with the rows that name none dropped.
 *
 * Blank entries are dropped rather than printed empty: a step whose engine stated no source leaves the field blank,
 * and an empty line in the panel would read as a source that failed to load.
 */
fun cardSources(entries: List<Pair<String, String>>): List<CardSource> {
    // One entry per distinct sentence, with every row that states it named on it. The strap page puts one blanket
    // source under all eight of its steps, and a panel that printed it eight times would be the repetition this
    // change exists to take off the card - with the difference that a reader has now asked for it.
    val byText = LinkedHashMap<String, MutableList<String>>()
    for ((label, text) in entries) {
        val sentence = text.trim()
        if (sentence.isEmpty()) continue
        byText.getOrPut(sentence) { ArrayList() }.add(label.trim())
    }
    return byText.map { (sentence, labels) ->
        val named = labels.filter { it.isNotBlank() }
        CardSource(
            label = when (named.size) {
                0 -> ""
                1 -> named.first()
                else -> named.joinToString(", ")
            },
            text = sentence
        )
    }
}

/**
 * The card's source button: the exclamation at the top of a card, and the panel it opens.
 *
 * A results card used to print its code source - the clause, the equation, the table, and the sentence saying where
 * it was read - inside the rows, under every step. It moved here because that text is what a reviewer checks once
 * and what a designer scrolls past every time: the card states the number, the button holds the argument for it.
 *
 * Three rules this component keeps, and each one is a way the alternative fails:
 *  - It prints nothing when there is no source. A button that opens onto an empty panel is worse than no button.
 *  - It never carries a warning. "Clause not verified", "app rule", "not for fabrication" are what the app tells the
 *    engineer about the source, and a caveat behind a button is a caveat nobody reads. Those stay on the card; only
 *    the citation moves.
 *  - The panel prints the strings as the engines wrote them, isolation marks and all, so an Arabic reference keeps
 *    the order it is drawn in on the card today.
 *
 * @param sources the card's sources, in the card's order; nothing is composed when this is empty.
 * @param testTag the tag a page's case uses to open the panel. The panel carries [SOURCE_PANEL_TAG] and its close
 *   control [SOURCE_PANEL_CLOSE_TAG], so a case opens, dumps and closes without matching a translated label.
 */
@Composable
fun SourceNoteButton(
    sources: List<CardSource>,
    modifier: Modifier = Modifier,
    testTag: String? = null
) {
    if (sources.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    val description = stringResource(R.string.source_button_desc)
    val accent = MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = modifier
            .size(24.dp)
            .background(accent.copy(alpha = 0.12f), CircleShape)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .semantics { contentDescription = description }
            .clickable { open = true },
        contentAlignment = Alignment.Center
    ) {
        AppText(text = "!", fontSize = MaterialTheme.typography.titleSmall.fontSize, fontWeight = FontWeight.Bold, color = accent)
    }

    if (!open) return

    AlertDialog(
        onDismissRequest = { open = false },
        modifier = Modifier.testTag(SOURCE_PANEL_TAG),
        title = { AppText(stringResource(R.string.source_panel_title), fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                sources.forEachIndexed { index, source ->
                    if (index > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (source.label.isNotBlank()) {
                            AppText(
                                source.label,
                                fontSize = MaterialTheme.typography.labelMedium.fontSize,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        AppText(
                            source.text,
                            fontSize = MaterialTheme.typography.bodySmall.fontSize,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(bottom = 2.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { open = false }, modifier = Modifier.testTag(SOURCE_PANEL_CLOSE_TAG)) {
                AppText(stringResource(R.string.source_panel_close), fontWeight = FontWeight.SemiBold)
            }
        }
    )
}
