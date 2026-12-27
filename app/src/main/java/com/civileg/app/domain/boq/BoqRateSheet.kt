// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

import com.civileg.app.utils.NumericText

/**
 * Reading rates out of the user's own spreadsheet.
 *
 * The page keeps two ways in: a rate typed against the field that owns it, and a file. The file is an
 * .xlsx whose first row of headings names the columns, and the columns are the five things a line
 * needs plus what the rate must carry:
 *
 * | column | required | what it is |
 * | --- | --- | --- |
 * | `line` or `item` | one of them | the workbook line id, or the catalogue key when one line carries it |
 * | `rate` | yes | the value of the rate |
 * | `currency` | yes | the three-letter code the value is in |
 * | `region` | yes | the country the rate was priced in |
 * | `date` | yes | the day the price was valid, `yyyy-MM-dd` or a spreadsheet date cell |
 * | `quantity` | no | a measured quantity, in the line's own unit |
 * | `unit` | no | the unit the rate is per; when it is given it must be the line's unit |
 *
 * Every one of the four rate values is required per row. A row missing any of them is refused with
 * the reason and the row number, and it never becomes a rate with a default date, a guessed currency
 * or the project's region filled in behind the user's back.
 */
object BoqRateSheet {

    /** The headings the import recognises, in both languages, so the user's own sheet is not rewritten. */
    enum class Column(val labels: List<String>) {
        LINE(listOf("line", "lineid", "line no", "line number", "سطر", "رقم السطر", "كود السطر", "رقم سطر")),
        ITEM(listOf("item", "itemid", "item code", "بند", "كود البند", "كود بند", "رقم البند")),
        DESCRIPTION(listOf("description", "element", "البيان", "الوصف", "بيان البند")),
        UNIT(listOf("unit", "uom", "الوحدة", "وحدة", "وحدة القياس")),
        QUANTITY(listOf("quantity", "qty", "الكمية", "كمية")),
        RATE(listOf("rate", "unitrate", "price", "unit price", "سعر", "السعر", "سعر الوحدة", "سعر البند")),
        CURRENCY(listOf("currency", "curr", "العملة", "عملة")),
        REGION(listOf("region", "country", "market", "الدولة", "المنطقة", "دولة", "السوق")),
        DATE(listOf("date", "pricedate", "price date", "التاريخ", "تاريخ السعر", "تاريخ"))
    }

    sealed class Result {
        data class Success(val entries: List<BuildUpEntry>, val report: ImportReport) : Result()
        data class Failure(val reason: String, val report: ImportReport) : Result()
    }

    fun parse(
        bytes: ByteArray,
        map: WorkbookMap,
        region: ProjectRegion,
        sheetName: String? = null
    ): Result = when (val read = BoqXlsx.read(bytes)) {
        is BoqXlsx.ReadResult.Failure -> Result.Failure(read.reason, ImportReport(0, 0))
        is BoqXlsx.ReadResult.Success -> parseSheet(read.sheets, map, region, sheetName)
    }

