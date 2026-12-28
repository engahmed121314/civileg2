package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.entities.SafetyCheckItem

/**
 * ACI 318M-14 18.7.2.1 and 18.7.4.1, and SBC 304-CR-18's parallel 18.7.2.1 and 18.7.4.1: the dimensional and longitudinal
 * steel limits a column of a special moment frame has to meet.
 *
 * One owner for both codes. The two print the same numbers, and the app has already paid once for two rows of one clause
 * that disagreed, so the clause text and the limits live here and the engines pass in their section.
 *
 * Every row is a verdict, not a note. A section below 300 mm comes back refused with the clause and the dimension it
 * needs, because a warning beside a finished design is the shape this app keeps having to remove. A member the chapter
 * does not govern comes back with one row saying so and why, rather than with nothing: silence is what let a 250 mm
 * column design as finished on both codes.
 */
object Chapter18ColumnLimits {

    /** 18.7.2.1(a): the shortest cross-sectional dimension, in mm. */
    const val MIN_DIMENSION_MM = 300.0

    /** 18.7.2.1(b): the ratio of the shortest dimension to the perpendicular one. */
    const val MIN_DIMENSION_RATIO = 0.4

    /** 18.7.4.1: the area of longitudinal reinforcement, as a fraction of Ag. */
    const val MIN_STEEL_RATIO = 0.01
    const val MAX_STEEL_RATIO = 0.06

    /**
     * The rows the card and the report print, in the order the chapter states them.
     *
     * [codeName] is the code as the page names it, so the citation reads the way the rest of the page does. The two
     * dimensions are the section's own; a section with one dimension (a circle) passes 18.7.2.1(b) by definition, which
     * is what [perpendicularDimensionMm] being equal to [minimumDimensionMm] expresses.
     */
    fun checks(
        codeName: String,
        inSpecialMomentFrame: Boolean,
        minimumDimensionMm: Double,
        perpendicularDimensionMm: Double,
        providedSteelMm2: Double,
        grossAreaMm2: Double
    ): List<SafetyCheckItem> {
        if (!inSpecialMomentFrame) {
            return listOf(
                SafetyCheckItem(
                    name = "Chapter 18 not applicable",
                    calculated = 0.0,
                    limit = 0.0,
                    unit = "-",
                    isSafe = true,
                    codeRef = "$codeName Chapter 18 governs a member of a special moment frame. This member is not " +
                        "declared as one, so 18.7.2.1's dimensions and 18.7.4.1's steel bounds were not checked - and " +
                        "the absence of a row here would be a check that did not run looking like one that passed."
                )
            )
        }
        val rows = mutableListOf<SafetyCheckItem>()

        // 18.7.2.1(a): the shortest dimension.
        rows += SafetyCheckItem(
            name = "18.7.2.1(a) shortest dimension",
            calculated = minimumDimensionMm,
            limit = MIN_DIMENSION_MM,
            unit = "mm",
            isSafe = minimumDimensionMm >= MIN_DIMENSION_MM,
            codeRef = "$codeName 18.7.2.1(a): the shortest cross-sectional dimension may not be less than " +
                "${fmt(MIN_DIMENSION_MM)} mm"
        )

        // 18.7.2.1(b): the ratio of the two dimensions. Undefined for a section with one dimension, which is why the
        // caller passes the same number twice there and the row passes at 1.00 rather than inventing a second side.
        val ratio = if (perpendicularDimensionMm > 0.0)
            minimumDimensionMm / perpendicularDimensionMm else 0.0
        rows += SafetyCheckItem(
            name = "18.7.2.1(b) dimension ratio",
            calculated = ratio,
            limit = MIN_DIMENSION_RATIO,
            unit = "-",
            isSafe = ratio >= MIN_DIMENSION_RATIO,
            codeRef = "$codeName 18.7.2.1(b): the ratio of the shortest cross-sectional dimension to the " +
                "perpendicular one may not be less than ${fmt3(MIN_DIMENSION_RATIO)}"
        )

        // 18.7.4.1: the steel bounds, as two rows because the clause is a floor and a ceiling and one row with one
        // limit can only ever state half of it. A section with no gross area has no ratio to form: named, not zeroed.
        if (grossAreaMm2 > 0.0) {
            val percent = providedSteelMm2 / grossAreaMm2 * 100.0
            rows += SafetyCheckItem(
                name = "18.7.4.1 minimum steel",
                calculated = percent,
                limit = MIN_STEEL_RATIO * 100.0,
                unit = "% of Ag",
                isSafe = percent >= MIN_STEEL_RATIO * 100.0 - 1e-9,
                codeRef = "$codeName 18.7.4.1: the area of longitudinal reinforcement may not be less than " +
                    "${fmt(MIN_STEEL_RATIO * 100.0)} per cent of Ag"
            )
            rows += SafetyCheckItem(
                name = "18.7.4.1 maximum steel",
                calculated = percent,
                limit = MAX_STEEL_RATIO * 100.0,
                unit = "% of Ag",
                isSafe = percent <= MAX_STEEL_RATIO * 100.0 + 1e-9,
                codeRef = "$codeName 18.7.4.1: the area of longitudinal reinforcement may not be more than " +
                    "${fmt(MAX_STEEL_RATIO * 100.0)} per cent of Ag"
            )
        } else {
            rows += SafetyCheckItem(
                name = "18.7.4.1 steel bounds",
                calculated = 0.0,
                limit = 0.0,
                unit = "% of Ag",
                isSafe = false,
                codeRef = "$codeName 18.7.4.1: no gross area was reported for this section, so the steel ratio " +
                    "was not formed - a row that printed 0.00 per cent would be inventing a ratio from a missing input"
            )
        }
        return rows
    }

