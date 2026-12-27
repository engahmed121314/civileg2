// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import com.civileg.app.domain.boq.BoqRow
import com.civileg.app.domain.boq.Country
import com.civileg.app.domain.boq.DataIssue
import com.civileg.app.domain.boq.ParameterKind
import com.civileg.app.domain.boq.PriceChoice
import com.civileg.app.domain.boq.PriceSource
import com.civileg.app.domain.boq.PriceWaiting
import com.civileg.app.domain.boq.RateProblem
import com.civileg.app.domain.boq.TradeSection
import com.civileg.app.viewmodel.BoqWorkspaceViewModel
import java.io.File
import java.util.Locale

/**
 * Tab 1 of the quantities page: the estimate itself.
 *
 * The price table is imported, never shipped, so the first thing the page asks for is the file.
 * Every row shows what it is priced from, and a row with no price says why rather than showing a
 * zero.
 */
@Composable
fun BoqWorkspaceContent(
    projectId: Long = -1L,
    onOpenEstimator: () -> Unit = {},
    viewModel: BoqWorkspaceViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsState()
    val arabic = Locale.getDefault().language == "ar"
    // Read here: a launcher callback is not composable, so a string cannot be resolved inside it.
    val noTableText = stringResource(R.string.boqws_no_table)

    androidx.compose.runtime.LaunchedEffect(projectId) {
        viewModel.start(if (projectId > 0) projectId else null)
    }

    // The price table is either the office's workbook or the JSON this page stores, so the picker
    // hands over the bytes and the view model decides which of the two it was given.
    val pricePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            val name = fileName(context, it)
            val bytes = readBytes(context, it)
            if (bytes == null || bytes.isEmpty()) {
                Toast.makeText(context, noTableText, Toast.LENGTH_LONG).show()
            } else {
                viewModel.importPriceTableFile(bytes, name)
            }
        }
    }
    val itemsPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            val name = fileName(context, it)
            val text = readText(context, it)
            if (!text.isNullOrBlank()) viewModel.importRecipes(name, text)
        }
    }

    var rateDialogFor by remember { mutableStateOf<String?>(null) }
    var rowDialogFor by remember { mutableStateOf<String?>(null) }
    // Why the last old rate was refused, kept while its dialog is open so the field can say which
    // of the four values is missing instead of closing as if it had been accepted.
    var oldRateProblem by remember { mutableStateOf<RateProblem?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(modifier = Modifier.weight(1f)) {
            item { EstimatorCard(onOpenEstimator) }

            item {
                ImportCard(
                    basis = state.priceBasis,
                    hasRecipes = state.hasRecipes,
                    lastImport = state.lastImport,
                    error = state.error,
                    onPickPrice = {
                        pricePicker.launch(arrayOf(SPREADSHEET_MIME, "application/json", "text/plain", "*/*"))
                    },
                    onPickItems = { itemsPicker.launch(arrayOf("application/json", "text/plain", "*/*")) }
                )
            }

            if (state.boqId == null) {
                item {
                    NewEstimateCard(
                        country = state.country,
                        ready = state.ready,
                        onCreate = { name -> viewModel.createEstimate(name.ifBlank { "BOQ" }, state.country) },
                        onCountry = { viewModel.changeCountry(it) }
                    )
                }
            }

            val workspace = state.workspace
            if (workspace != null) {
                val grouped = workspace.rows.groupBy { it.item.section }
                for (section in TradeSection.entries) {
                    val rows = grouped[section] ?: continue
                    item(key = "section_${section.name}") {
                        SectionHeader(section, arabic, rows.count { it.resolution.priced })
                    }
                    items(rows, key = { it.item.id }) { row ->
                        ItemRow(
                            row = row,
                            arabic = arabic,
                            onQuantity = { viewModel.setQuantity(row.item.id, it) },
                            onChoice = { choice ->
                                when (choice) {
                                    is PriceChoice.DirectRow -> rowDialogFor = row.item.id
                                    // The old rate is typed with its date, so it opens its own dialog
                                    // instead of being chosen with a value alone.
                                    is PriceChoice.OldRate -> Unit
                                    else -> viewModel.choosePrice(row.item.id, choice)
                                }
                            },
                            onOldRate = {
                                oldRateProblem = null
                                rateDialogFor = row.item.id
                            },
                            onParameter = { componentNo, value ->
                                viewModel.setParameter(row.item.id, componentNo, value)
                            }
                        )
                    }
                }
            }
        }

        TotalsBar(
            state = state,
            arabic = arabic,
            onExport = {
                val csv = viewModel.exportCsv(arabic)
                if (csv == null) {
                    Toast.makeText(context, noTableText, Toast.LENGTH_SHORT).show()
                } else {
                    shareCsv(context, csv, state.estimateName)
                }
            }
        )
    }

    rateDialogFor?.let { itemId ->
        OldRateDialog(
            title = stringResource(R.string.boqws_price_old),
            currency = state.currency,
            region = if (arabic) state.country.labelAr else state.country.labelEn,
            problem = oldRateProblem?.let { if (arabic) it.labelAr else it.labelEn },
            onDismiss = {
                rateDialogFor = null
                oldRateProblem = null
            },
            onConfirm = { value, date ->
                val refused = viewModel.setOldRate(itemId, value, date)
                oldRateProblem = refused
                if (refused == null) rateDialogFor = null
            }
        )
    }
    rowDialogFor?.let { itemId ->
        NumberEntryDialog(
            title = stringResource(R.string.boqws_price_row),
            onDismiss = { rowDialogFor = null },
            onConfirm = { value ->
                viewModel.choosePrice(itemId, PriceChoice.DirectRow(value.toInt()))
                rowDialogFor = null
            }
        )
    }
}

