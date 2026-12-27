// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import com.civileg.app.domain.boq.BuildUpGap
import com.civileg.app.domain.boq.BuildUpResult
import com.civileg.app.domain.boq.BuildUpRow
import com.civileg.app.domain.boq.BuildUpWarning
import com.civileg.app.domain.boq.Country
import com.civileg.app.domain.boq.SheetBuildUp
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.viewmodel.BoqBuildUpViewModel
import java.util.Locale

/**
 * The build-up sheet (المقايسة): the workbook's own sheets as navigation, and inside each sheet the
 * three layers — element, quantity, rate.
 *
 * The region is one decision at the top of the page, and changing it re-reads every row. A row that
 * cannot be priced says which gap it has, by name, and is never shown as a zero. The rates arrive
 * either typed against the row that owns them or imported from an .xlsx the user already has.
 */
@Composable
fun BoqBuildUpContent(
    projectId: Long = -1L,
    viewModel: BoqBuildUpViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsState()
    val arabic = Locale.getDefault().language == "ar"
    // Read here: a launcher callback is not composable, so a string cannot be resolved inside it.
    val unreadableText = stringResource(R.string.boqbu_unreadable)

    LaunchedEffect(projectId) {
        viewModel.start(if (projectId > 0) projectId else null)
    }

    val ratePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            val bytes = pickedBytes(context, it)
            if (bytes == null || bytes.isEmpty()) {
                Toast.makeText(context, unreadableText, Toast.LENGTH_LONG).show()
            } else {
                viewModel.importRates(bytes, pickedName(context, it))
            }
        }
    }
    // The structure is either the workbook itself or the map file it was described in, so the
    // picker hands over the bytes and the view model decides which of the two it was given.
    val structurePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            val bytes = pickedBytes(context, it)
            if (bytes == null || bytes.isEmpty()) {
                Toast.makeText(context, unreadableText, Toast.LENGTH_LONG).show()
            } else {
                viewModel.importStructure(bytes, pickedName(context, it))
            }
        }
    }

    var rateLineId by remember { mutableStateOf<String?>(null) }
    var priceRowLineId by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(modifier = Modifier.weight(1f)) {
            item { RegionCard(state, arabic, onCountry = { viewModel.setCountry(it) }) }
            item {
                ImportCard(
                    state = state,
                    onPickRates = { ratePicker.launch(arrayOf(SPREADSHEET_MIME, "application/octet-stream", "*/*")) },
                    onPickStructure = {
                        structurePicker.launch(arrayOf(SPREADSHEET_MIME, "application/json", "text/plain", "*/*"))
                    }
                )
            }
            val result = state.result
            val sheet = result?.sheets?.firstOrNull { it.sheet.sheetId == state.openSheetId }
                ?: result?.sheets?.firstOrNull()
            if (result != null && sheet != null) {
                item {
                    SheetStrip(
                        result = result,
                        openSheetId = sheet.sheet.sheetId,
                        arabic = arabic,
                        onOpen = { viewModel.openSheet(it) }
                    )
                }
                if (sheet.rows.isEmpty()) {
                    item {
                        AppText(
                            stringResource(R.string.boqbu_empty_sheet),
                            role = AppTextRole.Body,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                } else {
                    items(sheet.rows, key = { it.line.lineId }) { row ->
                        BuildUpRowCard(
                            row = row,
                            arabic = arabic,
                            onQuantity = { viewModel.setQuantity(row.line.lineId, it) },
                            onRate = { rateLineId = row.line.lineId },
                            onPriceRow = { priceRowLineId = row.line.lineId },
                            onClearRate = { viewModel.clearRate(row.line.lineId) }
                        )
                    }
                }
            }
        }
        BoqTotalsBar(totals = state.result?.totals, arabic = arabic)
    }

    rateLineId?.let { lineId ->
        val row = state.result?.rows?.firstOrNull { it.line.lineId == lineId }
        if (row != null) {
            RateDialog(
                row = row,
                arabic = arabic,
                currency = state.region.currency,
                problem = state.rateProblem?.let { if (arabic) it.labelAr else it.labelEn },
                onDismiss = {
                    rateLineId = null
                    viewModel.clearRateProblem()
                },
                onConfirm = { value, date, note ->
                    viewModel.setRate(lineId, value, date, note)
                    if (state.rateProblem == null) rateLineId = null
                },
                onClear = {
                    viewModel.clearRate(lineId)
                    rateLineId = null
                }
            )
        }
    }

    priceRowLineId?.let { lineId ->
        PriceRowDialog(
            title = stringResource(R.string.boqbu_price_row_title),
            onDismiss = { priceRowLineId = null },
            onConfirm = { no ->
                viewModel.usePriceRow(lineId, no)
                priceRowLineId = null
            }
        )
    }
}