    /**
     * The section's shortest dimension, as 18.7.2.1(a) measures it. One reader for both codes: the SBC engine's own
     * private copy of this `when` is delegated to it rather than kept beside it.
     */
    fun minimumDimensionOf(columnType: com.civileg.app.domain.entities.ColumnType): Double = when (columnType) {
        is com.civileg.app.domain.entities.ColumnType.Rectangular ->
            minOf(columnType.width, columnType.depth)
        is com.civileg.app.domain.entities.ColumnType.Circular -> columnType.diameter
        is com.civileg.app.domain.entities.ColumnType.LShaped -> columnType.thickness
        is com.civileg.app.domain.entities.ColumnType.TShaped ->
            minOf(columnType.webWidth, columnType.flangeThickness)
        is com.civileg.app.domain.entities.ColumnType.Composite ->
            minOf(columnType.concreteWidth, columnType.concreteDepth)
        is com.civileg.app.domain.entities.ColumnType.Tubular ->
            columnType.outerDiameter - columnType.innerDiameter
    }

    /**
     * The dimension 18.7.2.1(b) divides the shortest one by. A section with one dimension - a circle, a tube - reports
     * the same number twice, so the ratio is 1.00 rather than a second side invented for it.
     */
    fun perpendicularDimensionOf(columnType: com.civileg.app.domain.entities.ColumnType): Double = when (columnType) {
        is com.civileg.app.domain.entities.ColumnType.Rectangular -> maxOf(columnType.width, columnType.depth)
        is com.civileg.app.domain.entities.ColumnType.Circular -> columnType.diameter
        is com.civileg.app.domain.entities.ColumnType.LShaped -> maxOf(columnType.legWidth, columnType.legDepth)
        is com.civileg.app.domain.entities.ColumnType.TShaped -> maxOf(columnType.flangeWidth, columnType.webDepth)
        is com.civileg.app.domain.entities.ColumnType.Composite ->
            maxOf(columnType.concreteWidth, columnType.concreteDepth)
        is com.civileg.app.domain.entities.ColumnType.Tubular -> columnType.outerDiameter
    }

    /** The rows that did not pass, for a caller that has to decide a verdict. */
    fun failures(rows: List<SafetyCheckItem>): List<SafetyCheckItem> = rows.filter { !it.isSafe }

    private fun fmt(v: Double): String = String.format(java.util.Locale.ROOT, "%.0f", v)
    private fun fmt3(v: Double): String = String.format(java.util.Locale.ROOT, "%.3f", v)
}
