// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * The build-up sheet: the workbook's own structure, the quantities the user measured, and the rates
 * they entered or imported, in three layers — element, quantity, rate.
 *
 * Five rules hold in this file and they are the reason it exists as its own layer:
 *  1. A rate is four values that travel together — value, currency, region, date — and none of them
 *     is optional. A number missing any one of them is not a rate and is refused at entry.
 *  2. The region is decided once for the project. A row's rate carries its own region, and a rate
 *     from another region does not price this project's row. Choosing the project region therefore
 *     resolves a region question once, and it resolves nothing else: it never supplies a unit the
 *     source does not print, and it never overrides an item whose unit contradicts its description.
 *  3. A row that cannot be priced is a named gap. It is not zero, it is never averaged, and it never
 *     enters a subtotal.
 *  4. Money is never summed across currencies. One currency gives a subtotal and a total; more than
 *     one gives a subtotal per currency and a blocked combined total that says so.
 *  5. The workbook's line order and line ids are what the page prints. The catalogue key rides
 *     beside them.
 */

/** The region the project is priced in: the country and the currency of its prices. */
data class ProjectRegion(val country: Country, val currency: String) {

    init {
        require(currency.isNotBlank()) { "A project region carries the currency of its country" }
    }

    companion object {
        /** Null when [currency] is not a three-letter code: a project region without one cannot price. */
        fun of(country: Country, currency: String): ProjectRegion? {
            val code = currency.trim().uppercase()
            return if (code.length == 3 && code.all { it in 'A'..'Z' }) ProjectRegion(country, code) else null
        }
    }
}

/** The ISO currency of each country the price file covers. A country fact, not a price. */
object ProjectCurrencies {
    fun defaultFor(country: Country): String = when (country) {
        Country.EGYPT -> "EGP"
        Country.SAUDI -> "SAR"
        Country.UAE -> "AED"
    }
}

enum class RateOrigin(val labelAr: String, val labelEn: String) {
    MANUAL("مُدخل يدوي", "entered by hand"),
    IMPORTED("مستورد من ملف", "imported from a file")
}

/** Why a rate was refused at entry. Always a reason, never a silent drop. */
enum class RateProblem(val labelAr: String, val labelEn: String) {
    NO_VALUE("السعر غير مكتوب", "the rate has no value"),
    NO_CURRENCY("العملة غير مكتوبة", "the rate has no currency"),
    NO_REGION("الدولة غير مكتوبة", "the rate has no region"),
    NO_DATE("تاريخ السعر غير مكتوب", "the rate has no date"),
    BAD_DATE("تاريخ السعر ليس تاريخاً", "the rate's date is not a date")
}

/**
 * How precisely a rate's date is known.
 *
 * A price list may state the day a price was valid, or only the month it belongs to. The difference
 * is carried rather than flattened: a rate known to the month prints its month, and only a rate
 * known to the day prints a day.
 */
enum class DatePrecision { DAY, MONTH }

/**
 * One rate. The four values are the value, its currency, the region it was priced in, and the date
 * it was valid on. [origin] and [source] say where it came from, so a number on the page can always
 * be traced; they do not replace any of the four.
 */