/**
 * The price row a line takes its rate from, by the row's own number in the imported table. The row
 * brings its currency, region and date with it; nothing is copied from this project's region.
 */
@Composable
private fun PriceRowDialog(title: String, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { AppText(title, role = AppTextRole.Title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { AppText(stringResource(R.string.boqbu_price_row_label), role = AppTextRole.Caption) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = { text.trim().toIntOrNull()?.takeIf { it > 0 }?.let(onConfirm) },
                enabled = (text.trim().toIntOrNull() ?: 0) > 0
            ) { AppText(stringResource(R.string.boqbu_rate_save), role = AppTextRole.Body) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { AppText(stringResource(R.string.boqbu_cancel), role = AppTextRole.Body) } }
    )
}

@Composable
private fun RegionCard(
    state: BoqBuildUpViewModel.UiState,
    arabic: Boolean,
    onCountry: (Country) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.25f))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            AppText(stringResource(R.string.boqbu_region), role = AppTextRole.Title)
            AppText(stringResource(R.string.boqbu_region_hint), role = AppTextRole.Caption)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    TextButton(onClick = { expanded = true }) {
                        AppText(
                            (if (arabic) state.region.country.labelAr else state.region.country.labelEn) +
                                " · " + state.region.currency,
                            role = AppTextRole.Body
                        )
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        Country.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { AppText(if (arabic) option.labelAr else option.labelEn, role = AppTextRole.Body) },
                                onClick = { onCountry(option); expanded = false }
                            )
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                AppText(
                    stringResource(R.string.boqbu_structure) + ": " +
                        (if (arabic) state.mapSource.labelAr else state.mapSource.labelEn),
                    role = AppTextRole.Caption
                )
            }
        }
    }
}

@Composable
private fun ImportCard(
    state: BoqBuildUpViewModel.UiState,
    onPickRates: () -> Unit,
    onPickStructure: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Column(modifier = Modifier.padding(12.dp)) {
            AppText(stringResource(R.string.boqbu_import_hint), role = AppTextRole.Caption)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onPickRates) {
                    AppText(stringResource(R.string.boqbu_import_rates), role = AppTextRole.Body)
                }
                TextButton(onClick = onPickStructure) {
                    AppText(stringResource(R.string.boqbu_import_structure), role = AppTextRole.Body)
                }
            }
            state.importReport?.let { report ->
                Spacer(Modifier.height(4.dp))
                AppText(
                    stringResource(R.string.boqbu_imported, state.importName, report.accepted, report.rejected.size),
                    role = AppTextRole.Caption
                )
                // Every refusal is named with its position and its reason, never a bare count.
                report.rejected.take(5).forEach { refusal ->
                    AppText(refusal.where + ": " + refusal.reason, role = AppTextRole.Caption)
                }
                report.warnings.take(5).forEach { warning ->
                    AppText(warning, role = AppTextRole.Caption)
                }
            }
            state.error?.let {
                Spacer(Modifier.height(4.dp))
                AppText(it, role = AppTextRole.Caption, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun SheetStrip(
    result: BuildUpResult,
    openSheetId: String,
    arabic: Boolean,
    onOpen: (String) -> Unit
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(result.sheets, key = { it.sheet.sheetId }) { sheet ->
            SheetChip(sheet, open = sheet.sheet.sheetId == openSheetId, arabic = arabic) {
                onOpen(sheet.sheet.sheetId)
            }
        }
    }
}

@Composable
private fun SheetChip(sheet: SheetBuildUp, open: Boolean, arabic: Boolean, onClick: () -> Unit) {
    val background = if (open) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    }
    Card(
        modifier = Modifier.width(180.dp),
        colors = CardDefaults.cardColors(containerColor = background)
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            TextButton(onClick = onClick) {
                AppText(if (arabic) sheet.sheet.nameAr else sheet.sheet.nameEn, role = AppTextRole.Title)
            }
            AppText(
                stringResource(
                    R.string.boqbu_sheet_counts,
                    sheet.totals.pricedCount,
                    sheet.rows.size,
                    sheet.totals.unpricedCount
                ),
                role = AppTextRole.Caption
            )
        }
    }
}

