// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

import java.util.Locale

/**
 * The estimate as a spreadsheet file.
 *
 * Every item of the catalogue is written, not only the priced ones, and a row with no price leaves
 * its rate and amount empty with the reason in the source column. An empty cell is what a quantity
 * surveyor reads as "not priced"; a zero would read as free, which is the one thing this page must
 * never say.
 */
object BoqExport {

    /** The column headings, in the order the estimate is read. */
    fun header(arabic: Boolean): List<String> = if (arabic) listOf(
        "رقم البند",
        "Item description (source language)",
        "الوحدة",
        "الكمية",
        "سعر الوحدة",
        "القيمة",
        "مصدر السعر",
        "ملاحظات"
    ) else listOf(
        "Item",
        "Item description (source language)",
        "Unit",
        "Quantity",
        "Unit rate",
        "Amount",
        "Price source",
        "Notes"
    )

    /**
     * The whole estimate as CSV, with a byte order mark so Excel opens Arabic in the right
     * encoding without being asked.
     */
    fun toCsv(
        result: BoqWorkspaceResult,
        projectName: String,
        currency: String,
        arabic: Boolean
    ): String {
        val lines = mutableListOf<List<String>>()
        lines += header(arabic)
        for (row in result.rows) {
            val rate = row.resolution.unitRate
            lines += listOf(
                row.item.sourceNo,
                row.item.descriptionAr,
                row.item.unit.symbolAr,
                row.quantity?.let { quantity(it) } ?: "",
                rate?.let { money(it) } ?: "",
                row.amount?.let { money(it) } ?: "",
                sourceLabel(row.resolution.source, arabic),
                notes(row, arabic)
            )
        }
        val totals = result.totals
        val completion = if (totals.complete) {
            if (arabic) "مكتمل" else "Complete"
        } else {
            (if (arabic) "غير مكتمل: " else "Incomplete: ") +
                (if (arabic) "${totals.unpricedCount} بند" else "${totals.unpricedCount} items")
        }
        val combined = totals.combined
        if (totals.block == null) {
            lines += listOf(
                if (arabic) "الإجمالي" else "Subtotal",
                "",
                totals.currency ?: currency,
                "",
                "",
                if (totals.pricedCount == 0 || combined == null) "" else money(combined),
                completion,
                projectName
            )
        } else {
            // Two currencies are two subtotals, and no combined total at all: adding them would put
            // a figure on the page that is in no currency, which this page must never write.
            for (subtotal in totals.subtotals) {
                lines += listOf(
                    if (arabic) "الإجمالي" else "Subtotal",
                    "",
                    subtotal.currency,
                    "",
                    "",
                    money(subtotal.amount),
                    if (arabic) "${subtotal.pricedCount} بند" else "${subtotal.pricedCount} items",
                    ""
                )
            }
            lines += listOf(
                totals.block?.let { if (arabic) it.labelAr else it.labelEn }.orEmpty(),
                "", "", "", "", "", completion, projectName
            )
        }
        val text = lines.joinToString("\r\n") { line -> line.joinToString(",") { escape(it) } }
        return "\uFEFF" + text + "\r\n"
    }

    /** Where the rate came from, in the reader's language. Never blank. */
    fun sourceLabel(source: PriceSource, arabic: Boolean): String = when (source) {
        PriceSource.DIRECT -> if (arabic) "صف سعر" else "Price row"
        PriceSource.COMPOSITE -> if (arabic) "سعر مركب" else "Composite"
        PriceSource.OLD_RATE -> if (arabic) "سعر قديم للمراجعة" else "Old rate, review only"
        PriceSource.NONE -> if (arabic) "بدون سعر" else "No price"
    }

    /** Why a row has no rate, or the source defect it carries. Empty when there is nothing to say. */
    private fun notes(row: BoqRow, arabic: Boolean): String {
        val reason = row.resolution.waiting?.let { waiting ->
            when (waiting) {
                is PriceWaiting.NoPriceTable ->
                    if (arabic) "لم يتم استيراد جدول أسعار" else "no price table imported"
                is PriceWaiting.NoPriceChosen ->
                    if (arabic) "لم يتم اختيار سعر" else "no price chosen"
                is PriceWaiting.NotInRecipe ->
                    if (arabic) "لا يوجد بند في ملف البنود" else "not in the imported items"
                is PriceWaiting.NoPriceInSource ->
                    if (arabic) "المصدر يقول لا يوجد سعر" else "the source says there is no price"
                is PriceWaiting.NoPriceRow ->
                    if (arabic) "الصف ${waiting.no} غير موجود" else "row ${waiting.no} is not in the table"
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
                    if (arabic) "الرقم المطلوب لا ينطبق على هذه الوحدة" else "the parameter does not fit this unit"
                is PriceWaiting.SourceUnitConflict ->
                    if (arabic) "وحدة البند تخالف بيانه في المصدر" else "the item unit contradicts its own description in the source"
                is PriceWaiting.NoCurrency ->
                    if (arabic) "الملف لا يذكر عملة لهذا البلد" else "the file states no currency for this country"
                is PriceWaiting.RateRegionDiffers ->
                    if (arabic) "السعر مسعّر في ${waiting.rateRegion.labelAr}" else "the rate is priced in ${waiting.rateRegion.labelEn}"
                is PriceWaiting.IncompleteRate ->
                    if (arabic) waiting.problem.labelAr else waiting.problem.labelEn
            }
        }
        // A composite prints the range it was priced over, from its stamp, so the file never carries a
        // rate with a bare day that only one of its rows was priced on.
        val range = row.resolution.stamp?.takeIf { it.mixedDates }?.dateLabel(arabic)
        val issue = row.item.dataIssue?.let { if (arabic) "خطأ في المصدر لم يُصحَّح" else "source defect, not corrected" }
        return listOfNotNull(reason, range, issue).joinToString("; ")
    }

    /** Money always carries its two decimals, so a column of figures lines up and reads as money. */
    private fun money(value: Double): String = String.format(Locale.US, "%.2f", value)

    /** A quantity carries up to three decimals, and a whole metre is written as 12, not 12.000. */
    private fun quantity(value: Double): String {
        val rounded = String.format(Locale.US, "%.3f", value)
        return if (rounded.contains('.')) rounded.trimEnd('0').trimEnd('.') else rounded
    }

    private fun escape(value: String): String {
        val needsQuotes = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        val escaped = value.replace("\"", "\"\"")
        return if (needsQuotes) "\"$escaped\"" else escaped
    }
}