data class RateStamp(
    val value: Double,
    val currency: String,
    val region: Country,
    /**
     * ISO `yyyy-MM-dd`, the day the price was valid. Kept as text so it prints exactly as entered.
     * On a composite this is the day its newest component was priced.
     */
    val date: String,
    val origin: RateOrigin,
    val source: String = "",
    /**
     * How well [date] is known. A file that states only the month a price belongs to gives
     * [DatePrecision.MONTH], and every surface then prints the month rather than a day it was never
     * told. Null only on a record stored before this field existed: such a record's date is the day
     * it was written as, and it prints that.
     */
    val datePrecision: DatePrecision? = DatePrecision.DAY,
    /**
     * True when the rate is a sum of rows that were not all priced on the same day. [date] is then the
     * latest of them and [pricedFrom] says how far back the sum reaches.
     */
    val mixedDates: Boolean = false,
    /** The earliest day any component of the sum was priced. Empty on a rate that is not a composite. */
    val pricedFrom: String = "",
    /** How many rows the sum was built from. Zero on a rate that is not a composite. */
    val componentCount: Int = 0
) {
    val valid: Boolean
        get() = value.isFinite() && value > 0.0 && currency.isNotBlank() && BoqDates.isIsoDate(date)

    /**
     * The day as the page prints it.
     *
     * A composite whose rows were priced on different days prints the range it was built over and how
     * many rows it came from, because one bare day there would claim every component was priced on it.
     * The range lives here, on the stamp, rather than being worked out again by whoever prints it: a
     * surface that recomputes it would print a bare date the moment it forgot to. A composite whose
     * rows share one day prints that day and says nothing about a range.
     */
    fun dateLabel(arabic: Boolean): String = when {
        !mixedDates || pricedFrom.isBlank() -> printDate(date, arabic)
        arabic -> "مسعّر من " + printDate(pricedFrom, arabic) + " إلى " + printDate(date, arabic) +
            "، مركّب من " + componentCount + " صف، الأحدث " + printDate(date, arabic)
        else -> "priced " + printDate(pricedFrom, arabic) + " to " + printDate(date, arabic) +
            ", composite of " + componentCount + " rows, latest " + printDate(date, arabic)
    }

    /** A date as this rate knows it: the month when only the month was stated, the day when it was. */
    private fun printDate(iso: String, arabic: Boolean): String =
        if (datePrecision == DatePrecision.MONTH) BoqSheets.monthLabel(iso, arabic) else iso

    companion object {
        fun of(
            value: Double?,
            currency: String?,
            region: Country?,
            date: String?,
            origin: RateOrigin = RateOrigin.MANUAL,
            source: String = "",
            precision: DatePrecision = DatePrecision.DAY
        ): RateStampResult {
            if (value == null || !value.isFinite() || value <= 0.0) return RateStampResult.Refused(RateProblem.NO_VALUE)
            val code = currency?.trim()?.uppercase().orEmpty()
            if (code.length != 3 || !code.all { it in 'A'..'Z' }) return RateStampResult.Refused(RateProblem.NO_CURRENCY)
            if (region == null) return RateStampResult.Refused(RateProblem.NO_REGION)
            val day = date?.trim().orEmpty()
            if (day.isEmpty()) return RateStampResult.Refused(RateProblem.NO_DATE)
            if (!BoqDates.isIsoDate(day)) return RateStampResult.Refused(RateProblem.BAD_DATE)
            return RateStampResult.Accepted(
                RateStamp(value, code, region, day, origin, source, datePrecision = precision)
            )
        }
    }
}

sealed class RateStampResult {
    data class Accepted(val stamp: RateStamp) : RateStampResult()
    data class Refused(val problem: RateProblem) : RateStampResult()
}

object BoqDates {

    fun isIsoDate(text: String): Boolean = try {
        LocalDate.parse(text.trim())
        true
    } catch (e: DateTimeParseException) {
        false
    }

    /**
     * An .xlsx cell holding a date holds a day count from 1899-12-30, which is the date the sheet
     * format counts from. The conversion is the file format's own definition, not a chosen default;
     * a count outside 1970..2100 is refused as not a date rather than converted into one.
     */
    fun fromExcelSerial(serial: Double): String? {
        if (!serial.isFinite() || serial < 25569.0 || serial > 73415.0) return null
        return try {
            LocalDate.of(1899, 12, 30).plusDays(serial.toLong()).toString()
        } catch (e: Exception) {
            null
        }
    }
}