    fun parseSheet(
        sheets: List<BoqXlsx.Sheet>,
        map: WorkbookMap,
        region: ProjectRegion,
        sheetName: String? = null
    ): Result {
        val chosen = when {
            sheetName == null -> sheets.firstOrNull { headerOf(it) != null }
            else -> sheets.firstOrNull { it.name.trim().equals(sheetName.trim(), ignoreCase = true) }
                ?: return Result.Failure("The workbook has no sheet named \"$sheetName\"", ImportReport(0, 0))
        } ?: return Result.Failure("No sheet in the file has a row of rate headings", ImportReport(0, 0))

        val header = headerOf(chosen)
            ?: return Result.Failure("No row of rate headings in sheet \"${chosen.name}\"", ImportReport(0, 0))
        val missing = buildList {
            if (header.column(Column.RATE) == null) add("rate")
            if (header.column(Column.CURRENCY) == null) add("currency")
            if (header.column(Column.REGION) == null) add("region")
            if (header.column(Column.DATE) == null) add("date")
            if (header.column(Column.LINE) == null && header.column(Column.ITEM) == null) add("line or item")
        }
        if (missing.isNotEmpty()) {
            return Result.Failure("The file is missing these columns: " + missing.joinToString(", "), ImportReport(0, 0))
        }

        val accepted = mutableListOf<BuildUpEntry>()
        val rejected = mutableListOf<RejectedEntry>()
        val warnings = mutableListOf<String>()
        val priced = mutableMapOf<String, Int>()
        var read = 0
        var otherRegion = 0
        var otherCurrency = 0

        for (index in (header.row + 1) until chosen.rows.size) {
            val cells = chosen.rows[index]
            if (cells.all { it.isBlank() }) continue
            read++
            val where = "row ${index + 1}"
            val lineId = resolveLine(cells, header, map)
            if (lineId is LineLookup.Failed) {
                rejected += RejectedEntry(where, lineId.reason)
                continue
            }
            val id = (lineId as LineLookup.Found).lineId
            val line = map.line(id)
            if (line == null) {
                rejected += RejectedEntry(where, "no workbook line \"$id\" in this project's structure")
                continue
            }
            val previous = priced[id]
            if (previous != null) {
                rejected += RejectedEntry(where, "line $id is already priced by row $previous")
                continue
            }

            val unitText = header.text(cells, Column.UNIT)
            if (unitText.isNotBlank()) {
                val unit = BoqUnit.fromLabel(unitText)
                if (line.unitIsBlank) {
                    rejected += RejectedEntry(where, "the workbook prints no unit for line $id, so no rate can price it")
                    continue
                }
                if (unit.code != line.unit.code) {
                    rejected += RejectedEntry(
                        where,
                        "unit \"$unitText\" is not line $id's unit (${line.unit.symbolEn})"
                    )
                    continue
                }
            }

            val quantityText = header.text(cells, Column.QUANTITY)
            val quantity = if (quantityText.isBlank()) null else number(quantityText)
            if (quantityText.isNotBlank() && (quantity == null || quantity <= 0.0)) {
                rejected += RejectedEntry(where, "quantity \"$quantityText\" is not a number above zero")
                continue
            }

            val rateText = header.text(cells, Column.RATE)
            val value = number(rateText)
            if (value == null || value <= 0.0) {
                rejected += RejectedEntry(where, "rate \"$rateText\" is not a number above zero")
                continue
            }
            val currencyText = header.text(cells, Column.CURRENCY)
            val country = Country.fromLabel(header.text(cells, Column.REGION))
            val dateText = header.text(cells, Column.DATE)
            val date = if (BoqDates.isIsoDate(dateText)) dateText.trim() else {
                number(dateText)?.let { BoqDates.fromExcelSerial(it) }
            }

            when (
                val stamp = RateStamp.of(
                    value = value,
                    currency = currencyText,
                    region = country,
                    date = date,
                    origin = RateOrigin.IMPORTED,
                    source = "${chosen.name}!${index + 1}"
                )
            ) {
                is RateStampResult.Refused -> {
                    rejected += RejectedEntry(where, "line $id: " + stamp.problem.labelEn)
                    continue
                }
                is RateStampResult.Accepted -> {
                    if (stamp.stamp.region != region.country) otherRegion++
                    if (stamp.stamp.currency != region.currency) otherCurrency++
                    priced[id] = index + 1
                    accepted += BuildUpEntry(
                        lineId = id,
                        quantity = quantity,
                        rate = stamp.stamp,
                        rateUnit = if (unitText.isBlank()) null else BoqUnit.fromLabel(unitText)
                    )
                }
            }
        }

        if (otherRegion > 0) {
            warnings += "$otherRegion row(s) are priced in another region; they are shown and not priced for this project"
        }
        if (otherCurrency > 0) {
            warnings += "$otherCurrency row(s) are in another currency; they are subtotalled on their own"
        }

        val report = ImportReport(read, accepted.size, rejected, warnings)
        if (accepted.isEmpty()) {
            return Result.Failure(
                if (rejected.isEmpty()) "The sheet has no rate rows" else "No row in the sheet could be accepted",
                report
            )
        }
        return Result.Success(accepted, report)
    }

