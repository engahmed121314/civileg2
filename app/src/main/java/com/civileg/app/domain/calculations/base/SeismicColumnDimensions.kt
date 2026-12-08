package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.ColumnType

/**
 * The two dimensional limits of a column of a special moment frame, read once for both codes.
 *
 * ACI 318M-14 18.7.2.1 and SBC 304-CR-18 18.7.2.1 are the same clause: (a) the shortest cross-sectional dimension,
 * measured on a straight line through the geometric centroid, is at least 300 mm, and (b) the ratio of the shortest
 * dimension to the perpendicular one is at least 0.4. Both column engines ask this object for the verdict, so the two
 * codes cannot drift apart on a number they share, and the arithmetic is testable without either engine.
 *
 * The notes are English, like the rest of the engine notes; the column screen maps them to the app's language through
 * the note rules, so the clause number and the numbers survive the translation.
 */
object SeismicColumnDimensions {

    const val MIN_DIMENSION_MM = 300.0
    const val MIN_RATIO = 0.4

    /**
     * @param minDimensionMm the shortest cross-sectional dimension measured through the centroid.
     * @param perpendicularDimensionMm the perpendicular dimension, or null where the section has no single one (an L or
     * T section needs a read of which dimensions 18.7.2.1(b) means), in which case the ratio is not checked.
     */
    data class Verdict(
        val minDimensionMm: Double,
        val perpendicularDimensionMm: Double?,
        val minDimensionPasses: Boolean,
        val ratio: Double?,
        val ratioPasses: Boolean?
    )

    fun evaluate(minDimensionMm: Double, perpendicularDimensionMm: Double?): Verdict {
        val ratio = perpendicularDimensionMm
            ?.takeIf { it > 0.0 }
            ?.let { minDimensionMm / it }
        return Verdict(
            minDimensionMm = minDimensionMm,
            perpendicularDimensionMm = perpendicularDimensionMm?.takeIf { it > 0.0 },
            minDimensionPasses = minDimensionMm >= MIN_DIMENSION_MM,
            ratio = ratio,
            ratioPasses = ratio?.let { it >= MIN_RATIO }
        )
    }

    /** The shortest cross-sectional dimension, measured through the geometric centroid. */
    fun minimumDimensionMm(columnType: ColumnType): Double = when (columnType) {
        is ColumnType.Rectangular -> minOf(columnType.width, columnType.depth)
        is ColumnType.Circular -> columnType.diameter
        is ColumnType.LShaped -> columnType.thickness
        is ColumnType.TShaped -> minOf(columnType.webWidth, columnType.flangeThickness)
        is ColumnType.Composite -> minOf(columnType.concreteWidth, columnType.concreteDepth)
        is ColumnType.Tubular -> columnType.outerDiameter - columnType.innerDiameter
    }

    /** The dimension 18.7.2.1(b) divides by, or null where the section has no single perpendicular dimension. */
    fun perpendicularDimensionMm(columnType: ColumnType): Double? = when (columnType) {
        is ColumnType.Rectangular -> maxOf(columnType.width, columnType.depth)
        is ColumnType.Composite -> maxOf(columnType.concreteWidth, columnType.concreteDepth)
        is ColumnType.Circular -> columnType.diameter
        else -> null
    }

    fun minDimensionNote(codeLabel: String, verdict: Verdict): String {
        val dim = String.format("%.0f", verdict.minDimensionMm)
        val limit = String.format("%.0f", MIN_DIMENSION_MM)
        return if (verdict.minDimensionPasses) {
            "$codeLabel 18.7.2.1(a): the shortest cross-sectional dimension = $dim mm, at or above the $limit mm minimum"
        } else {
            "$codeLabel 18.7.2.1(a): the shortest cross-sectional dimension ($dim mm) is below the $limit mm minimum " +
                "for a column of a special moment frame"
        }
    }

    fun ratioNote(codeLabel: String, verdict: Verdict): String? {
        val ratio = verdict.ratio ?: return null
        val shown = String.format("%.2f", ratio)
        val limit = String.format("%.2f", MIN_RATIO)
        return if (verdict.ratioPasses == true) {
            "$codeLabel 18.7.2.1(b): the ratio of the shortest dimension to the perpendicular one = $shown, at or " +
                "above $limit"
        } else {
            "$codeLabel 18.7.2.1(b): the ratio of the shortest dimension to the perpendicular one ($shown) is below $limit"
        }
    }
}