/** Why a row is not priced. Each kind is shown by name on the row and counted in the total. */
enum class BuildUpGapKind(val labelAr: String, val labelEn: String) {
    BLANK_UNIT(
        "المصدر لا يكتب وحدة لهذا السطر",
        "the source prints no unit for this line"
    ),
    UNMATCHED(
        "السطر غير مربوط ببند في الكتالوج",
        "the line is not matched to a catalogue item"
    ),
    ELEMENT_UNIT_CONFLICT(
        "وحدة السطر تخالف وحدة بندها في الكتالوج",
        "the line's unit is not its catalogue item's unit"
    ),
    SOURCE_UNIT_CONFLICT(
        "وحدة البند تخالف بيانه في المصدر",
        "the item's unit contradicts its own description in the source"
    ),
    NO_RATE(
        "لا يوجد سعر",
        "no rate"
    ),
    UNIT_MISMATCH(
        "وحدة السعر ليست وحدة البند",
        "the rate's unit is not the element's unit"
    ),
    WRONG_REGION(
        "السعر مسعّر في منطقة أخرى",
        "the rate is priced in another region"
    )
}

data class BuildUpGap(val kind: BuildUpGapKind, val detail: String = "")

/** Something the reader has to see on a row that is nevertheless priced. */
enum class BuildUpWarning(val labelAr: String, val labelEn: String) {
    CURRENCY_DIFFERS(
        "عملة السعر ليست عملة المشروع، ولها مجموعها وحده",
        "the rate's currency is not the project currency, and is subtotalled on its own"
    )
}

/** What the user put on one workbook line. The quantity is always in the line's own unit. */
data class BuildUpEntry(
    val lineId: String,
    val quantity: Double? = null,
    val rate: RateStamp? = null,
    /** The unit the rate is per. Null for a rate entered by hand: the element owns its unit. */
    val rateUnit: BoqUnit? = null
)

/** One row of the build-up sheet. */
data class BuildUpRow(
    val sheetId: String,
    val line: WorkbookLine,
    val quantity: Double?,
    val rate: RateStamp?,
    val gap: BuildUpGap?,
    val warnings: List<BuildUpWarning>,
    val amount: Double?
) {
    val priced: Boolean get() = amount != null

    /** Priced but not measured yet: not a gap, and not in any total. */
    val pricedNotMeasured: Boolean
        get() = gap == null && rate != null && (quantity == null || quantity <= 0.0)

    val currency: String? get() = if (priced) rate?.currency else null
}

/** One currency's subtotal. Rows in another currency never enter it. */
data class CurrencySubtotal(val currency: String, val amount: Double, val pricedCount: Int)

/** A gap named on the page with the lines that carry it. */
data class NamedGap(val kind: BuildUpGapKind, val count: Int, val lineIds: List<String>)

/** Why a combined total is not printed. */
enum class TotalBlock(val labelAr: String, val labelEn: String) {
    MIXED_CURRENCY(
        "الإجمالي موقوف: الصفوف بأكثر من عملة",
        "combined total blocked: the rows are in more than one currency"
    )
}

data class BuildUpTotals(
    /** Per currency, sorted by code. Always shown; never merged. */
    val subtotals: List<CurrencySubtotal>,
    /** The total, printed only when every priced row is in one currency. */
    val combined: Double?,
    val block: TotalBlock?,
    val pricedCount: Int,
    /** Priced rows the user has not measured. They are outstanding, and they are not zero. */
    val pricedNotMeasuredCount: Int,
    /** Rows with a named gap. Counted so the total can say how many are missing. */
    val unpricedCount: Int,
    val gaps: List<NamedGap>
) {
    val complete: Boolean
        get() = unpricedCount == 0 && pricedNotMeasuredCount == 0 && pricedCount > 0

    val currency: String? get() = subtotals.singleOrNull()?.currency
}

/**
 * One row as the totals see it: priced with its currency and amount, or carrying the gap that keeps
 * it out. Both pages build their totals from these, so the estimate tab and the build-up sheet add
 * money up the same way, and refuse a combined total for the same reason.
 */
data class TotalsInput(
    val id: String,
    val currency: String?,
    val amount: Double?,
    val gap: BuildUpGapKind?,
    val pricedNotMeasured: Boolean = false
)

data class SheetBuildUp(
    val sheet: WorkbookSheet,
    val rows: List<BuildUpRow>,
    val totals: BuildUpTotals
)

