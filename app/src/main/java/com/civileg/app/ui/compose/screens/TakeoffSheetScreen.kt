// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.civileg.app.R
import com.civileg.app.domain.takeoff.RowQuantity
import com.civileg.app.domain.takeoff.SheetState
import com.civileg.app.domain.takeoff.TakeoffConvention
import com.civileg.app.domain.takeoff.TakeoffConventions
import com.civileg.app.domain.takeoff.TakeoffField
import com.civileg.app.domain.takeoff.TakeoffGrid
import com.civileg.app.domain.takeoff.TakeoffRow
import com.civileg.app.domain.takeoff.TakeoffRowKind
import com.civileg.app.domain.takeoff.TakeoffSheet
import com.civileg.app.domain.takeoff.TakeoffSheetCalculator
import com.civileg.app.domain.takeoff.TakeoffSheetResult
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.compose.components.common.isArabicUi
import com.civileg.app.ui.compose.components.normalizeNumericInput
import com.civileg.app.ui.theme.AppFontSize

/**
 * The takeoff sheet page: the office's sheets as tabs, one card per row with the sheet's own field set, the line that
 * shows how each quantity was measured, and the sheet's additions, deductions and net.
 *
 * A row is a card rather than a line of a nine-column table on purpose: رقم البند، البند، عدد، three مقاسات cells, the
 * addition, the deduction and ملاحظات do not fit a phone at the size this app prints numbers. Every office column is
 * still there and still labelled; the row just stacks them instead of lining them up across a scroll.
 *
 * The page holds [TakeoffGrid] in saved state, so a rotation or a process death keeps every cell that was typed.
 */
