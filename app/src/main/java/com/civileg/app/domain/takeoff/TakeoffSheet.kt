// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.takeoff

import java.util.Locale

/**
 * The office's takeoff sheet (دفتر حصر كميات), as data.
 *
 * Source: `takeoff_method.md` §2, §3 and §5, read out of `project (1).xlsx`. The office takes concrete in eight
 * sheets in the order it builds, foundation upwards, and every sheet carries the same row: رقم البند | البند | عدد |
 * مقاسات (طول، عرض، ارتفاع) | اضافة | خصم | الكمية | ملاحظات, in metres, with two totals at the foot.
 *
 * Three dimension conventions run through those sheets and they are not interchangeable: footings, tie beams and
 * beams are length x width x depth; column necks and ground columns are section area x height; the slab is area x
 * thickness. Excavation and plain concrete are length x depth, entered once per axis position, with the count
 * column present but not in the formula. So the field set is per sheet ([TakeoffConventions]) and the quantity is
 * a product of the fields the sheet actually uses - data, not one generic "dimensions" trio.
 *
 * Two divergences from the office's workbooks are deliberate, and they are the reason this is a model rather than a
 * transcription of the sheet:
 *  1. **Every deduction row counts.** The office's deduction total is a single hard-wired cell per sheet
 *     (الحفر!I39 = I17, العادية!I38 = I16, المسلحة!H25 = H23 − I23, سقف!H26 = H24 − I24, الكمرات!H38 = H36 − I36,
 *     and السملات has none at all), so a second deduction row is silently ignored. Here the column is summed and
 *     the deduction total is reported as its own line beside the additions.
 *  2. **A row with a missing dimension is refused, not measured without it.** 31 of the office's 71 tie-beam rows
 *     carry no width and a formula that drops it, so the quantity is length x height and the width is gone. Here
 *     the row comes back refused and names the field, so a dimension cannot disappear into a smaller number.
 *
 * And a guard the office has no equivalent of: if the deductions on a sheet exceed the additions, the sheet reports
 * that instead of a negative quantity of concrete ([TakeoffSheetResult.netM3] is null, [SheetState.DEDUCTIONS_EXCEED_ADDITIONS]).
 */

/** One of the office's eight sheets, or an element sheet this app designs and the office's set does not cover. */
enum class TakeoffSheet(
    val labelAr: String,
    val labelEn: String,
    /** True for the office's own eight: they are always in the tab strip, even with no rows. */
    val alwaysPresent: Boolean
) {
    EXCAVATION("الحفر", "Excavation", true),
    PLAIN_CONCRETE("العادية", "Plain concrete", true),
    REINFORCED_FOOTINGS("المسلحة", "Reinforced footings", true),
    TIE_BEAMS("السملات", "Tie beams", true),
    COLUMN_NECKS("رقاب الاعمدة", "Column necks", true),
    GROUND_COLUMNS("اعمدة الارضي", "Ground-floor columns", true),
    SLAB("سقف", "Slab", true),
    BEAMS("الكمرات", "Beams", true),

    FLAT_SLAB("بلاطة مسطحة", "Flat slab", false),
    RAFT("لبشة خرسانية", "Raft", false),
    PILE_CAP("هامة خوازيق", "Pile cap", false),
    STAIRS("سلالم", "Stairs", false),
    WALLS("حوائط", "Walls", false),
    TANKS("خزان مياه", "Water tank", false)
}

/** A value a row can carry. The office's own cells are طول، عرض، ارتفاع plus عدد; the rest are how it enters the others. */
enum class TakeoffField(val labelAr: String, val labelEn: String, val unitAr: String, val unitEn: String) {
    LENGTH("الطول", "Length", "م", "m"),
    WIDTH("العرض", "Width", "م", "m"),
    HEIGHT("الارتفاع", "Height", "م", "m"),

    /** The section area the office writes into the طول cell for column necks and ground columns. */
    AREA("مساحة المقطع", "Section area", "م²", "m²"),

