// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

/**
 * Measurement units of the quantities page.
 *
 * A unit knows its dimension and its size in the dimension's base unit. That is all the app is
 * allowed to know: any conversion that needs a number the app does not have (a thickness, a
 * density, a consumption) is a parameter the user supplies. Nothing here invents one.
 */

/** What a unit measures. Two units of the same dimension convert with no user input. */
enum class UnitDimension { VOLUME, AREA, LENGTH, MASS, COUNT, TIME, LUMP, OTHER }

/**
 * One unit. [code] is stable and language independent; the symbols are display only.
 * [sizeInBase] is the size of one unit in the dimension's base unit (m3, m2, m, ton, unit, day)
 * and is null when the unit has no fixed size.
 */
data class BoqUnit(
    val code: String,
    val dimension: UnitDimension,
    val symbolAr: String,
    val symbolEn: String,
    val sizeInBase: Double? = null
) {
    /** True when a price in this unit can be converted at all. */
    val convertible: Boolean get() = sizeInBase != null && dimension != UnitDimension.OTHER

    companion object {
        val M3 = BoqUnit("M3", UnitDimension.VOLUME, "م³", "m³", 1.0)
        val M2 = BoqUnit("M2", UnitDimension.AREA, "م²", "m²", 1.0)
        val LM = BoqUnit("LM", UnitDimension.LENGTH, "م.ط", "m", 1.0)
        val KG = BoqUnit("KG", UnitDimension.MASS, "كجم", "kg", 0.001)
        val TON = BoqUnit("TON", UnitDimension.MASS, "طن", "t", 1.0)
        val NO = BoqUnit("NO", UnitDimension.COUNT, "عدد", "no.", 1.0)
        val PIECE = BoqUnit("PIECE", UnitDimension.COUNT, "قطعة", "piece", 1.0)
        val BOARD = BoqUnit("BOARD", UnitDimension.COUNT, "لوح", "board", 1.0)
        val ROLL = BoqUnit("ROLL", UnitDimension.COUNT, "لفة", "roll", 1.0)
        /** A price printed per thousand pieces, as the price file prints bricks. */
        val THOUSAND = BoqUnit("THOUSAND", UnitDimension.COUNT, "ألف", "thousand", 1000.0)
        /** A container priced as one piece, such as a drum of bitumen. */
        val DRUM = BoqUnit("DRUM", UnitDimension.COUNT, "درام", "drum", 1.0)
        val DAY = BoqUnit("DAY", UnitDimension.TIME, "يوم", "day", 1.0)
        val MONTH = BoqUnit("MONTH", UnitDimension.TIME, "شهر", "month", 1.0)
        val LITER = BoqUnit("LITER", UnitDimension.VOLUME, "لتر", "litre", 0.001)
        val LUMP = BoqUnit("LUMP", UnitDimension.LUMP, "مقطوعية", "lump sum", 1.0)

        /** Units the price file and the catalogue use, for the import's validation. */
        val known: List<BoqUnit> =
            listOf(M3, M2, LM, KG, TON, NO, PIECE, BOARD, ROLL, THOUSAND, DRUM, DAY, MONTH, LITER, LUMP)

        /**
         * Reads a unit label exactly as the source file prints it. A label the app does not know
         * becomes an [UnitDimension.OTHER] unit that keeps its own text, so it is shown as written
         * and can never be converted into something else.
         */
        fun fromLabel(raw: String): BoqUnit {
            val t = raw.trim().replace("\u200f", "").replace("\u200e", "").replace(" ", "")
            if (t.isEmpty()) return BoqUnit("", UnitDimension.OTHER, raw.trim(), raw.trim(), null)
            // A file may carry the app's own code rather than a symbol, so a code round-trips before
            // the symbol table is consulted.
            known.firstOrNull { it.code.equals(t, ignoreCase = true) }?.let { return it }
            return when (t) {
                "م3", "م³", "م٣", "m3", "m³", "M3" -> M3
                "م2", "م²", "م٢", "m2", "m²", "M2" -> M2
                "م.ط", "م.ط.", "متر", "م", "م.طولى", "م.طول", "m", "lm", "LM", "مترطولى" -> LM
                "كجم", "كغ", "كج", "kg", "KG" -> KG
                "طن", "t", "ton", "TON" -> TON
                "عدد", "بالعدد", "حبة", "قطعة", "وحدة", "no", "NO" -> NO
                "لوح", "اللوح", "board", "BOARD" -> BOARD
                "لفة", "لفة100", "لفة 100" -> ROLL
                "ألفطوبة", "ألفطوب", "الفطوبة", "ألف", "الف" -> THOUSAND
                "درام", "برميل" -> DRUM
                "يوم", "يومية", "day", "DAY" -> DAY
                "شهر", "شهري", "month", "MONTH" -> MONTH
                "لتر", "litre", "liter", "L", "LITER" -> LITER
                "مقط", "مقطوعية", "مقطوع", "lump", "LS" -> LUMP
                else -> BoqUnit(raw.trim(), UnitDimension.OTHER, raw.trim(), raw.trim(), null)
            }
        }
    }
}