@Composable
private fun EstimatorCard(onOpenEstimator: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable { onOpenEstimator() }.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.boq_subtitle), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(
                    stringResource(R.string.boq_what_to_calculate),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
    }
}

@Composable
private fun ImportCard(
    basis: String?,
    hasRecipes: Boolean,
    lastImport: BoqWorkspaceViewModel.ImportSummary?,
    error: String?,
    onPickPrice: () -> Unit,
    onPickItems: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Column(modifier = Modifier.padding(12.dp)) {
            if (basis == null) {
                Text(stringResource(R.string.boqws_import_hint), fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
            } else {
                Text(
                    stringResource(R.string.boqws_basis) + ": " + basis,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onPickPrice) { Text(stringResource(R.string.boqws_import_price), fontSize = 12.sp) }
                TextButton(onClick = onPickItems) { Text(stringResource(R.string.boqws_import_items), fontSize = 12.sp) }
            }
            if (!hasRecipes && basis != null) {
                Text(
                    stringResource(R.string.boqws_recipe_month_mismatch),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            lastImport?.let { report ->
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.boqws_imported, report.fileName, report.read, report.refused),
                    fontSize = 11.sp
                )
                // Every refusal is listed with its position and its reason, never a bare count.
                report.warnings.take(5).forEach {
                    Text(it, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            error?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun NewEstimateCard(
    country: Country,
    ready: Boolean,
    onCreate: (String) -> Unit,
    onCountry: (Country) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Column(modifier = Modifier.padding(12.dp)) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.boqws_estimate_name), fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Box {
                TextButton(onClick = { expanded = true }) {
                    Text(stringResource(R.string.boqws_country) + ": " + country.labelAr)
                    Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    Country.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.labelAr) },
                            onClick = { onCountry(option); expanded = false }
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = { onCreate(name) }, enabled = ready) {
                Text(stringResource(R.string.boqws_new_estimate))
            }
            if (!ready) {
                Text(
                    stringResource(R.string.boqws_no_table),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(section: TradeSection, arabic: Boolean, pricedCount: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            if (arabic) section.labelAr else section.labelEn,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f)
        )
        Text("$pricedCount", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ItemRow(
    row: BoqRow,
    arabic: Boolean,
    onQuantity: (Double?) -> Unit,
    onChoice: (PriceChoice) -> Unit,
    onOldRate: () -> Unit,
    onParameter: (Int, Double?) -> Unit
) {
    var quantityText by remember(row.item.id, row.quantity) {
        mutableStateOf(row.quantity?.let { trimNumber(it) } ?: "")
    }
    var menuOpen by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                "${row.item.sourceNo}. ",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
            Text(row.item.descriptionAr, fontSize = 11.sp, modifier = Modifier.weight(1f))
        }

        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = quantityText,
                onValueChange = { text ->
                    quantityText = text
                    onQuantity(text.trim().toDoubleOrNull())
                },
                label = { Text(stringResource(R.string.boqws_quantity), fontSize = 10.sp) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.width(110.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(row.item.unit.symbolAr, fontSize = 11.sp, modifier = Modifier.width(40.dp))

            Box(modifier = Modifier.weight(1f)) {
                TextButton(onClick = { menuOpen = true }) {
                    Text(sourceLabel(row, arabic), fontSize = 11.sp)
                    Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.boqws_price_none), fontSize = 11.sp) },
                        onClick = { onChoice(PriceChoice.None); menuOpen = false }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.boqws_price_recipe), fontSize = 11.sp) },
                        onClick = { onChoice(PriceChoice.FromRecipe); menuOpen = false }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.boqws_price_row), fontSize = 11.sp) },
                        onClick = { onChoice(PriceChoice.DirectRow(0)); menuOpen = false }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.boqws_price_old), fontSize = 11.sp) },
                        onClick = { onOldRate(); menuOpen = false }
                    )
                }
            }
        }

        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val rate = row.resolution.unitRate
            val amount = row.amount
            Text(
                if (rate == null) stringResource(R.string.boqws_source_none) else money(rate),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.width(12.dp))
            Text(
                when {
                    amount != null -> money(amount)
                    !row.measured -> stringResource(R.string.boqws_not_measured)
                    else -> ""
                },
                fontSize = 12.sp
            )
        }

        // A composite whose rows were priced on different days says the range it was built over, on
        // the row, rather than one day that only its newest component was priced on.
        row.resolution.stamp?.takeIf { it.mixedDates }?.let { stamp ->
            Text(
                stamp.dateLabel(arabic),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        reasonText(row, arabic)?.let {
            Text(it, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        row.item.dataIssue?.let { issue ->
            Text(
                stringResource(
                    // A repeated item number is not the same defect as a unit conflict, and the row says
                    // which one it is carrying instead of one sentence for every issue.
                    if (issue == DataIssue.SOURCE_NUMBER_REPEATED) R.string.boqws_data_issue_repeated_number
                    else R.string.boqws_data_issue
                ),
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.error
            )
        }

        // A component that needs a number before it can price the item asks for it here.
        val waiting = row.resolution.waiting
        if (waiting is PriceWaiting.NeedsParameter) {
            val stored = row.input.parameters[waiting.componentNo]
            var text by remember(row.item.id, waiting.componentNo, stored) {
                mutableStateOf(stored?.let { trimNumber(it) } ?: "")
            }
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    onParameter(waiting.componentNo, it.trim().toDoubleOrNull())
                },
                label = {
                    Text(
                        (if (arabic) waiting.kind.labelAr else waiting.kind.labelEn) +
                            " (" + (if (arabic) waiting.kind.unitAr else waiting.kind.unitEn) + ")",
                        fontSize = 10.sp
                    )
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
            )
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
private fun TotalsBar(state: BoqWorkspaceViewModel.UiState, arabic: Boolean, onExport: () -> Unit) {
    // The same bar the build-up sheet prints, from the same totals: one subtotal per currency and a
    // combined total only when there is one currency to print it in.
    BoqTotalsBar(totals = state.workspace?.totals, arabic = arabic) {
        TextButton(onClick = onExport, enabled = state.workspace != null) {
            Text(stringResource(R.string.boqws_export), fontSize = 12.sp)
        }
    }
}

/**
 * The old BOQ rate, typed with the day it was priced. The region is the estimate's country and the
 * currency its currency, both shown so the user can see what the number will be stamped with; a rate
 * missing its value or its date is refused here and says which one is missing.
 */
@Composable
private fun OldRateDialog(
    title: String,
    currency: String,
    region: String,
    problem: String?,
    onDismiss: () -> Unit,
    onConfirm: (Double?, String) -> Unit
) {
    var text by remember { mutableStateOf("") }
    var date by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleSmall) },
        text = {
            Column {
                Text(
                    currency.ifBlank { "-" } + " · " + region,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.boqws_price_value), style = MaterialTheme.typography.labelSmall) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = date,
                    onValueChange = { date = it },
                    label = { Text(stringResource(R.string.boqws_price_old_date), style = MaterialTheme.typography.labelSmall) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                problem?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text.trim().replace(',', '.').toDoubleOrNull(), date.trim()) }) {
                Text(stringResource(R.string.boqws_choose_price))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.boqws_clear)) } }
    )
}