    /** Slab, raft and stair thickness: the office writes it into the ارتفاع cell. */
    THICKNESS("السمك", "Thickness", "م", "m"),
    COUNT("عدد", "Number", "عدد", "no.")
}

/**
 * The cells a value can be entered in, in the order the office's sheet prints them: عدد, then the three مقاسات.
 * The number has a column of its own; it is not one of the three dimension cells.
 */
enum class TakeoffColumn(val labelAr: String, val labelEn: String) {
    COUNT("عدد", "Number"),
    LENGTH("طول", "Length"),
    WIDTH("عرض", "Width"),
    HEIGHT("ارتفاع", "Height")
}

/** Which of the three dimension cells a field is entered in, and in what order the row reads it. */
data class TakeoffFieldSpec(val field: TakeoffField, val column: TakeoffColumn)

/** One factor of a row's quantity: how many times one field. */
data class QuantityTerm(val coefficient: Double, val field: TakeoffField)

/** How a sheet measures its rows. */
sealed interface QuantityRule {
    /** A product of fields, in the order the basis line reads them: length x width x height x count. */
    data class Product(val terms: List<QuantityTerm>) : QuantityRule
}

/** Everything a sheet fixes about its rows: the fields it takes, where each is entered, and how it is measured. */
data class TakeoffConvention(
    val sheet: TakeoffSheet,
    val fields: List<TakeoffFieldSpec>,
    val rule: QuantityRule,
    /** What the office's own sheet does that a reader has to know, in one sentence. Empty when nothing does. */
    val noteAr: String = "",
    val noteEn: String = ""
) {
    /** The fields in the order the row's dimension cells read them. */
    val dimensionFields: List<TakeoffFieldSpec> get() = fields.filter { it.column != TakeoffColumn.COUNT }
    val counts: Boolean get() = fields.any { it.field == TakeoffField.COUNT }

    /** The field entered in a column, or null when this sheet does not use that cell. */
    fun fieldIn(column: TakeoffColumn): TakeoffField? = fields.firstOrNull { it.column == column }?.field
}

object TakeoffConventions {

    private fun terms(vararg terms: Pair<Double, TakeoffField>) = QuantityRule.Product(terms.map { QuantityTerm(it.first, it.second) })

    private val lengthWidthHeight = listOf(
        TakeoffFieldSpec(TakeoffField.LENGTH, TakeoffColumn.LENGTH),
        TakeoffFieldSpec(TakeoffField.WIDTH, TakeoffColumn.WIDTH),
        TakeoffFieldSpec(TakeoffField.HEIGHT, TakeoffColumn.HEIGHT),
        TakeoffFieldSpec(TakeoffField.COUNT, TakeoffColumn.COUNT)
    )

    /** The per-position sheets: the office enters عدد = 1 on every row and it is not in the formula. */
    private val perPosition = listOf(
        TakeoffFieldSpec(TakeoffField.LENGTH, TakeoffColumn.LENGTH),
        TakeoffFieldSpec(TakeoffField.HEIGHT, TakeoffColumn.HEIGHT)
    )