/**
 * A number the user must supply before a component can price an item. Each kind carries the unit
 * the number is entered in, so a screen never has to guess.
 */
enum class ParameterKind(
    val labelAr: String,
    val labelEn: String,
    val unitAr: String,
    val unitEn: String
) {
    THICKNESS_CM("سمك الطبقة", "Layer thickness", "سم", "cm"),
    DENSITY_T_PER_M3("الكثافة", "Density", "طن/م³", "t/m³"),
    CONSUMPTION_KG_PER_M2("استهلاك المادة", "Material consumption", "كجم/م²", "kg/m²"),
    PIECE_AREA_M2("مساحة الوحدة", "Area per unit", "م²/وحدة", "m²/unit"),
    UNITS_PER_M2("عدد الوحدات بالمتر المسطح", "Units per m²", "وحدة/م²", "unit/m²"),
    PRODUCTIVITY_M2_PER_DAY("إنتاجية العمالة", "Labour productivity", "م²/يوم", "m²/day"),
    WEIGHT_KG_PER_M("وزن المتر الطولي", "Weight per metre", "كجم/م", "kg/m"),
    SECTION_AREA_M2("مساحة المقطع", "Section area", "م²", "m²"),
    AREA_PER_LITER("التغطية", "Coverage", "م²/لتر", "m²/litre"),

    /**
     * The developed width of a stair section, tread plus riser. Granite stairs are measured by the
     * run and the stone is sold by area, so this is the width that turns one into the other.
     */
    DEVELOPED_WIDTH_M("عرض الدرجة الممتد (النائمة + القائمة)", "Developed width (tread + riser)", "م", "m")
}

/** The arithmetic that turns a component's price into a price per one item unit. */
enum class ConversionRule(val parameter: ParameterKind?) {
    /** Same dimension: only the sizes differ (kg and ton, litre and m3). */
    SAME_DIMENSION(null),
    THICKNESS(ParameterKind.THICKNESS_CM),
    DENSITY(ParameterKind.DENSITY_T_PER_M3),
    CONSUMPTION(ParameterKind.CONSUMPTION_KG_PER_M2),
    AREA_PER_PIECE(ParameterKind.PIECE_AREA_M2),
    UNITS_PER_AREA(ParameterKind.UNITS_PER_M2),
    PRODUCTIVITY(ParameterKind.PRODUCTIVITY_M2_PER_DAY),
    WEIGHT_PER_LENGTH(ParameterKind.WEIGHT_KG_PER_M),
    SECTION_AREA(ParameterKind.SECTION_AREA_M2),
    AREA_PER_LITRE(ParameterKind.AREA_PER_LITER),
    DEVELOPED_AREA(ParameterKind.DEVELOPED_WIDTH_M)
}

/** What converting one component's unit into the item's unit needs. */
data class ConversionPlan(val rule: ConversionRule) {
    /** The number the user must supply, or null when the conversion needs no input. */
    val parameter: ParameterKind? get() = rule.parameter
}

