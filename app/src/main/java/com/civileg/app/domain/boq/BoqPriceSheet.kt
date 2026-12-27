// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

import java.time.YearMonth

/**
 * The price table as the office sends it: an .xlsx with one sheet per country, a title line, a row of
 * headings, and then one row per price.
 *
 * The sheet a row sits on is the row's region, and the column its price sits in is the row's date,
 * because that column's heading names the month the price belongs to (`سعر نوفمبر 2026`). Neither is
 * guessed from the country's name: the file states both, and a file that states neither refuses the
 * row instead of pricing it.
 *
 * A month is not a day, so a price read from a month heading is stamped with the first day of that
 * month and the import says so, once per sheet, in the words the heading used. The alternative — the
 * day the file was opened, or today — would be a date no one wrote.
 *
 * What it refuses, with the row's own number and the reason:
 *  - a row with no unit, because a price with no unit prices nothing;
 *  - a row with no number, because a row the page cannot name cannot be shown or corrected;
 *  - a price that is not a number above zero, including the `-` the file prints where it has none;
 *  - a price column that states no month and a row with no date column to fall back on;
 *  - the same row number twice in one country, because a table cannot hold two prices for one row.
 */
object BoqPriceSheet {

    /** The headings the reader recognises, in both languages. */
    private enum class Column(val labels: List<String>) {
        NO(listOf("م", "رقم", "رقم البند", "no", "no.", "#", "serial")),
        DESCRIPTION(
            listOf("البيان", "بيان", "بيان البند", "الوصف", "وصف", "description", "item", "item description", "desc")
        ),
        UNIT(listOf("الوحدة", "وحدة", "وحدة القياس", "unit", "uom", "u/m")),
        CURRENCY(listOf("العملة", "عملة", "currency", "curr", "ccy")),
        DATE(listOf("التاريخ", "تاريخ السعر", "تاريخ", "date", "price date")),
        REGION(listOf("الدولة", "دولة", "المنطقة", "country", "region", "market"))
    }

    /** One column of prices, with the month its heading states. */
    private class PriceColumn(val index: Int, val heading: String, val month: YearMonth?)

    private class Header(val row: Int, val columns: Map<Column, Int>, val prices: List<PriceColumn>) {
        fun column(column: Column): Int? = columns[column]

        fun text(cells: List<String>, column: Column): String {
            val index = columns[column] ?: return ""
            return cells.getOrNull(index)?.trim().orEmpty()
        }
    }

    /**
     * Reads the file. [month] picks the column of prices to read; left null, the newest month the
     * file states is the one read, because that is the price list's current price.
     */
    fun parse(bytes: ByteArray, name: String = "price table", month: YearMonth? = null): PriceImportResult =
        when (val read = BoqXlsx.read(bytes)) {
            is BoqXlsx.ReadResult.Failure -> PriceImportResult.Failure(read.reason, ImportReport(0, 0))
            is BoqXlsx.ReadResult.Success -> parseSheets(read.sheets, name, month)
        }

