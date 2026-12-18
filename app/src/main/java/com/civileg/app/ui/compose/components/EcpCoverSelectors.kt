package com.civileg.app.ui.compose.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.civileg.app.R
import com.civileg.app.domain.calculations.exposure.EcpDurabilityRow
import com.civileg.app.domain.calculations.exposure.EcpExposureClass

/**
 * The two inputs an ECP foundation's cover is read from: the exposure class of the tension surface, and the environment
 * row of Tables 2-21 to 2-23. The Table 4-13 group is deliberately not here - see EcpFoundationCover for why a
 * foundation reads the general group and why that is not a selector.
 *
 * Both are optional and nothing is preselected: a preselected exposure class is a cover nobody chose.
 */
@Composable
fun EcpCoverSelectors(
    exposureClass: String,
    onExposureClass: (String) -> Unit,
    durabilityRow: String,
    onDurabilityRow: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AppText(stringResource(R.string.footing_exposure_label), style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EcpExposureClass.entries.forEach { cls ->
                FilterChip(
                    selected = exposureClass == cls.number.toString(),
                    onClick = { onExposureClass(if (exposureClass == cls.number.toString()) "" else cls.number.toString()) },
                    label = { AppText(cls.labelEn) }
                )
            }
        }
        AppText(stringResource(R.string.footing_cover_row_label), style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EcpDurabilityRow.entries.forEach { row ->
                FilterChip(
                    selected = durabilityRow == row.name,
                    onClick = { onDurabilityRow(if (durabilityRow == row.name) "" else row.name) },
                    label = { AppText("Table ${row.table.number}: ${row.labelEn} - ${row.coverMm.toInt()} mm") }
                )
            }
        }
    }
}
