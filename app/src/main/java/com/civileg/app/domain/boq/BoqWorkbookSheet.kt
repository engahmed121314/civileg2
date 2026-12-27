// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

/**
 * The BOQ workbook as the office keeps it: 36 sheets, the trade sheets first and then one sheet per
 * item, each sheet a table of `م | بيان الأعمال | الوحدة | الكميه | الفئه | الإجمالى`.
 *
 * What is read out of a sheet is its items, not every numbered row: under each item the workbook
 * prints the item's own price analysis, whose lines restart their numbering at 1. An item is
 * therefore a numbered row whose number is greater than the number of the item before it in the same
 * sheet, and a numbered row that does not advance the item number is a line of that analysis. The
 * count of those lines is reported, so the reading can be checked against the file rather than
 * trusted.
 *
 * The line id keeps the sheet's position and the number the workbook prints (`7-49`), because the
 * workbook prints the same number twice for two different items (53 is both a ceiling and a handrail,
 * 63 and 67 repeat too). The printed number is kept as the line's own label, and it is never used as
 * a key: two lines that print 53 stay two lines.
 *
 * A line is pointed at a catalogue item by the number the workbook prints, and only when that number
 * reaches exactly one item. Where it reaches two, the unit the workbook prints separates them; where
 * it still reaches two, the line stays unmatched and is named in the report rather than guessed at.
 */
object BoqWorkbookSheet {

    private enum class Column(val labels: List<String>) {
        NO(listOf("م", "بند", "البند", "رقم", "رقم البند", "no", "no.", "#", "serial")),
        DESCRIPTION(
            listOf("بيان الأعمال", "بيان الاعمال", "البيان", "بيان", "الوصف", "وصف", "description", "item", "desc")
        ),
        UNIT(listOf("الوحدة", "وحدة", "وحدة القياس", "unit", "uom", "u/m")),
        QUANTITY(listOf("الكمية", "الكميه", "كمية", "qty", "quantity")),
        RATE(listOf("الفئة", "الفئه", "فئة", "rate", "price")),
        AMOUNT(listOf("الإجمالى", "الاجمالى", "إجمالى", "اجمالى", "الإجمالي", "الاجمالي", "total", "amount"))
    }

    private class Header(val row: Int, val columns: Map<Column, Int>) {
        fun column(column: Column): Int? = columns[column]

        fun text(cells: List<String>, column: Column): String {
            val index = columns[column] ?: return ""
            return cells.getOrNull(index)?.trim().orEmpty()
        }
    }

    fun parse(bytes: ByteArray, catalogue: Map<String, CatalogueItem> = BoqCatalogue.byId): WorkbookMapResult =
        when (val read = BoqXlsx.read(bytes)) {
            is BoqXlsx.ReadResult.Failure -> WorkbookMapResult.Failure(read.reason, ImportReport(0, 0))
            is BoqXlsx.ReadResult.Success -> parseSheets(read.sheets, catalogue)
        }