@Composable
private fun NumberEntryDialog(title: String, onDismiss: () -> Unit, onConfirm: (Double) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontSize = 14.sp) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true
            )
        },
        confirmButton = {
            TextButton(
                onClick = { text.trim().toDoubleOrNull()?.let(onConfirm) },
                enabled = (text.trim().toDoubleOrNull() ?: 0.0) > 0.0
            ) { Text(stringResource(R.string.boqws_choose_price)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.boqws_clear)) } }
    )
}

private fun sourceLabel(row: BoqRow, arabic: Boolean): String = when (row.resolution.source) {
    PriceSource.DIRECT -> if (arabic) "صف سعر" else "Price row"
    PriceSource.COMPOSITE -> if (arabic) "سعر مركب" else "Composite"
    PriceSource.OLD_RATE -> if (arabic) "سعر قديم" else "Old rate"
    PriceSource.NONE -> if (arabic) "بدون سعر" else "No price"
}

private fun reasonText(row: BoqRow, arabic: Boolean): String? = when (val waiting = row.resolution.waiting) {
    null -> null
    is PriceWaiting.NoPriceChosen -> null
    is PriceWaiting.NoPriceTable -> null
    is PriceWaiting.NotInRecipe -> null
    is PriceWaiting.NoPriceInSource ->
        if (arabic) "لا يوجد سعر في المصدر" else "the source says there is no price"
    is PriceWaiting.NoPriceRow ->
        if (arabic) "الصف ${waiting.no} غير موجود في الجدول" else "row ${waiting.no} is not in the table"
    is PriceWaiting.InvalidPrice ->
        if (arabic) "سعر غير صالح في الصف ${waiting.no}" else "no usable price in row ${waiting.no}"
    is PriceWaiting.UnitMismatch ->
        if (arabic) "وحدة الصف ${waiting.no} تغيّرت" else "row ${waiting.no} changed its unit"
    is PriceWaiting.ComponentMissing ->
        if (arabic) "المكوّن ${waiting.no} غير موجود" else "component ${waiting.no} is missing"
    is PriceWaiting.InvalidComponentCount ->
        if (arabic) "عدد غير صالح للمكوّن ${waiting.no}" else "invalid count on component ${waiting.no}"
    is PriceWaiting.NeedsParameter ->
        if (arabic) "مطلوب: ${waiting.kind.labelAr}" else "needs ${waiting.kind.labelEn}"
    is PriceWaiting.UnitNotConvertible ->
        if (arabic) "وحدة لا تُحوَّل: ${waiting.componentUnit}" else "unit cannot be converted: ${waiting.componentUnit}"
    is PriceWaiting.ParameterNotApplicable ->
        if (arabic) "الرقم لا ينطبق على هذه الوحدة" else "the parameter does not fit this unit"
    is PriceWaiting.SourceUnitConflict ->
        if (arabic) "وحدة البند تخالف بيانه في المصدر" else "the item unit contradicts its description"
    is PriceWaiting.NoCurrency ->
        if (arabic) "الملف لا يذكر عملة لهذا البلد" else "the file states no currency for this country"
    is PriceWaiting.RateRegionDiffers ->
        if (arabic) "السعر مسعّر في ${waiting.rateRegion.labelAr}" else "the rate is priced in ${waiting.rateRegion.labelEn}"
    is PriceWaiting.IncompleteRate ->
        if (arabic) waiting.problem.labelAr else waiting.problem.labelEn
}

private fun trimNumber(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString()
    else String.format(Locale.US, "%.3f", value).trimEnd('0').trimEnd('.')

private fun money(value: Double): String = String.format(Locale.US, "%.2f", value)

private const val SPREADSHEET_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

private fun readBytes(context: Context, uri: Uri): ByteArray? = runCatching {
    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
}.getOrNull()

private fun readText(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
}.getOrNull()

private fun fileName(context: Context, uri: Uri): String = runCatching {
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
    }
}.getOrNull() ?: uri.lastPathSegment.orEmpty()

/** Writes the estimate beside the app and hands it to whatever the user shares with. */
private fun shareCsv(context: Context, csv: String, estimateName: String) {
    val safeName = estimateName.ifBlank { "boq" }.replace(Regex("[^\\p{L}\\p{N}]+"), "_")
    val file = File(context.cacheDir, "$safeName.csv")
    file.writeText(csv)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/csv"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, estimateName))
}
