package com.civileg.app.ui.compose.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.civileg.app.R
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.compose.components.common.SourceNoteButton
import com.civileg.app.ui.compose.components.common.cardSources

private val PASS_COLOR = Color(0xFF2E7D32)
private val FAIL_COLOR = Color(0xFFC62828)
private val DID_NOT_RUN_COLOR = Color(0xFFEF6C00)

/**
 * The safety card of the results pages, in one place, so every page states a check the same way.
 *
 * A check that did not run is not removed and it is not a verdict either: the row prints the check's name, the
 * reason it did not run, and what is missing (an input the designer has not entered) or which clause could not be
 * read. The reason comes from the engine, so it names the clause with its code (ECP 203, ACI 318, SBC 304) or says
 * the rule is the app's own. The mapping from an engine check to a row is in [CheckCardRow] and `cardRow`.
 *
 * @param rows every check the engine produced, unassessed ones included.
 * @param notes reasons that belong to the result rather than to one check (for example a footing-level condition
 *   that could not be verified). Printed under the rows, each with the clause or input it names.
 */
@Composable
fun SafetyChecksCard(
    title: String,
    rows: List<CheckCardRow>,
    modifier: Modifier = Modifier,
    notes: List<String> = emptyList(),
    /**
     * A page that has moved its citations behind the card's source button passes true and a tag: the row's basis -
     * the clause and the term behind a ceiling the reader cannot see from the numbers - then leaves the row and is
     * read in the panel the exclamation opens. The reason a check did not run is not a citation and stays on the row
     * whatever this is set to; so do [notes].
     */
    sourceBehindButton: Boolean = false,
    sourceButtonTag: String? = null
) {
    val didNotRunLabel = stringResource(R.string.check_did_not_run)
    val noReason = stringResource(R.string.check_no_reason)
    val sources = if (sourceBehindButton) {
        cardSources(rows.map { localizedCheckName(it.name) to it.basis.orEmpty() })
    } else {
        emptyList()
    }
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                AppText(
                    title,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.weight(1f))
                SourceNoteButton(sources = sources, testTag = sourceButtonTag)
            }
            Spacer(modifier = Modifier.height(8.dp))
            rows.forEach { row ->
                val accent = when (row.state) {
                    CheckRowState.PASS -> PASS_COLOR
                    CheckRowState.FAIL -> FAIL_COLOR
                    CheckRowState.DID_NOT_RUN -> DID_NOT_RUN_COLOR
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    AppText(
                        when (row.state) {
                            CheckRowState.PASS -> "✓"
                            CheckRowState.FAIL -> "✗"
                            CheckRowState.DID_NOT_RUN -> "–"
                        },
                        color = accent,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        AppText(
                            localizedCheckName(row.name),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        if (row.state == CheckRowState.DID_NOT_RUN) {
                            AppText(
                                "$didNotRunLabel ${row.detail.ifBlank { noReason }}",
                                fontSize = 11.sp,
                                color = accent
                            )
                        } else if (row.detail.isNotBlank()) {
                            AppText(
                                row.detail,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        // The clause behind the number, on the rows that have one: a ceiling printed without the
                        // clause it comes from is the app's number wearing the code's clothes. A page that has moved
                        // its sources behind the button prints it in the panel instead, on the same row's name.
                        row.basis?.takeIf { !sourceBehindButton }?.let { basis ->
                            AppText(
                                basis,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            notes.forEach { note ->
                AppText(
                    note,
                    fontSize = MaterialTheme.typography.labelSmall.fontSize,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