    private val conventions: Map<TakeoffSheet, TakeoffConvention> = listOf(
        TakeoffConvention(
            TakeoffSheet.EXCAVATION,
            perPosition,
            terms(1.0 to TakeoffField.LENGTH, 1.0 to TakeoffField.HEIGHT),
            noteAr = "صف لكل محور: العدد في الشيت الأصلي 1 ولا يدخل في المعادلة، فالموضعان المتطابقان صفان.",
            noteEn = "One row per axis position: the office's count is 1 and is not in the formula, so two identical positions are two rows."
        ),
        TakeoffConvention(
            TakeoffSheet.PLAIN_CONCRETE,
            perPosition,
            terms(1.0 to TakeoffField.LENGTH, 1.0 to TakeoffField.HEIGHT),
            noteAr = "صف لكل محور، مثل الحفر: الطول × الارتفاع، والعدد لا يدخل في المعادلة.",
            noteEn = "One row per axis position, as excavation: length x depth, with the count not in the formula."
        ),
        TakeoffConvention(
            TakeoffSheet.REINFORCED_FOOTINGS,
            lengthWidthHeight,
            terms(
                1.0 to TakeoffField.LENGTH, 1.0 to TakeoffField.WIDTH,
                1.0 to TakeoffField.HEIGHT, 1.0 to TakeoffField.COUNT
            ),
            noteAr = "الطول × العرض × الارتفاع × العدد.",
            noteEn = "Length x width x depth x number."
        ),
        TakeoffConvention(
            TakeoffSheet.TIE_BEAMS,
            lengthWidthHeight,
            terms(
                1.0 to TakeoffField.LENGTH, 1.0 to TakeoffField.WIDTH,
                1.0 to TakeoffField.HEIGHT, 1.0 to TakeoffField.COUNT
            ),
            noteAr = "الطول × العرض × الارتفاع × العدد. العرض مطلوب هنا: في الشيت الأصلي 31 صفا بلا عرض يسقط من المعادلة.",
            noteEn = "Length x width x depth x number. The width is required here: 31 of the office's rows carry none and drop it."
        ),
        TakeoffConvention(
            TakeoffSheet.COLUMN_NECKS,
            listOf(
                TakeoffFieldSpec(TakeoffField.AREA, TakeoffColumn.LENGTH),
                TakeoffFieldSpec(TakeoffField.COUNT, TakeoffColumn.COUNT)
            ),
            terms(1.0 to TakeoffField.AREA, 1.0 to TakeoffField.COUNT),
            noteAr = "مساحة المقطع × العدد: الشيت الأصلي يكتب المساحة في خانة الطول وارتفاعا = 1 لا يدخل في المعادلة.",
            noteEn = "Section area x number: the office writes the area in the length cell and carries a height of 1 that never enters the formula."
        ),
        TakeoffConvention(
            TakeoffSheet.GROUND_COLUMNS,
            listOf(
                TakeoffFieldSpec(TakeoffField.AREA, TakeoffColumn.LENGTH),
                TakeoffFieldSpec(TakeoffField.HEIGHT, TakeoffColumn.HEIGHT),
                TakeoffFieldSpec(TakeoffField.COUNT, TakeoffColumn.COUNT)
            ),
            terms(1.0 to TakeoffField.AREA, 1.0 to TakeoffField.HEIGHT, 1.0 to TakeoffField.COUNT),
            noteAr = "مساحة المقطع × الارتفاع × العدد، والمساحة تكتب في خانة الطول.",
            noteEn = "Section area x height x number."
        ),
        TakeoffConvention(
            TakeoffSheet.SLAB,
            listOf(
                TakeoffFieldSpec(TakeoffField.AREA, TakeoffColumn.LENGTH),
                TakeoffFieldSpec(TakeoffField.THICKNESS, TakeoffColumn.HEIGHT),
                TakeoffFieldSpec(TakeoffField.COUNT, TakeoffColumn.COUNT)
            ),
            terms(1.0 to TakeoffField.AREA, 1.0 to TakeoffField.THICKNESS, 1.0 to TakeoffField.COUNT),
            noteAr = "المساحة × السمك × العدد: الشيت الأصلي يكتب المساحة في الطول والسمك في الارتفاع.",
            noteEn = "Area x thickness x number: the office writes the area in the length cell and the thickness in the height cell."
        ),
        TakeoffConvention(
            TakeoffSheet.BEAMS,
            lengthWidthHeight,
            terms(
                1.0 to TakeoffField.LENGTH, 1.0 to TakeoffField.WIDTH,
                1.0 to TakeoffField.HEIGHT, 1.0 to TakeoffField.COUNT
            ),
            noteAr = "الطول × العرض × الارتفاع × العدد، مثل السملات.",
            noteEn = "Length x width x depth x number."
        ),

        // ── The element sheets this app designs and the office's eight do not cover ──────────────────────
        TakeoffConvention(
            TakeoffSheet.FLAT_SLAB,
            listOf(
                TakeoffFieldSpec(TakeoffField.AREA, TakeoffColumn.LENGTH),
                TakeoffFieldSpec(TakeoffField.THICKNESS, TakeoffColumn.HEIGHT),
                TakeoffFieldSpec(TakeoffField.COUNT, TakeoffColumn.COUNT)
            ),
            terms(1.0 to TakeoffField.AREA, 1.0 to TakeoffField.THICKNESS, 1.0 to TakeoffField.COUNT),
            noteAr = "تقاس كالبلاطة عند المكتب: المساحة × السمك × العدد. القطاعات الساقطة صفوف اضافة مستقلة.",
            noteEn = "Measured as the office measures a slab: area x thickness x number. Drop panels are their own addition rows."
        ),
        TakeoffConvention(
            TakeoffSheet.RAFT,
            listOf(
                TakeoffFieldSpec(TakeoffField.AREA, TakeoffColumn.LENGTH),
                TakeoffFieldSpec(TakeoffField.THICKNESS, TakeoffColumn.HEIGHT),
                TakeoffFieldSpec(TakeoffField.COUNT, TakeoffColumn.COUNT)
            ),
            terms(1.0 to TakeoffField.AREA, 1.0 to TakeoffField.THICKNESS, 1.0 to TakeoffField.COUNT),
            noteAr = "تقاس كالبلاطة عند المكتب: المساحة × السمك × العدد. الفتحات صفوف خصم والهبوطات صفوف اضافة.",
            noteEn = "Measured as the office measures a slab: area x thickness x number. Voids are deduction rows and drops are addition rows."
        ),
        TakeoffConvention(
            TakeoffSheet.PILE_CAP,
            lengthWidthHeight,
            terms(
                1.0 to TakeoffField.LENGTH, 1.0 to TakeoffField.WIDTH,
                1.0 to TakeoffField.HEIGHT, 1.0 to TakeoffField.COUNT
            ),
            noteAr = "تقاس كالقاعدة عند المكتب: شيت الهامة هو معادلة القواعد، الطول × العرض × الارتفاع × العدد.",
            noteEn = "Measured as the office measures a footing: its pile cap plate is the footings formula, length x width x depth x number."
        ),
        TakeoffConvention(
            TakeoffSheet.STAIRS,
            listOf(
                TakeoffFieldSpec(TakeoffField.AREA, TakeoffColumn.LENGTH),
                TakeoffFieldSpec(TakeoffField.THICKNESS, TakeoffColumn.HEIGHT),
                TakeoffFieldSpec(TakeoffField.COUNT, TakeoffColumn.COUNT)
            ),
            terms(1.0 to TakeoffField.AREA, 1.0 to TakeoffField.THICKNESS, 1.0 to TakeoffField.COUNT),
            noteAr = "الشيت الأصلي للسلالم هو شيت البلاطات نفسه: المساحة × سمك الشاحط × العدد، بلا طول مائل ولا حجم درجات.",
            noteEn = "The office's stairs file is its slabs plate: area x waist thickness x number, with no inclined length and no step volume."
        ),
        TakeoffConvention(
            TakeoffSheet.WALLS,
            listOf(
                TakeoffFieldSpec(TakeoffField.LENGTH, TakeoffColumn.LENGTH),
                TakeoffFieldSpec(TakeoffField.THICKNESS, TakeoffColumn.WIDTH),
                TakeoffFieldSpec(TakeoffField.HEIGHT, TakeoffColumn.HEIGHT),
                TakeoffFieldSpec(TakeoffField.COUNT, TakeoffColumn.COUNT)
            ),
            terms(
                1.0 to TakeoffField.LENGTH, 1.0 to TakeoffField.THICKNESS,
                1.0 to TakeoffField.HEIGHT, 1.0 to TakeoffField.COUNT
            ),
            noteAr = "الطول × السمك × الارتفاع × العدد: شيت الحوائط والقلب في المرجع هو المحيط × السمك × الارتفاع، والمحيط يكتب طولا.",
            noteEn = "Length x thickness x height x number: the office's core and shear-wall plate is perimeter x thickness x height, and the perimeter is entered as the length."
        ),
        TakeoffConvention(
            TakeoffSheet.TANKS,
            listOf(
                TakeoffFieldSpec(TakeoffField.LENGTH, TakeoffColumn.LENGTH),
                TakeoffFieldSpec(TakeoffField.THICKNESS, TakeoffColumn.WIDTH),
                TakeoffFieldSpec(TakeoffField.HEIGHT, TakeoffColumn.HEIGHT),
                TakeoffFieldSpec(TakeoffField.COUNT, TakeoffColumn.COUNT)
            ),
            terms(
                1.0 to TakeoffField.LENGTH, 1.0 to TakeoffField.THICKNESS,
                1.0 to TakeoffField.HEIGHT, 1.0 to TakeoffField.COUNT
            ),
            noteAr = "لا يوجد شيت خزانات في المرجع: جدار الخزان يقاس كحائط (الطول × السمك × الارتفاع) وقاعدته كبلاطة.",
            noteEn = "The reference set has no tank plate: a tank wall is measured as a wall (length x thickness x height) and its base as a slab."
        )
    ).associateBy { it.sheet }