data class BuildUpResult(
    val region: ProjectRegion,
    val mapSource: MapSource,
    val sheets: List<SheetBuildUp>,
    val rows: List<BuildUpRow>,
    val totals: BuildUpTotals
) {
    fun sheet(sheetId: String): SheetBuildUp? = sheets.firstOrNull { it.sheet.sheetId == sheetId }
}

object BoqBuildUp {

    fun build(
        region: ProjectRegion,
        map: WorkbookMap,
        entries: Map<String, BuildUpEntry>,
        catalogue: Map<String, CatalogueItem> = BoqCatalogue.byId
    ): BuildUpResult {
        val sheets = map.sheets.map { sheet ->
            val rows = sheet.lines.map { line -> row(sheet.sheetId, line, entries[line.lineId], region, catalogue) }
            SheetBuildUp(sheet, rows, totals(rows))
        }
        val allRows = sheets.flatMap { it.rows }
        return BuildUpResult(region, map.source, sheets, allRows, totals(allRows))
    }

    fun row(
        sheetId: String,
        line: WorkbookLine,
        entry: BuildUpEntry?,
        region: ProjectRegion,
        catalogue: Map<String, CatalogueItem> = BoqCatalogue.byId
    ): BuildUpRow {
        val item = line.catalogueKey?.let { catalogue[it] }
        val rate = entry?.rate
        val gap = when {
            // The source prints no unit, so nothing can be measured against it. No region choice
            // and no rate can supply a unit the workbook does not state.
            line.unitIsBlank -> BuildUpGap(BuildUpGapKind.BLANK_UNIT)
            line.catalogueKey == null || item == null ->
                BuildUpGap(BuildUpGapKind.UNMATCHED, line.catalogueKey ?: "")
            // The workbook line and the catalogue item it points at must agree on the unit; when
            // they do not, the rate and the quantity are in two different measurements.
            line.unit.code != item.unit.code ->
                BuildUpGap(BuildUpGapKind.ELEMENT_UNIT_CONFLICT, "${item.unit.symbolEn} / ${line.unit.symbolEn}")
            // The item's own unit contradicts its own description in the source. The project region
            // has no say here: this is a defect in the source, not a regional difference.
            item.dataIssue == DataIssue.UNIT_CONFLICT ->
                BuildUpGap(BuildUpGapKind.SOURCE_UNIT_CONFLICT, item.id)
            rate == null -> BuildUpGap(BuildUpGapKind.NO_RATE)
            !rate.valid -> BuildUpGap(BuildUpGapKind.NO_RATE, rate.date)
            entry.rateUnit != null && entry.rateUnit.code != line.unit.code ->
                BuildUpGap(BuildUpGapKind.UNIT_MISMATCH, "${entry.rateUnit.symbolEn} / ${line.unit.symbolEn}")
            rate.region != region.country ->
                BuildUpGap(BuildUpGapKind.WRONG_REGION, rate.region.labelEn)
            else -> null
        }
        val quantity = entry?.quantity?.takeIf { it.isFinite() && it > 0.0 }
        val priced = gap == null && rate != null
        val amount = if (priced && quantity != null) rate!!.value * quantity else null
        val warnings = if (priced && rate!!.currency != region.currency) {
            listOf(BuildUpWarning.CURRENCY_DIFFERS)
        } else {
            emptyList()
        }
        return BuildUpRow(sheetId, line, quantity, rate, gap, warnings, amount)
    }

    fun totals(rows: List<BuildUpRow>): BuildUpTotals = totalsOf(
        rows.map { row ->
            TotalsInput(
                id = row.line.lineId,
                currency = if (row.priced) row.rate?.currency else null,
                amount = row.amount,
                gap = row.gap?.kind,
                pricedNotMeasured = row.pricedNotMeasured
            )
        }
    )