    fun parseSheets(
        sheets: List<BoqXlsx.Sheet>,
        name: String = "price table",
        month: YearMonth? = null
    ): PriceImportResult {
        val accepted = mutableListOf<PriceRow>()
        val rejected = mutableListOf<RejectedEntry>()
        val warnings = mutableListOf<String>()
        val currencies = mutableMapOf<Country, String>()
        val bases = mutableListOf<String>()
        val seen = mutableSetOf<Pair<Country, Int>>()
        var read = 0
        var countrySheets = 0
        // Why a country sheet could not be read at all, so the failure says that rather than that
        // the file was empty.
        var columnProblem: String? = null

        for (sheet in sheets) {
            val country = countryOf(sheet.name)
            if (country == null) {
                warnings += "\"${sheet.name.trim()}\" is not a sheet of prices for a country the app prices; it is not read"
                continue
            }
            val header = headerOf(sheet)
            if (header == null) {
                warnings += "\"${sheet.name.trim()}\" has no row of price headings, so it is not read"
                continue
            }
            countrySheets++

            val statedCurrency = currencyOfSheet(sheet, header)
            val currency = statedCurrency ?: ProjectCurrencies.defaultFor(country)
            if (statedCurrency == null) {
                warnings += "\"${sheet.name.trim()}\" states no currency; ${country.labelEn} is priced in $currency"
            } else if (statedCurrency != ProjectCurrencies.defaultFor(country)) {
                warnings += "\"${sheet.name.trim()}\" states $statedCurrency for ${country.labelEn}, not " +
                    ProjectCurrencies.defaultFor(country) + "; $statedCurrency is used"
            }
            currencies[country] = currency

            val priceColumn = choosePriceColumn(header, month)
            if (priceColumn == null) {
                val problem = when {
                    month != null -> "\"${sheet.name.trim()}\" has no column priced for $month"
                    header.prices.size > 1 ->
                        "\"${sheet.name.trim()}\" has more than one column of prices and none of them says which month it is for"
                    else -> "\"${sheet.name.trim()}\" prices its rows in a column that states no month, " +
                        "and the file has no date column to say which day a price was valid"
                }
                warnings += problem
                if (columnProblem == null) columnProblem = problem
                continue
            }
            bases += priceColumn.heading
            val columnMonth = priceColumn.month
            var datedFromMonth = 0

            for (index in (header.row + 1) until sheet.rows.size) {
                val cells = sheet.rows[index]
                if (cells.all { it.isBlank() }) continue
                val noText = header.text(cells, Column.NO)
                val description = header.text(cells, Column.DESCRIPTION)
                val priceText = cells.getOrNull(priceColumn.index)?.trim().orEmpty()
                val no = BoqSheets.whole(noText)
                // A row with no number and no price is the section heading the file prints between
                // blocks of prices. It is navigation, not a price, so it is not a row that was read.
                if (no == null && priceText.isBlank()) continue
                read++
                val where = if (no != null) "row ${index + 1} (no. $no)" else "row ${index + 1}"

                if (no == null) {
                    rejected += RejectedEntry(where, "the row has a price but no row number")
                    continue
                }
                val unitLabel = header.text(cells, Column.UNIT)
                if (unitLabel.isEmpty()) {
                    rejected += RejectedEntry(where, "no unit")
                    continue
                }
                val price = BoqSheets.number(priceText)
                if (price == null || price <= 0.0) {
                    rejected += RejectedEntry(
                        where,
                        if (priceText.isEmpty()) "no price in the column headed \"${priceColumn.heading}\""
                        else "price \"$priceText\" is not a number above zero"
                    )
                    continue
                }
                val date = rowDate(header, cells, columnMonth)
                if (date == null) {
                    rejected += RejectedEntry(
                        where,
                        "no date: the column headed \"${priceColumn.heading}\" states no month and the row has no date"
                    )
                    continue
                }
                val rowCurrency = header.text(cells, Column.CURRENCY)
                if (rowCurrency.isNotEmpty() && !rowCurrency.equals(currency, ignoreCase = true)) {
                    rejected += RejectedEntry(
                        where,
                        "currency \"$rowCurrency\" is not $currency, the currency of ${country.labelEn}"
                    )
                    continue
                }
                val regionLabel = header.text(cells, Column.REGION)
                if (regionLabel.isNotEmpty() && Country.fromLabel(regionLabel) != country) {
                    rejected += RejectedEntry(
                        where,
                        "the row states \"$regionLabel\" on the ${country.labelEn} sheet"
                    )
                    continue
                }
                if (!seen.add(country to no)) {
                    rejected += RejectedEntry(where, "duplicate row $no for ${country.labelEn}")
                    continue
                }
                if (description.isEmpty()) {
                    warnings += "$where: no description, shown by its row number"
                }
                if (columnMonth != null && header.text(cells, Column.DATE).isEmpty()) datedFromMonth++
                val unit = BoqUnit.fromLabel(unitLabel)
                if (!unit.convertible) {
                    warnings += "$where: unit \"$unitLabel\" is not one the app can convert, kept as written"
                }
                accepted += PriceRow(
                    country = country,
                    no = no,
                    description = description,
                    unit = unit,
                    price = price,
                    date = date,
                    // The date came from the column's month, or from a date column that states a day.
                    datePrecision = if (header.text(cells, Column.DATE).isEmpty()) {
                        DatePrecision.MONTH
                    } else {
                        DatePrecision.DAY
                    }
                )
            }
            if (datedFromMonth > 0 && columnMonth != null) {
                warnings += "\"${sheet.name.trim()}\": $datedFromMonth row(s) are dated " +
                    BoqSheets.firstDay(columnMonth) + ", the first day of the month their column states (" +
                    priceColumn.heading + ")"
            }
        }

        val report = ImportReport(read, accepted.size, rejected, warnings)
        if (countrySheets == 0) {
            return PriceImportResult.Failure(
                "No sheet in the file is a sheet of prices for Egypt, Saudi Arabia or the UAE",
                report
            )
        }
        if (accepted.isEmpty()) {
            return PriceImportResult.Failure(
                columnProblem
                    ?: if (rejected.isEmpty()) "The file has no price rows" else "No row in the file could be accepted",
                report
            )
        }
        val distinctBases = bases.distinct()
        val basis = distinctBases.firstOrNull().orEmpty()
        return PriceImportResult.Success(
            PriceTable(name = name, basis = basis, currencies = currencies, rows = accepted),
            report
        )
    }

