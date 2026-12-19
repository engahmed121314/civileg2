package com.civileg.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.civileg.app.R
import com.civileg.app.ui.theme.AppShape
import com.civileg.app.ui.theme.AppSpacing
import com.civileg.app.ui.theme.AppSurfaces
import com.civileg.app.ui.theme.onColorFor

/**
 * The card set: one section title, one card, one result card, one export row.
 *
 * These are the shapes the approved page already draws. The calculation, table and safety cards all repeat
 * the same header (a 20dp icon in the primary colour, an 8dp gap, a bold primary title, an 8dp gap) and the
 * same body (16dp of padding inside a 16-radius card at surfaceVariant 0.30); [AppCard] is that shape written
 * once, so a page stops writing `Card(...)` and its header by hand.
 */

/** A screen section heading: the title a block of inputs or results sits under. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    AppText(
        text,
        modifier = modifier,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold
    )
}

/**
 * A titled card. Omit [title] for a card whose content names itself.
 *
 * @param icon drawn at the start of the title in the primary colour; decorative, so it carries no description.
 * @param verticalArrangement the gap between the card's own children. A card that set its own spacing inside its body
 *   keeps it here rather than losing it to the shared padding: the pages use 8 and 12 as well as none, and a card whose
 *   rows suddenly touch is a different card, not a unified one.
 */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    icon: ImageVector? = null,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = AppShape.card,
        colors = CardDefaults.cardColors(containerColor = AppSurfaces.card())
    ) {
        Column(
            modifier = Modifier.padding(AppSpacing.cardPadding),
            verticalArrangement = verticalArrangement
        ) {
            if (title != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (icon != null) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(AppSpacing.inner))
                    }
                    AppText(
                        title,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(modifier = Modifier.height(AppSpacing.inner))
            }
            content()
        }
    }
}

/**
 * The result card: the outcome of the calculation, above the tables that explain it.
 *
 * A step stronger than [AppCard] (surfaceVariant 0.50), so a reader can tell the result from the working.
 */
@Composable
fun ResultCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = AppShape.card,
        colors = CardDefaults.cardColors(containerColor = AppSurfaces.resultCard())
    ) {
        Column(
            modifier = Modifier.padding(AppSpacing.cardPadding),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.inner)
        ) {
            AppText(
                title,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium
            )
            HorizontalDivider()
            content()
        }
    }
}

/**
 * One label/value line inside a [ResultCard].
 *
 * The row's direction comes from the label, so an Arabic label reads right-to-left and an English one
 * left-to-right on the same page, and the value keeps its own alignment inside that direction.
 */
@Composable
fun ResultRow(label: String, value: String, modifier: Modifier = Modifier) {
    ContentDirection(label) {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            AppText(label, style = MaterialTheme.typography.bodyMedium)
            AppText(
                value,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

/**
 * The two exports every design page carries, as one row of equal halves.
 *
 * PDF keeps the secondary container it has today; DXF stays outlined. A page that has only one of the two
 * passes only that one and gets the full width for it.
 */
@Composable
fun ExportRow(
    modifier: Modifier = Modifier,
    onExportPdf: (() -> Unit)? = null,
    onExportDxf: (() -> Unit)? = null,
    pdfLabel: String = stringResource(R.string.export_pdf),
    dxfLabel: String = stringResource(R.string.drawing_dxf_label),
    pdfTestTag: String? = null,
    dxfTestTag: String? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.inner)
    ) {
        if (onExportPdf != null) {
            AppButton(
                label = pdfLabel,
                onClick = onExportPdf,
                modifier = Modifier.weight(1f),
                icon = Icons.Default.PictureAsPdf,
                testTag = pdfTestTag,
                containerOverride = MaterialTheme.colorScheme.secondary,
                contentOverride = onColorFor(MaterialTheme.colorScheme.secondary)
            )
        }
        if (onExportDxf != null) {
            AppButton(
                label = dxfLabel,
                onClick = onExportDxf,
                modifier = Modifier.weight(1f),
                style = AppButtonStyle.Outline,
                fontWeight = FontWeight.Bold,
                testTag = dxfTestTag
            )
        }
    }
}