object BoqUnits {

    /**
     * The conversion plan for a component priced in [componentUnit] inside an item priced in
     * [itemUnit]. Null when the two cannot be converted at all.
     *
     * When the unit pair allows more than one rule (an area item with a counted component can be
     * "area per unit" or "units per area"), [requested] picks the one the recipe names. Without a
     * request the first listed rule is the default, and it is always the natural one for the pair.
     */
    fun plan(itemUnit: BoqUnit, componentUnit: BoqUnit, requested: ParameterKind? = null): ConversionPlan? {
        val allowed = allowedRules(itemUnit, componentUnit)
        if (allowed.isEmpty()) return null
        if (requested != null) {
            val hit = allowed.firstOrNull { it.parameter == requested } ?: return null
            return ConversionPlan(hit)
        }
        return ConversionPlan(allowed.first())
    }

    /** Every rule that can convert this pair, best first. */
    fun allowedRules(itemUnit: BoqUnit, componentUnit: BoqUnit): List<ConversionRule> {
        if (!itemUnit.convertible || !componentUnit.convertible) return emptyList()
        val i = itemUnit.dimension
        val c = componentUnit.dimension
        if (i == c) return listOf(ConversionRule.SAME_DIMENSION)
        return when {
            // An area item with a volume component is a layer: a thickness turns one into the
            // other. A liquid component is the exception, because paint and primer are priced by
            // the litre and are read through their coverage, not through a thickness.
            i == UnitDimension.AREA && c == UnitDimension.VOLUME ->
                if (componentUnit.code == BoqUnit.LITER.code)
                    listOf(ConversionRule.AREA_PER_LITRE, ConversionRule.THICKNESS)
                else listOf(ConversionRule.THICKNESS, ConversionRule.AREA_PER_LITRE)
            i == UnitDimension.VOLUME && c == UnitDimension.AREA ->
                if (itemUnit.code == BoqUnit.LITER.code)
                    listOf(ConversionRule.AREA_PER_LITRE, ConversionRule.THICKNESS)
                else listOf(ConversionRule.THICKNESS)
            i == UnitDimension.VOLUME && c == UnitDimension.MASS -> listOf(ConversionRule.DENSITY)
            i == UnitDimension.MASS && c == UnitDimension.VOLUME -> listOf(ConversionRule.DENSITY)
            i == UnitDimension.AREA && c == UnitDimension.MASS -> listOf(ConversionRule.CONSUMPTION)
            i == UnitDimension.MASS && c == UnitDimension.AREA -> listOf(ConversionRule.CONSUMPTION)
            // A counted component in an area item is read by the area of one piece first, which
            // is how doors, boards and panels are bought. Bricks are the other way round, a count
            // per square metre, and the recipe names that reading instead of the default.
            i == UnitDimension.AREA && c == UnitDimension.COUNT ->
                listOf(ConversionRule.AREA_PER_PIECE, ConversionRule.UNITS_PER_AREA)
            i == UnitDimension.COUNT && c == UnitDimension.AREA -> listOf(ConversionRule.AREA_PER_PIECE)
            i == UnitDimension.AREA && c == UnitDimension.TIME -> listOf(ConversionRule.PRODUCTIVITY)
            i == UnitDimension.TIME && c == UnitDimension.AREA -> listOf(ConversionRule.PRODUCTIVITY)
            i == UnitDimension.LENGTH && c == UnitDimension.MASS -> listOf(ConversionRule.WEIGHT_PER_LENGTH)
            i == UnitDimension.MASS && c == UnitDimension.LENGTH -> listOf(ConversionRule.WEIGHT_PER_LENGTH)
            i == UnitDimension.VOLUME && c == UnitDimension.LENGTH -> listOf(ConversionRule.SECTION_AREA)
            i == UnitDimension.LENGTH && c == UnitDimension.VOLUME -> listOf(ConversionRule.SECTION_AREA)

            // A material sold by area inside an item measured by run. A linear metre of stair
            // carries the developed width of its tread plus riser as square metres of granite, so
            // the pair is legitimate and needs one width from the user.
            i == UnitDimension.LENGTH && c == UnitDimension.AREA -> listOf(ConversionRule.DEVELOPED_AREA)

            // The mirror case is not the same thing and is left impossible on purpose. An item
            // measured by area cannot be filled by a material sold by length, whatever width is
            // assumed, which is why the م.ط printed on the epoxy paint row (item 31) stays a
            // source error rather than a missing parameter.
            else -> emptyList()
        }
    }

