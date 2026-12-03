package com.civileg.app.domain.calculations.utils

/**
 * The single bill-of-quantities row type. Quantities come from the design results;
 * a price exists only when the user entered a rate for the line. This replaces the
 * PDF reporter's BoqRow and the cost manager's nested BOQItem, two parallel shapes
 * for the same row that would otherwise drift.
 *
 * An unpriced line is not a zero-price line: [unitPrice] stays null, the sheet prints
 * NOT PRICED, and [total] contributes nothing, so a total over mixed rows is a partial
 * subtotal, never a project cost.
 */
data class BOQItem(
    /** Row number as printed on the sheet; empty when not numbered. */
    val item: String = "",
    /** What the row is (description text). */
    val name: String,
    val unit: String,
    val quantity: Double,
    /** User-entered rate per [unit]; null means NOT PRICED. Never a hard-coded fallback. */
    val unitPrice: Double? = null,
    /** Date the rate was entered (yyyy-MM-dd), printed beside the price; empty when unknown. */
    val priceDate: String = ""
) {
    /** Priced amount; zero when unpriced so totals over mixed rows stay partial subtotals. */
    val total: Double get() = quantity * (unitPrice ?: 0.0)

    /** True only when a user-entered rate exists for this line. */
    val priced: Boolean get() = unitPrice != null
}