    fun parseSheets(
        sheets: List<BoqXlsx.Sheet>,
        catalogue: Map<String, CatalogueItem> = BoqCatalogue.byId
    ): WorkbookMapResult {
        val built = mutableListOf<WorkbookSheet>()
        val rejected = mutableListOf<RejectedEntry>()
        val warnings = mutableListOf<String>()
        var read = 0
        var analysisLines = 0

        sheets.forEachIndexed { index, sheet ->
            val order = index + 1
            val name = sheet.name.trim()
            val header = headerOf(sheet)
            if (header == null) {
                warnings += if (name.isEmpty()) {
                    "sheet $order has no name and no row of headings, so it is not read"
                } else {
                    "\"$name\" has no row naming its items and their unit, so it is not read"
                }
                return@forEachIndexed
            }

            val lines = mutableListOf<WorkbookLine>()
            var lastItemNo = 0
            for (rowIndex in (header.row + 1) until sheet.rows.size) {
                val cells = sheet.rows[rowIndex]
                if (cells.all { it.isBlank() }) continue
                val noText = header.text(cells, Column.NO)
                if (noText.isEmpty()) continue
                val printed = BoqSheets.whole(noText)
                if (printed == null) {
                    rejected += RejectedEntry(
                        "sheet ${order} row ${rowIndex + 1}",
                        "the item number \"$noText\" is not a whole number"
                    )
                    continue
                }
                read++
                // The workbook restarts its numbering at 1 for the price analysis under every item,
                // so a number that does not advance the item is a line of that analysis.
                if (printed <= lastItemNo) {
                    analysisLines++
                    continue
                }
                val description = header.text(cells, Column.DESCRIPTION)
                if (description.isEmpty()) {
                    rejected += RejectedEntry(
                        "sheet ${order} row ${rowIndex + 1}",
                        "item $printed has no description, so it cannot be shown as a line"
                    )
                    continue
                }
                lastItemNo = printed
                val unitLabel = header.text(cells, Column.UNIT)
                val unit = BoqUnit.fromLabel(unitLabel)
                val unitIsBlank = unitLabel.isEmpty()
                if (unitIsBlank) {
                    warnings += "sheet \"$name\" item $printed prints no unit, so the line will not be priced"
                }
                val key = matchCatalogue(printed, unit, unitIsBlank, catalogue, name, warnings)
                lines += WorkbookLine(
                    lineId = "$order-$printed",
                    order = lines.size + 1,
                    sourceNo = printed.toString(),
                    description = description,
                    unit = unit,
                    unitIsBlank = unitIsBlank,
                    catalogueKey = key
                )
            }
            built += WorkbookSheet(
                sheetId = order.toString(),
                order = order,
                nameAr = name,
                // The workbook prints its sheet names in Arabic only. The English name carries the
                // same text rather than a translation this reader would be inventing.
                nameEn = name,
                lines = lines
            )
        }

        if (analysisLines > 0) {
            warnings += "$analysisLines numbered row(s) under an item are its own price analysis, not items, and are not lines"
        }
        val report = ImportReport(read, built.sumOf { it.lines.size }, rejected, warnings)
        if (built.none { it.lines.isNotEmpty() }) {
            return WorkbookMapResult.Failure(
                "No sheet in the workbook has a row naming its items and their unit",
                report
            )
        }
        return WorkbookMapResult.Success(WorkbookMap(MapSource.IMPORTED, built), report)
    }

    // ── the headings, and the item each line points at ──────────────────────────────────────

    private fun headerOf(sheet: BoqXlsx.Sheet): Header? {
        for (rowIndex in 0 until minOf(12, sheet.rows.size)) {
            val cells = sheet.rows[rowIndex]
            val columns = mutableMapOf<Column, Int>()
            cells.forEachIndexed { index, cell ->
                val label = BoqSheets.normalize(cell)
                if (label.isEmpty()) return@forEachIndexed
                val column = Column.entries.firstOrNull { entry -> entry.labels.any { BoqSheets.normalize(it) == label } }
                if (column != null && !columns.containsKey(column)) columns[column] = index
            }
            if (columns.containsKey(Column.NO) &&
                columns.containsKey(Column.DESCRIPTION) &&
                columns.containsKey(Column.UNIT)
            ) {
                return Header(rowIndex, columns)
            }
        }
        return null
    }

    /**
     * The catalogue item a line points at: the one item that prints this number, or the one item that
     * prints it in this line's unit. Anything else stays unmatched, with the reason in the report.
     */
    private fun matchCatalogue(
        printed: Int,
        unit: BoqUnit,
        unitIsBlank: Boolean,
        catalogue: Map<String, CatalogueItem>,
        sheetName: String,
        warnings: MutableList<String>
    ): String? {
        val candidates = catalogue.values.filter { BoqSheets.whole(it.sourceNo) == printed }
        if (candidates.isEmpty()) {
            warnings += "sheet \"$sheetName\" item $printed: no catalogue item prints this number, so the line is unmatched"
            return null
        }
        if (candidates.size == 1) return candidates.single().id
        if (!unitIsBlank) {
            val byUnit = candidates.filter { it.unit.code == unit.code }
            if (byUnit.size == 1) return byUnit.single().id
        }
        warnings += "sheet \"$sheetName\" item $printed: " + candidates.size +
            " catalogue items print this number (" + candidates.joinToString(", ") { it.id } +
            ") and the unit does not separate them, so the line is unmatched"
        return null
    }
}