    fun of(sheet: TakeoffSheet): TakeoffConvention = conventions.getValue(sheet)
}

/** The values a row carries, by field. A field a sheet does not use is simply absent. */
data class TakeoffDims(private val values: Map<TakeoffField, Double> = emptyMap()) {

    operator fun get(field: TakeoffField): Double? = values[field]

    fun with(field: TakeoffField, value: Double?): TakeoffDims =
        if (value == null) TakeoffDims(values - field) else TakeoffDims(values + (field to value))

    val isEmpty: Boolean get() = values.isEmpty()

    companion object {
        fun of(vararg values: Pair<TakeoffField, Double>) = TakeoffDims(values.toMap())
    }
}

/** Whether a row adds concrete to the sheet or takes it out. */
enum class TakeoffRowKind { ADDITION, DEDUCTION }

/** One row of a sheet. */
data class TakeoffRow(
    val id: String,
    val itemNo: String,
    val description: String,
    val dims: TakeoffDims,
    val kind: TakeoffRowKind = TakeoffRowKind.ADDITION,
    val note: String = ""
) {
    val count: Double? get() = dims[TakeoffField.COUNT]
}

/** What a row's quantity is, or why it has none. */
sealed interface RowQuantity {

    /**
     * The row measured, with the line that shows how: `1.2 x 0.8 x 0.5 x 4 = 1.92 m3`. The basis is what the page
     * prints under the number, so a reader can see the office's convention being applied rather than trusting it.
     */
    data class Measured(val quantityM3: Double, val basis: String) : RowQuantity

