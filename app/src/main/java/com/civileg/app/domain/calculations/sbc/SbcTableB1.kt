package com.civileg.app.domain.calculations.sbc

/**
 * SBC 304, Appendix B, Method 1: TABLE B1 "MOMENT COEFFICIENTS — METHOD 1", transcribed cell by cell.
 *
 * The table has six short-span columns for the short/long ratio m = 1.0, 0.9, 0.8, 0.7, 0.6, 0.5, and ONE column
 * for the long span that applies at every m. Each row is one case (the number of discontinuous edges) and one
 * moment: the negative at a continuous edge, the negative at a discontinuous edge, and the positive at midspan.
 * A dash in the printed table means the case has no such moment; it is null here, not zero, so a caller cannot
 * silently design a moment the table does not print.
 *
 * B.2.5 uses these coefficients as M = C w S^2 for the middle strip, with S the SHORT span in both directions.
 *
 * The table prints no interpolation rule between its columns, so [columnFor] reads the nearest printed column at or
 * below m. That is conservative for every row of this table, where each coefficient rises as m falls.
 */
internal object SbcTableB1 {

    /** The printed short-span columns, left to right as the table prints them. */
    val COLUMNS = doubleArrayOf(1.0, 0.9, 0.8, 0.7, 0.6, 0.5)

    /** The lowest printed column; below it the table carries no coefficients at all. */
    const val LOWEST_M = 0.5

    data class Coefficients(
        val negContShort: Double?,
        val negDiscShort: Double?,
        val posShort: Double,
        val negContLong: Double?,
        val negDiscLong: Double?,
        val posLong: Double
    ) {
        fun negTextShort(): String = when {
            negContShort != null -> "%.3f at the continuous edge".format(negContShort)
            negDiscShort != null -> "%.3f at the discontinuous edge".format(negDiscShort)
            else -> "none (Case 5 prints no continuous edge)"
        }

        fun negTextLong(): String = when {
            negContLong != null -> "%.3f at the continuous edge".format(negContLong)
            negDiscLong != null -> "%.3f at the discontinuous edge".format(negDiscLong)
            else -> "none (Case 5 prints no continuous edge)"
        }
    }

    // Rows in printed order: Case 1 .. Case 5. A dash is null.
    private val NEG_CONT_SHORT = arrayOf(
        doubleArrayOf(0.033, 0.040, 0.048, 0.055, 0.063, 0.083), // Case 1
        doubleArrayOf(0.041, 0.048, 0.055, 0.062, 0.069, 0.085), // Case 2
        doubleArrayOf(0.049, 0.057, 0.064, 0.071, 0.078, 0.090), // Case 3
        doubleArrayOf(0.058, 0.066, 0.074, 0.082, 0.090, 0.098), // Case 4
        null                                                     // Case 5: dash
    )
    private val NEG_DISC_SHORT = arrayOf(
        null,                                                    // Case 1: dash
        doubleArrayOf(0.021, 0.024, 0.027, 0.031, 0.035, 0.042), // Case 2
        doubleArrayOf(0.025, 0.028, 0.032, 0.036, 0.039, 0.045), // Case 3
        doubleArrayOf(0.029, 0.033, 0.037, 0.041, 0.045, 0.049), // Case 4
        doubleArrayOf(0.033, 0.038, 0.043, 0.047, 0.053, 0.055)  // Case 5
    )
    private val POS_SHORT = arrayOf(
        doubleArrayOf(0.025, 0.030, 0.036, 0.041, 0.047, 0.062), // Case 1
        doubleArrayOf(0.031, 0.036, 0.041, 0.047, 0.052, 0.064), // Case 2
        doubleArrayOf(0.037, 0.043, 0.048, 0.054, 0.059, 0.068), // Case 3
        doubleArrayOf(0.044, 0.050, 0.056, 0.062, 0.068, 0.074), // Case 4
        doubleArrayOf(0.050, 0.057, 0.064, 0.072, 0.080, 0.083)  // Case 5
    )

    // The single long-span column, read at every m.
    private val NEG_CONT_LONG = arrayOf<Double?>(0.033, 0.041, 0.049, 0.058, null)
    private val NEG_DISC_LONG = arrayOf<Double?>(null, 0.021, 0.025, 0.029, 0.033)
    private val POS_LONG = doubleArrayOf(0.025, 0.031, 0.037, 0.044, 0.050)

    /** The printed column read for this ratio: the nearest column at or below m. */
    fun columnFor(m: Double): Double {
        var chosen = COLUMNS.last()
        for (c in COLUMNS) if (m >= c - 1e-9) { chosen = c; break }
        return chosen
    }

    fun caseName(caseNumber: Int): String = when (caseNumber) {
        1 -> "interior panel, no discontinuous edge"
        2 -> "one edge discontinuous"
        3 -> "two edges discontinuous"
        4 -> "three edges discontinuous"
        5 -> "four edges discontinuous"
        else -> "no such case in Table B1"
    }

    fun coefficients(caseNumber: Int, column: Double): Coefficients {
        val row = caseNumber - 1
        require(row in 0..4) { "Table B1 prints five cases; $caseNumber is not one of them" }
        val idx = COLUMNS.indexOfFirst { kotlin.math.abs(it - column) < 1e-9 }
        require(idx >= 0) { "Table B1 prints no column at m = $column" }
        return Coefficients(
            negContShort = NEG_CONT_SHORT[row]?.get(idx),
            negDiscShort = NEG_DISC_SHORT[row]?.get(idx),
            posShort = POS_SHORT[row][idx],
            negContLong = NEG_CONT_LONG[row],
            negDiscLong = NEG_DISC_LONG[row],
            posLong = POS_LONG[row]
        )
    }
}