@Composable
fun TakeoffSheetContent(
    modifier: Modifier = Modifier,
    initial: TakeoffGrid = TakeoffGrid.start(),
    initialSheet: TakeoffSheet = TakeoffSheet.EXCAVATION
) {
    val arabic = isArabicUi()
    var grid by rememberSaveable(stateSaver = takeoffGridSaver) { mutableStateOf(initial) }
    var selectedName by rememberSaveable { mutableStateOf(initialSheet.name) }
    var addSheetOpen by remember { mutableStateOf(false) }

    // A cell keeps what was typed while it has focus, so "0." survives the trip through a Double.
    val typedCells = remember { mutableStateMapOf<String, String>() }

    val tabs = grid.tabs()
    val sheet = tabs.firstOrNull { it.name == selectedName } ?: tabs.first()
    val convention = TakeoffConventions.of(sheet)
    val result = grid.result(sheet)

    Column(modifier = modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ScrollableTabRow(
                selectedTabIndex = tabs.indexOf(sheet).coerceAtLeast(0),
                edgePadding = 12.dp,
                modifier = Modifier.weight(1f),
                divider = {}
            ) {
                tabs.forEach { tabSheet ->
                    Tab(
                        selected = tabSheet == sheet,
                        onClick = { selectedName = tabSheet.name },
                        text = {
                            AppText(
                                if (arabic) tabSheet.labelAr else tabSheet.labelEn,
                                fontWeight = if (tabSheet == sheet) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }
            // A gap so the + does not read as part of the last tab's clipped label.
            Spacer(Modifier.width(6.dp))
            Box {
                IconButton(onClick = { addSheetOpen = true }) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.takeoff_add_sheet))
                }
                DropdownMenu(expanded = addSheetOpen, onDismissRequest = { addSheetOpen = false }) {
                    TakeoffSheet.entries.filter { !it.alwaysPresent }.forEach { appSheet ->
                        DropdownMenuItem(
                            text = { AppText(if (arabic) appSheet.labelAr else appSheet.labelEn) },
                            onClick = {
                                grid = grid.addRow(appSheet)
                                selectedName = appSheet.name
                                addSheetOpen = false
                            }
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "convention") {
                SheetConventionHeader(sheet = sheet, convention = convention, arabic = arabic)
            }
            val rows = grid.rows(sheet)
            if (rows.isEmpty()) {
                item(key = "empty") {
                    AppText(
                        stringResource(R.string.takeoff_no_rows),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = AppFontSize.Medium
                    )
                }
            }
            items(rows, key = { it.id }) { row ->
                TakeoffRowCard(
                    row = row,
                    convention = convention,
                    arabic = arabic,
                    quantity = result.rows.firstOrNull { it.row.id == row.id }?.quantity,
                    typedText = { field -> typedCells["${row.id}:${field.name}"] },
                    onType = { field, raw ->
                        val clean = normalizeNumericInput(raw)
                        if (clean.isBlank()) typedCells.remove("${row.id}:${field.name}")
                        else typedCells["${row.id}:${field.name}"] = clean
                        grid = grid.update(row.id, field, clean.toDoubleOrNull())
                    },
                    onBlur = { field -> typedCells.remove("${row.id}:${field.name}") },
                    onItemNo = { grid = grid.setItemNo(row.id, it) },
                    onDescription = { grid = grid.setDescription(row.id, it) },
                    onNote = { grid = grid.setNote(row.id, it) },
                    onKind = { grid = grid.setKind(row.id, it) },
                    onRemove = { grid = grid.removeRow(row.id) }
                )
            }
            item(key = "add-row") {
                OutlinedButton(
                    onClick = { grid = grid.addRow(sheet) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    AppText(stringResource(R.string.takeoff_add_row))
                }
            }
        }

        TakeoffTotalsCard(result = result)
    }
}

/** What the sheet does that a reader has to know before trusting a row, in the sheet's own words. */
@Composable
private fun SheetConventionHeader(sheet: TakeoffSheet, convention: TakeoffConvention, arabic: Boolean) {
    val note = if (arabic) convention.noteAr.ifBlank { convention.noteEn } else convention.noteEn.ifBlank { convention.noteAr }
    Column(modifier = Modifier.fillMaxWidth()) {
        AppText(
            if (arabic) sheet.labelAr else sheet.labelEn,
            role = AppTextRole.Headline,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium
        )
        if (note.isNotBlank()) {
            AppText(
                note,
                fontSize = AppFontSize.Small,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

/** One row: what it is, the values this sheet takes, what it is worth, and the line that says how. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TakeoffRowCard(
    row: TakeoffRow,
    convention: TakeoffConvention,
    arabic: Boolean,
    quantity: RowQuantity?,
    typedText: (TakeoffField) -> String?,
    onType: (TakeoffField, String) -> Unit,
    onBlur: (TakeoffField) -> Unit,
    onItemNo: (String) -> Unit,
    onDescription: (String) -> Unit,
    onNote: (String) -> Unit,
    onKind: (TakeoffRowKind) -> Unit,
    onRemove: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f)
        )
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                TakeoffTextCell(
                    label = stringResource(R.string.takeoff_item_no),
                    value = row.itemNo,
                    onValueChange = onItemNo,
                    modifier = Modifier.width(64.dp)
                )
                // A rule between the number and the item: two captions above two boxes side by side read as one
                // caption over the wrong box once the item box is wide, and the rule ends that.
                Box(
                    modifier = Modifier
                        .padding(horizontal = 6.dp, vertical = 12.dp)
                        .width(1.dp)
                        .height(28.dp)
                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                )
                TakeoffTextCell(
                    label = stringResource(R.string.takeoff_description),
                    value = row.description,
                    onValueChange = onDescription,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onRemove) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = stringResource(R.string.takeoff_delete_row),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                convention.fields.forEach { spec ->
                    TakeoffNumberCell(
                        label = if (arabic) spec.field.labelAr else spec.field.labelEn,
                        // The office's عدد column is a count, not a dimension: its label is the whole cell, so no unit
                        // repeats it ("عدد عدد" / "Number no." on the first render).
                        unit = when (spec.field) {
                            TakeoffField.COUNT -> ""
                            else -> if (arabic) spec.field.unitAr else spec.field.unitEn
                        },
                        value = row.dims[spec.field],
                        typed = typedText(spec.field),
                        onValueChange = { onType(spec.field, it) },
                        onBlur = { onBlur(spec.field) }
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = row.kind == TakeoffRowKind.ADDITION,
                    onClick = { onKind(TakeoffRowKind.ADDITION) },
                    label = { AppText(stringResource(R.string.takeoff_addition), fontSize = AppFontSize.Small) }
                )
                Spacer(Modifier.width(6.dp))
                FilterChip(
                    selected = row.kind == TakeoffRowKind.DEDUCTION,
                    onClick = { onKind(TakeoffRowKind.DEDUCTION) },
                    label = { AppText(stringResource(R.string.takeoff_deduction), fontSize = AppFontSize.Small) }
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                AppText(
                    stringResource(R.string.takeoff_note),
                    fontSize = AppFontSize.Caption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(52.dp)
                )
                TakeoffTextCell(
                    label = "",
                    value = row.note,
                    onValueChange = onNote,
                    modifier = Modifier.weight(1f)
                )
            }

            // The quantity, and under it the arithmetic that produced it. A refused row says which field it wants
            // instead of printing a smaller number.
            when (quantity) {
                is RowQuantity.Measured -> AppText(
                    // One unit on the page: the Arabic reader compares this line with the totals under it.
                    text = if (arabic) quantity.basis.replace(
                        " m3",
                        " \u2066" + stringResource(R.string.takeoff_unit_m3) + "\u2069"
                    ) else quantity.basis,
                    role = AppTextRole.Result,
                    fontSize = AppFontSize.Medium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )
                is RowQuantity.Refused -> {
                    val missing = quantity.missing.joinToString(if (arabic) "، " else ", ") {
                        if (arabic) it.labelAr else it.labelEn
                    }
                    AppText(
                        text = stringResource(R.string.takeoff_missing, missing),
                        role = AppTextRole.Result,
                        fontSize = AppFontSize.Small,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                null -> Unit
            }
        }
    }
}

/** The three lines the page is judged on: what the sheet adds, what it takes out, and what is left. */
@Composable
private fun TakeoffTotalsCard(result: TakeoffSheetResult) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            // A sheet with nothing measured shows no totals rather than three zeros: a zero that reaches a total is the
            // failure this lane is careful about, and 0 m3 on a sheet nobody has typed into reads as a quantity.
            if (result.state == SheetState.EMPTY) {
                AppText(
                    stringResource(R.string.takeoff_nothing_measured),
                    fontSize = AppFontSize.Small,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                TotalLine(
                    label = stringResource(R.string.takeoff_additions_total),
                    value = result.additionM3
                )
                TotalLine(
                    label = stringResource(R.string.takeoff_deductions_total),
                    value = result.deductionM3
                )
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 4.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                )
                if (result.state == SheetState.DEDUCTIONS_EXCEED_ADDITIONS) {
                    AppText(
                        stringResource(R.string.takeoff_deductions_exceed),
                        color = MaterialTheme.colorScheme.error,
                        fontSize = AppFontSize.Small,
                        fontWeight = FontWeight.Bold
                    )
                } else {
                    TotalLine(
                        label = stringResource(R.string.takeoff_net_total),
                        value = result.netM3 ?: 0.0,
                        emphasised = true
                    )
                }
                if (result.refusedCount > 0) {
                    AppText(
                        stringResource(R.string.takeoff_refused_rows, result.refusedCount),
                        color = MaterialTheme.colorScheme.error,
                        fontSize = AppFontSize.Caption
                    )
                }
            }
        }
    }
}

@Composable
private fun TotalLine(label: String, value: Double, emphasised: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        AppText(
            label,
            fontSize = AppFontSize.Small,
            fontWeight = if (emphasised) FontWeight.Bold else FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        AppText(
            // LRI ... PDI: without the isolate an RTL paragraph pulls the superscript of م³ to the far side of the
            // number and the unit prints as "م 1.92 ³".
            text = "\u2066${TakeoffSheetCalculator.number(value)} ${stringResource(R.string.takeoff_unit_m3)}\u2069",
            role = AppTextRole.Result,
            fontSize = if (emphasised) 15.sp else 13.sp,
            fontWeight = if (emphasised) FontWeight.Bold else FontWeight.Normal,
            color = if (emphasised) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * One value cell. [typed] is what the keyboard last produced for this cell while it has focus, so a half-typed
 * number is not replaced by its rounded value; the number itself is [value], and the grid holds it.
 */
@Composable
private fun TakeoffNumberCell(
    label: String,
    unit: String,
    value: Double?,
    typed: String?,
    onValueChange: (String) -> Unit,
    onBlur: () -> Unit
) {
    val shown = typed ?: value?.let { TakeoffSheetCalculator.number(it) } ?: ""
    Column {
        CellLabel(label, unit)
        BasicTextField(
            value = shown,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                fontSize = AppFontSize.Body,
                color = MaterialTheme.colorScheme.onSurface
            ),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .width(72.dp)
                .height(40.dp)
                .onFocusChanged { if (!it.isFocused) onBlur() }
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(8.dp)
                )
                .padding(horizontal = 8.dp, vertical = 10.dp)
        )
    }
}

/** A text cell: the item number, the description, the note. Same box as a number cell, no number keyboard. */
@Composable
private fun TakeoffTextCell(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        if (label.isNotBlank()) CellLabel(label, "")
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                fontSize = AppFontSize.Body,
                color = MaterialTheme.colorScheme.onSurface
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(8.dp)
                )
                .padding(horizontal = 8.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun CellLabel(label: String, unit: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        AppText(
            label,
            fontSize = AppFontSize.Tiny,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (unit.isNotBlank()) {
            Spacer(Modifier.width(2.dp))
            AppText(
                unit,
                fontSize = AppFontSize.Tiny,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                maxLines = 1
            )
        }
    }
}

/** The page's saved state: the grid as text, so a rotation keeps every cell. */
private val takeoffGridSaver: Saver<TakeoffGrid, String> = Saver(
    save = { it.encode() },
    restore = { TakeoffGrid.decode(it) }
)