    /**
     * The row cannot be measured, and the field is named.
     *
     * @param missing fields the sheet needs that the row does not carry, or carries as zero or a negative number
     */
    data class Refused(val missing: List<TakeoffField>, val reason: String) : RowQuantity
}

data class TakeoffRowResult(val row: TakeoffRow, val quantity: RowQuantity)

/** What a sheet is, as a whole, after every row has been measured. */
enum class SheetState {
    /** No rows at all: for the app's own element sheets this keeps the sheet out of the tab strip. */
    EMPTY,

    /** At least one row is refused, so the sheet's total is not the whole sheet's quantity. */
    HAS_REFUSED_ROWS,

    /** The deduction rows are larger than the addition rows: the sheet says so instead of printing a negative. */
    DEDUCTIONS_EXCEED_ADDITIONS,

    /** Every row measured, additions and deductions reported. */
    OK
}

/**
 * A sheet's result.
 *
 * @param additionM3 the sum of every ADDITION row
 * @param deductionM3 the sum of every DEDUCTION row - every one of them, not one cell
 * @param netM3 additions minus deductions, or null when the deductions exceed the additions
 * @param refusedCount how many rows came back refused
 */
data class TakeoffSheetResult(
    val sheet: TakeoffSheet,
    val rows: List<TakeoffRowResult>,
    val additionM3: Double,
    val deductionM3: Double,
    val netM3: Double?,
    val refusedCount: Int,
    val state: SheetState
) {
    val isEmpty: Boolean get() = state == SheetState.EMPTY
}