    /**
     * The one place money is added up, for both pages. Rows are grouped by the currency they were
     * priced in; a combined total is printed only when there is one currency to print it in.
     */
    fun totalsOf(inputs: List<TotalsInput>): BuildUpTotals {
        val priced = inputs.filter { it.currency != null && it.amount != null }
        val subtotals = priced
            .groupBy { it.currency!! }
            .map { (currency, group) ->
                CurrencySubtotal(currency, group.sumOf { it.amount!! }, group.size)
            }
            .sortedBy { it.currency }
        val gaps = inputs.mapNotNull { input -> input.gap?.let { it to input.id } }
            .groupBy({ it.first }, { it.second })
            .map { (kind, ids) -> NamedGap(kind, ids.size, ids) }
            .sortedBy { it.kind.ordinal }
        return BuildUpTotals(
            subtotals = subtotals,
            combined = subtotals.singleOrNull()?.amount,
            block = if (subtotals.size > 1) TotalBlock.MIXED_CURRENCY else null,
            pricedCount = priced.size,
            pricedNotMeasuredCount = inputs.count { it.pricedNotMeasured },
            unpricedCount = inputs.count { it.gap != null },
            gaps = gaps
        )
    }

    /**
     * The bridge from the imported price table to the build-up sheet: [choices] names the price row
     * each line takes its rate from. The row keeps its own region, currency, date and unit, so a row
     * priced in another region, or in another unit, is refused on its line by name - it is never
     * dropped from the sheet and never re-stamped with this project's region. The quantity is left to
     * the caller: this says only where the rate comes from.
     */
    fun fromPriceTable(
        map: WorkbookMap,
        table: PriceTable,
        region: ProjectRegion,
        choices: Map<String, Int>
    ): Map<String, BuildUpEntry> {
        val entries = mutableMapOf<String, BuildUpEntry>()
        for (sheet in map.sheets) {
            for (line in sheet.lines) {
                val no = choices[line.lineId] ?: continue
                // A row number that is not in this project's country block may still exist in
                // another one; it is carried so the line can say which region it was priced in.
                val row = table.row(region.country, no) ?: table.rows.firstOrNull { it.no == no }
                entries[line.lineId] = BuildUpEntry(
                    lineId = line.lineId,
                    rate = row?.let { BoqPricing.stampOf(table, it) },
                    rateUnit = row?.unit
                )
            }
        }
        return entries
    }

    /**
     * Puts a rate the user typed on a line. The rate is stamped with the project's region and
     * currency, and the date is the day the user says the price was valid — asked for, never
     * filled with today's date behind their back.
     */
    fun withManualRate(
        entries: Map<String, BuildUpEntry>,
        lineId: String,
        value: Double?,
        date: String?,
        region: ProjectRegion,
        currency: String? = null,
        note: String = ""
    ): ManualRateResult {
        val stamp = RateStamp.of(
            value = value,
            currency = currency ?: region.currency,
            region = region.country,
            date = date,
            origin = RateOrigin.MANUAL,
            source = note
        )
        return when (stamp) {
            is RateStampResult.Refused -> ManualRateResult.Refused(stamp.problem)
            is RateStampResult.Accepted -> {
                val current = entries[lineId] ?: BuildUpEntry(lineId)
                ManualRateResult.Accepted(entries + (lineId to current.copy(rate = stamp.stamp, rateUnit = null)))
            }
        }
    }

    /** Removes the rate from a line. The quantity stays: measuring and pricing are separate. */
    fun withoutRate(entries: Map<String, BuildUpEntry>, lineId: String): Map<String, BuildUpEntry> {
        val current = entries[lineId] ?: return entries
        return entries + (lineId to current.copy(rate = null, rateUnit = null))
    }

    /** Records a measured quantity. Zero and negative are not measurements, so they clear the field. */
    fun withQuantity(entries: Map<String, BuildUpEntry>, lineId: String, quantity: Double?): Map<String, BuildUpEntry> {
        val current = entries[lineId] ?: BuildUpEntry(lineId)
        val value = quantity?.takeIf { it.isFinite() && it > 0.0 }
        return entries + (lineId to current.copy(quantity = value))
    }
}

sealed class ManualRateResult {
    data class Accepted(val entries: Map<String, BuildUpEntry>) : ManualRateResult()
    data class Refused(val problem: RateProblem) : ManualRateResult()
}