    // ── the sheet, its headings and its prices ──────────────────────────────────────────────

    /** The country a sheet prices, or null when the sheet is not one of them. */
    fun countryOf(sheetName: String): Country? {
        val key = BoqSheets.normalize(sheetName)
        if (key.isEmpty()) return null
        return when {
            key.contains("مصر") || key.contains("egypt") -> Country.EGYPT
            key.contains("السعودية") || key.contains("السعوديه") || key.contains("saudi") || key.contains("ksa") ->
                Country.SAUDI
            key.contains("الإمارات") || key.contains("الامارات") || key.contains("uae") ||
                key.contains("emirates") -> Country.UAE
            else -> null
        }
    }

    private fun headerOf(sheet: BoqXlsx.Sheet): Header? {
        for (rowIndex in 0 until minOf(12, sheet.rows.size)) {
            val cells = sheet.rows[rowIndex]
            val columns = mutableMapOf<Column, Int>()
            val prices = mutableListOf<PriceColumn>()
            cells.forEachIndexed { index, cell ->
                val label = BoqSheets.normalize(cell)
                if (label.isEmpty()) return@forEachIndexed
                val column = Column.entries.firstOrNull { entry -> entry.labels.any { BoqSheets.normalize(it) == label } }
                if (column != null) {
                    if (!columns.containsKey(column)) columns[column] = index
                    return@forEachIndexed
                }
                if (isPriceHeading(label)) prices += PriceColumn(index, cell.trim(), BoqSheets.monthOf(cell))
            }
            if (columns.containsKey(Column.DESCRIPTION) && columns.containsKey(Column.UNIT) && prices.isNotEmpty()) {
                return Header(rowIndex, columns, prices)
            }
        }
        return null
    }

    private fun isPriceHeading(label: String): Boolean =
        label.contains("سعر") || label.contains("price") || label.contains("rate")

    private fun choosePriceColumn(header: Header, month: YearMonth?): PriceColumn? {
        if (month != null) return header.prices.firstOrNull { it.month == month }
        val dated = header.prices.filter { it.month != null }
        if (dated.isNotEmpty()) return dated.maxByOrNull { it.month!! }
        // One column of prices with no month can still be read when the file dates its rows instead.
        return header.prices.singleOrNull()?.takeIf { header.column(Column.DATE) != null }
    }

    /** The currency the sheet's own title states, or null when it states none. */
    private fun currencyOfSheet(sheet: BoqXlsx.Sheet, header: Header): String? {
        for (index in 0 until header.row) {
            for (cell in sheet.rows[index]) {
                if (cell.isBlank()) continue
                BoqSheets.currencyIn(cell)?.let { return it }
            }
        }
        return null
    }

    private fun rowDate(header: Header, cells: List<String>, columnMonth: YearMonth?): String? {
        val stated = header.text(cells, Column.DATE)
        if (stated.isNotEmpty()) {
            if (BoqDates.isIsoDate(stated)) return stated
            BoqSheets.number(stated)?.let { serial -> BoqDates.fromExcelSerial(serial)?.let { return it } }
            return null
        }
        return columnMonth?.let { BoqSheets.firstDay(it) }
    }
}