    /**
     * How many [componentUnit]s make one [itemUnit], using [parameter] when the rule needs one.
     * Null when the plan needs a parameter and none was supplied: the caller must report the
     * missing parameter and price nothing. A parameter of zero or less is not a value and is
     * treated the same way.
     */
    fun unitsPerItemUnit(
        plan: ConversionPlan,
        itemUnit: BoqUnit,
        componentUnit: BoqUnit,
        parameter: Double? = null
    ): Double? {
        val itemSize = itemUnit.sizeInBase ?: return null
        val componentSize = componentUnit.sizeInBase ?: return null
        if (componentSize <= 0.0 || itemSize <= 0.0) return null
        val p = parameter
        if (plan.rule.parameter != null && (p == null || !p.isFinite() || p <= 0.0)) return null
        val value = p ?: 1.0
        val factor = when (plan.rule) {
            // Both units measure the same thing, so the item unit holds this many component units.
            ConversionRule.SAME_DIMENSION -> itemSize / componentSize

            // Item m3, component m2: square metres per cubic metre = 100 / thickness in cm.
            // Item m2, component m3: cubic metres per square metre = thickness in cm / 100.
            ConversionRule.THICKNESS ->
                if (itemUnit.dimension == UnitDimension.VOLUME) 100.0 / value else value / 100.0

            // Density is entered in tons per m3. Component units per m3 = density / component size in tons.
            ConversionRule.DENSITY ->
                if (itemUnit.dimension == UnitDimension.VOLUME) value / componentSize
                else itemSize / (value * componentSize)

            // Consumption is entered in kg per m2.
            ConversionRule.CONSUMPTION ->
                if (itemUnit.dimension == UnitDimension.AREA) (value / 1000.0) / componentSize
                else (itemSize * 1000.0) / (value * componentSize)

            // Both count parameters are entered in real pieces, so a component priced per thousand
            // pieces is divided by its own size.
            ConversionRule.AREA_PER_PIECE ->
                if (itemUnit.dimension == UnitDimension.AREA) 1.0 / (value * componentSize) else value / componentSize

            ConversionRule.UNITS_PER_AREA -> value / componentSize

            ConversionRule.PRODUCTIVITY ->
                if (itemUnit.dimension == UnitDimension.AREA) 1.0 / value else value / componentSize

            // Weight is entered in kg per metre.
            ConversionRule.WEIGHT_PER_LENGTH ->
                if (itemUnit.dimension == UnitDimension.LENGTH) (value / 1000.0) / componentSize
                else (itemSize * 1000.0) / (value * componentSize)

            // Section area is entered in m2: metres per m3 = 1 / area, cubic metres per metre = area.
            ConversionRule.SECTION_AREA ->
                if (itemUnit.dimension == UnitDimension.VOLUME) 1.0 / (value * componentSize) else value / componentSize

            // Coverage is entered in m2 per litre.
            ConversionRule.AREA_PER_LITRE ->
                if (itemUnit.dimension == UnitDimension.AREA) 1.0 / value else value / componentSize

            // Developed width is entered in metres: a linear metre of stair is that many square
            // metres of the material, and the mirror case divides by it.
            ConversionRule.DEVELOPED_AREA ->
                if (itemUnit.dimension == UnitDimension.LENGTH) value / componentSize
                else 1.0 / (value * componentSize)
        }
        return factor.takeIf { it.isFinite() && it > 0.0 }
    }
}
