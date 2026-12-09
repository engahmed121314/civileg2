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

private val PASS_COLOR = Color(0xFF2E7D32)
private val FAIL_COLOR = Color(0xFFC62828)
private val DID_NOT_RUN_COLOR = Color(0xFFEF6C00)
private val INFO_COLOR = Color(0xFF546E7A)

/**
 * The safety card of the results pages, in one place, so every page states a check the same way.
 *
 * The three cases of [CheckCardRow] are the three things a row can say:
 *
 *  - [CheckCardRow.Ran] prints the numbers the check produced;
 *  - [CheckCardRow.RanVerdict] prints the word the page read off the result;
 *  - [CheckCardRow.DidNotRun] prints the check's name, the reason it did not run, and what is missing (an input the
 *    designer has not entered) or which clause could not be read - and no numbers, because it has none.
 *
 * A check that did not run is not removed and it is not a verdict either. The reason comes from the engine, so it
 * names the clause with its code (ECP 203, ACI 318, SBC 304) or says the rule is the app's own; the sentences the
 * app knows in Arabic are translated beside the names, in [localizedCheckReason].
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
    notes: List<String> = emptyList()
) {
    val didNotRunLabel = stringResource(R.string.check_did_not_run)
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            AppText(
                title,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            rows.forEach { row ->
                val accent = when (row) {
                    is CheckCardRow.Ran -> when {
                        row.informational -> INFO_COLOR
                        row.isSafe -> PASS_COLOR
                        else -> FAIL_COLOR
                    }
                    is CheckCardRow.RanVerdict -> if (row.isSafe) PASS_COLOR else FAIL_COLOR
                    is CheckCardRow.DidNotRun -> DID_NOT_RUN_COLOR
                }
                val mark = when (row) {
                    is CheckCardRow.Ran -> when {
                        row.informational -> "i"
                        row.isSafe -> "✓"
                        else -> "✗"
                    }
                    is CheckCardRow.RanVerdict -> if (row.isSafe) "✓" else "✗"
                    is CheckCardRow.DidNotRun -> "–"
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    AppText(
                        mark,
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
                        when (row) {
                            // A reason the app has no Arabic for prints no sentence at all: the label alone, never the
                            // engine's English on an Arabic screen.
                            is CheckCardRow.DidNotRun -> AppText(
                                localizedCheckReason(row.reason).let { reason ->
                                    if (reason.isBlank()) didNotRunLabel.trimEnd() else "$didNotRunLabel $reason"
                                },
                                fontSize = 11.sp,
                                color = accent
                            )
                            else -> {
                                val detail = row.numbersText()
                                if (detail.isNotBlank()) {
                                    AppText(
                                        detail,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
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
