package com.civileg.app.ui.compose.components

import com.civileg.app.domain.calculations.utils.CheckReasonArabic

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
    notes: List<String> = emptyList()
) {
    val didNotRunLabel = stringResource(R.string.check_did_not_run)
    val noReason = stringResource(R.string.check_no_reason)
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
            // One size for the card's small lines, named once: five copies of the same number are five literals the
            // contrast guard counts, and a size that is written five times is a size nobody can change once.
            val smallLine = 11.sp
            rows.forEach { row ->
                val accent = when (row.state) {
                    CheckRowState.PASS -> PASS_COLOR
                    CheckRowState.FAIL -> FAIL_COLOR
                    // No verdict was reached: the theme's neutral, never a pass green and never a fail red.
                    CheckRowState.DID_NOT_RUN -> MaterialTheme.colorScheme.onSurfaceVariant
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
                        // The sentence behind a short name. It belongs to the row, so it prints whether the row ran or
                        // not, and it is English prose from the engine exactly as the reason is: the row's name is
                        // worded, the reasoning is quoted.
                        row.explanation?.let {
                            AppText(
                                it,
                                fontSize = smallLine,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (row.state == CheckRowState.DID_NOT_RUN) {
                            // A reason is one English sentence written by whichever engine produced the check. The card
                            // assembles the Arabic from its parts; a producer that has not been filled in yet says so
                            // in Arabic and keeps the English beneath, because hiding it would read as complete.
                            val arabic = com.civileg.app.utils.LocaleHelper.isArabic()
                            val pieces = row.reasonPieces
                            when {
                                arabic && pieces != null -> AppText(
                                    "$didNotRunLabel ${CheckReasonArabic.withValues(pieces)}",
                                    fontSize = smallLine,
                                    color = accent
                                )
                                arabic && row.detail.isNotBlank() -> {
                                    AppText(
                                        "$didNotRunLabel ${CheckReasonArabic.NOT_WORDED_YET}",
                                        fontSize = smallLine,
                                        color = accent
                                    )
                                    AppText(
                                        row.detail,
                                        fontSize = smallLine,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                else -> AppText(
                                    "$didNotRunLabel ${row.detail.ifBlank { noReason }}",
                                    fontSize = smallLine,
                                    color = accent
                                )
                            }
                        } else if (row.detail.isNotBlank()) {
                            AppText(
                                row.detail,
                                fontSize = smallLine,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        // The clause behind the number, on the rows that have one: a ceiling printed without the
                        // clause it comes from is the app's number wearing the code's clothes.
                        row.basis?.let { basis ->
                            AppText(
                                basis,
                                fontSize = smallLine,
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