    // ── the header and the line key ──────────────────────────────────────────────────────────

    private class Header(val row: Int, val columns: Map<Column, Int>) {
        fun column(column: Column): Int? = columns[column]

        fun text(cells: List<String>, column: Column): String {
            val index = columns[column] ?: return ""
            return cells.getOrNull(index)?.trim().orEmpty()
        }
    }

    /** The first row in the top of the sheet that names a rate and a way to reach the line. */
    private fun headerOf(sheet: BoqXlsx.Sheet): Header? {
        for (rowIndex in 0 until minOf(10, sheet.rows.size)) {
            val cells = sheet.rows[rowIndex]
            val columns = mutableMapOf<Column, Int>()
            cells.forEachIndexed { index, cell ->
                val column = columnOf(cell) ?: return@forEachIndexed
                if (!columns.containsKey(column)) columns[column] = index
            }
            val hasRate = columns.containsKey(Column.RATE)
            val hasKey = columns.containsKey(Column.LINE) || columns.containsKey(Column.ITEM)
            if (hasRate && hasKey) return Header(rowIndex, columns)
        }
        return null
    }

    private fun columnOf(cell: String): Column? {
        val label = normalize(cell)
        if (label.isEmpty()) return null
        return Column.entries.firstOrNull { column -> column.labels.any { normalize(it) == label } }
    }

    private fun normalize(text: String): String = text
        .trim()
        .lowercase()
        .replace("\u0640", "")
        .filterNot { it == ' ' || it == '_' || it == '-' || it == '.' || it == ':' }

    private sealed class LineLookup {
        data class Found(val lineId: String) : LineLookup()
        data class Failed(val reason: String) : LineLookup()
    }

    private fun resolveLine(cells: List<String>, header: Header, map: WorkbookMap): LineLookup {
        val lineId = header.text(cells, Column.LINE)
        if (lineId.isNotBlank()) return LineLookup.Found(lineId)
        val itemKey = header.text(cells, Column.ITEM)
        if (itemKey.isBlank()) return LineLookup.Failed("no line id and no item key on this row")
        val lines = map.linesForItem(itemKey)
        return when (lines.size) {
            0 -> LineLookup.Failed("no workbook line carries item \"$itemKey\"")
            1 -> LineLookup.Found(lines.single().lineId)
            else -> LineLookup.Failed(
                "\"$itemKey\" is carried by ${lines.size} workbook lines; name the line instead"
            )
        }
    }

    /**
     * A number as a spreadsheet prints it: grouped with commas, possibly in Arabic-Indic digits.
     * Anything that is not a number reads as null, so the row is refused instead of priced at zero.
     *
     * The rules are [NumericText]'s. This used to delete every separator it recognised - comma, U+066C, U+060C, a space,
     * a no-break space - and then parse what was left, so a malformed grouping was silently a different number: 1,25
     * became 125 and priced the line. Now a well-formed grouping is stripped and a malformed one reads as null, so the
     * line is refused.
     *
     * A space is asked for here and nowhere else. A workbook that groups in threes exports `1 250` with a regular or a
     * no-break space, and that is a machine's number, not a person's, so the import accepts it as a grouping separator
     * under the same well-formed rule as a comma. A typed field still refuses it.
     */
    fun number(raw: String): Double? {
        if (raw.isBlank()) return null
        return (NumericText.read(raw, spaceGrouping = true) as? NumericText.Read.Ok)?.value
    }
}