object TakeoffSheetCalculator {

    /** Two amounts closer than this are the same amount: 1 mm3 on a cubic metre. */
    private const val EPSILON_M3 = 1e-9

    /**
     * Measure every row of a sheet and total it.
     *
     * A refused row contributes nothing, and the sheet says so in [TakeoffSheetResult.refusedCount] rather than
     * quietly measuring the rest and presenting the total as the sheet's quantity.
     */
    fun compute(sheet: TakeoffSheet, rows: List<TakeoffRow>): TakeoffSheetResult {
        val convention = TakeoffConventions.of(sheet)
        val results = rows.map { TakeoffRowResult(it, measure(convention, it)) }
        val addition = results.filter { it.row.kind == TakeoffRowKind.ADDITION }
            .sumOf { (it.quantity as? RowQuantity.Measured)?.quantityM3 ?: 0.0 }
        val deduction = results.filter { it.row.kind == TakeoffRowKind.DEDUCTION }
            .sumOf { (it.quantity as? RowQuantity.Measured)?.quantityM3 ?: 0.0 }
        val refused = results.count { it.quantity is RowQuantity.Refused }
        val net = addition - deduction
        val state = when {
            rows.isEmpty() -> SheetState.EMPTY
            refused > 0 -> SheetState.HAS_REFUSED_ROWS
            deduction - addition > EPSILON_M3 -> SheetState.DEDUCTIONS_EXCEED_ADDITIONS
            else -> SheetState.OK
        }
        return TakeoffSheetResult(
            sheet = sheet,
            rows = results,
            additionM3 = addition,
            deductionM3 = deduction,
            netM3 = if (state == SheetState.DEDUCTIONS_EXCEED_ADDITIONS) null else net.coerceAtLeast(0.0),
            refusedCount = refused,
            state = state
        )
    }

    /** One row's quantity, by the sheet's own convention. */
    fun measure(convention: TakeoffConvention, row: TakeoffRow): RowQuantity {
        val rule = convention.rule as QuantityRule.Product
        val missing = ArrayList<TakeoffField>()
        val values = ArrayList<Pair<QuantityTerm, Double>>(rule.terms.size)
        rule.terms.forEach { term ->
            val value = row.dims[term.field]
            if (value == null || !value.isFinite() || value <= 0.0) {
                if (missing.none { it == term.field }) missing.add(term.field)
            } else {
                values.add(term to value)
            }
        }
        if (missing.isNotEmpty()) {
            val names = missing.joinToString(", ") { it.labelEn }
            return RowQuantity.Refused(
                missing = missing,
                reason = "The row has no $names, so it is not measured. A quantity without it would be smaller " +
                    "than the concrete the element takes."
            )
        }
        val quantity = values.fold(1.0) { acc, (term, value) -> acc * term.coefficient * value }
        val basis = values.joinToString(" x ") { (term, value) ->
            if (term.coefficient == 1.0) number(value) else "${number(term.coefficient)} x ${number(value)}"
        } + " = ${number(quantity)} m3"
        return RowQuantity.Measured(quantity, basis)
    }

    /** A number as the sheet prints it: up to three places, no trailing zeros. */
    fun number(value: Double): String {
        if (!value.isFinite()) return "0"
        val rounded = String.format(Locale.US, "%.3f", value).trimEnd('0').trimEnd('.')
        return if (rounded.isEmpty() || rounded == "-0") "0" else rounded
    }
}

/**
 * The tab strip: the office's eight sheets always, then the element sheets this app adds, but only the ones that
 * carry rows. An empty sheet in the strip reads as a page that did not load.
 */
object TakeoffBook {

    /** The sheets to show, in the office's order, given what each sheet holds. */
    fun tabs(rowsBySheet: Map<TakeoffSheet, List<TakeoffRow>>): List<TakeoffSheet> =
        TakeoffSheet.entries.filter { sheet ->
            sheet.alwaysPresent || !rowsBySheet[sheet].isNullOrEmpty()
        }
}