@Composable
private fun BuildUpRowCard(
    row: BuildUpRow,
    arabic: Boolean,
    onQuantity: (String) -> Unit,
    onRate: () -> Unit,
    onPriceRow: () -> Unit,
    onClearRate: () -> Unit
) {
    var quantityText by remember(row.line.lineId, row.quantity) {
        mutableStateOf(row.quantity?.let { trimNumber(it) } ?: "")
    }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            AppText(row.line.order.toString() + ". ", role = AppTextRole.Body, fontWeight = FontWeight.Bold)
            AppText(row.line.description, role = AppTextRole.Body, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = quantityText,
                onValueChange = {
                    quantityText = it
                    onQuantity(it)
                },
                label = { AppText(stringResource(R.string.boqbu_quantity), role = AppTextRole.Caption) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.width(110.dp)
            )
            Spacer(Modifier.width(8.dp))
            AppText(
                if (arabic) row.line.unit.symbolAr else row.line.unit.symbolEn,
                role = AppTextRole.Caption,
                modifier = Modifier.width(44.dp)
            )
            TextButton(onClick = onRate) {
                AppText(rateLabel(row, arabic), role = AppTextRole.Body)
            }
            // The same rate can come from the price table the estimate tab imported, by its row
            // number. The row keeps its own region, currency, date and unit when it does.
            TextButton(onClick = onPriceRow) {
                AppText(stringResource(R.string.boqbu_price_row), role = AppTextRole.Caption)
            }
            if (row.rate != null) {
                TextButton(onClick = onClearRate) {
                    AppText(stringResource(R.string.boqbu_rate_clear), role = AppTextRole.Caption)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppText(
                stringResource(R.string.boqbu_amount) + ": " + (row.amount?.let { money(it) } ?: ""),
                role = AppTextRole.Result,
                fontWeight = FontWeight.Bold
            )
            row.rate?.let { stamp ->
                Spacer(Modifier.width(10.dp))
                AppText(
                    money(stamp.value) + " " + stamp.currency + " · " + stamp.dateLabel(arabic),
                    role = AppTextRole.Caption
                )
            }
        }
        row.gap?.let { gap ->
            AppText(gapLabel(gap, arabic), role = AppTextRole.Caption, color = MaterialTheme.colorScheme.error)
        }
        row.warnings.forEach { warning ->
            AppText(warningLabel(warning, arabic), role = AppTextRole.Caption)
        }
        Spacer(Modifier.height(1.dp))
        Spacer(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        )
    }
}



@Composable
private fun RateDialog(
    row: BuildUpRow,
    arabic: Boolean,
    currency: String,
    problem: String?,
    onDismiss: () -> Unit,
    onConfirm: (Double?, String, String) -> Unit,
    onClear: () -> Unit
) {
    var value by remember(row.line.lineId) {
        mutableStateOf(row.rate?.let { trimNumber(it.value) } ?: "")
    }
    var date by remember(row.line.lineId) { mutableStateOf(row.rate?.date ?: "") }
    var note by remember(row.line.lineId) { mutableStateOf(row.rate?.source ?: "") }
    var advanced by remember(row.line.lineId) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { AppText(stringResource(R.string.boqbu_rate_dialog), role = AppTextRole.Title) },
        text = {
            Column {
                AppText(row.line.description, role = AppTextRole.Caption)
                AppText(
                    stringResource(
                        R.string.boqbu_rate_basis,
                        if (arabic) row.line.unit.symbolAr else row.line.unit.symbolEn,
                        currency
                    ),
                    role = AppTextRole.Caption
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { AppText(stringResource(R.string.boqbu_rate_value), role = AppTextRole.Caption) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = date,
                    onValueChange = { date = it },
                    label = { AppText(stringResource(R.string.boqbu_rate_date), role = AppTextRole.Caption) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                // The options that belong to this rate open from this field, not from a screen of their own.
                TextButton(onClick = { advanced = !advanced }) {
                    AppText(stringResource(R.string.boqbu_rate_advanced), role = AppTextRole.Caption)
                }
                if (advanced) {
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { AppText(stringResource(R.string.boqbu_rate_note), role = AppTextRole.Caption) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    AppText(
                        stringResource(R.string.boqbu_rate_origin, row.rate?.origin?.let { if (arabic) it.labelAr else it.labelEn } ?: "-"),
                        role = AppTextRole.Caption
                    )
                }
                problem?.let {
                    Spacer(Modifier.height(4.dp))
                    AppText(it, role = AppTextRole.Caption, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(value.trim().replace(',', '.').toDoubleOrNull(), date.trim(), note.trim()) },
                enabled = (value.trim().replace(',', '.').toDoubleOrNull() ?: 0.0) > 0.0
            ) { AppText(stringResource(R.string.boqbu_rate_save), role = AppTextRole.Body) }
        },
        dismissButton = {
            Row {
                if (row.rate != null) {
                    TextButton(onClick = onClear) {
                        AppText(stringResource(R.string.boqbu_rate_clear), role = AppTextRole.Body)
                    }
                }
                TextButton(onClick = onDismiss) {
                    AppText(stringResource(R.string.boqbu_cancel), role = AppTextRole.Body)
                }
            }
        }
    )
}

private fun rateLabel(row: BuildUpRow, arabic: Boolean): String {
    val stamp = row.rate ?: return stringResourceText(row, arabic)
    return money(stamp.value) + " " + stamp.currency
}

/** A row with no rate says which gap it has, by name, rather than showing nothing. */
private fun stringResourceText(row: BuildUpRow, arabic: Boolean): String {
    val gap = row.gap ?: return ""
    return if (arabic) gap.kind.labelAr else gap.kind.labelEn
}

private fun gapLabel(gap: BuildUpGap, arabic: Boolean): String {
    val label = if (arabic) gap.kind.labelAr else gap.kind.labelEn
    return if (gap.detail.isBlank()) label else label + " (" + gap.detail + ")"
}

private fun warningLabel(warning: BuildUpWarning, arabic: Boolean): String =
    if (arabic) warning.labelAr else warning.labelEn

private fun money(value: Double): String = String.format(Locale.US, "%.2f", value)

private fun trimNumber(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString()
    else String.format(Locale.US, "%.3f", value).trimEnd('0').trimEnd('.')

private const val SPREADSHEET_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

private fun pickedBytes(context: Context, uri: Uri): ByteArray? = runCatching {
    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
}.getOrNull()

private fun pickedName(context: Context, uri: Uri): String = runCatching {
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
    }
}.getOrNull() ?: uri.lastPathSegment.orEmpty()
