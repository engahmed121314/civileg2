// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

/**
 * ES 262-2/2021, clause 5 and Table 2: the nominal diameters of ribbed bars with the
 * standard's own printed area and mass for each. Read on two free copies that agree digit for digit, the
 * 2021 edition (technically identical with ISO 6935-2/2019) and the superseded 2015 one (ISO 6935-2/2007).
 *
 * The table prints twelve diameters: 6, 8, 10, 12, 14, 16, 20, 25, 28, 32, 40 and 50 mm. There is no 18 mm
 * and no 22 mm in it. Clause 5 permits other nominal diameters by agreement between producer and purchaser,
 * so they are real product, but they cannot be cited to the table and a row must not imply that it lists them.
 *
 * The printed areas are the standard's own rounded values - 12 mm prints 113 mm2, not the 113.097 of the
 * exact circle - so they are used where a row quotes the standard. Nothing else in the app is changed by
 * this table: the computed circle stays where the app computes an area for a design.
 */
object Es262RebarTable {

    /** A table row: the printed area in mm2 and the printed mass in kg/m. */
    data class Row(val areaMm2: Double, val massKgPerM: Double)

    /** The table's twelve diameters with their printed values, in the table's own order. */
    private val TABLE: Map<Int, Row> = linkedMapOf(
        6 to Row(28.3, 0.222),
        8 to Row(50.3, 0.395),
        10 to Row(78.5, 0.617),
        12 to Row(113.0, 0.888),
        14 to Row(154.0, 1.21),
        16 to Row(201.0, 1.58),
        20 to Row(314.0, 2.47),
        25 to Row(491.0, 3.85),
        28 to Row(616.0, 4.84),
        32 to Row(804.0, 6.31),
        40 to Row(1257.0, 9.86),
        50 to Row(1964.0, 15.42)
    )

    /** The twelve diameters the table prints, ascending. */
    val DIAMETERS_MM: List<Int> = TABLE.keys.toList()

    /** Where the printed values come from. Clause number, table number and printed page, no page image. */
    const val CITATION = "ES 262-2/2021 Table 2"

    /** The wording for a diameter the table does not print. */
    const val BY_AGREEMENT =
        "not a nominal diameter in ES 262-2/2021 Table 2; clause 5 permits other nominal diameters by " +
            "agreement between producer and purchaser (app value)"

    fun isTabulated(diameterMm: Int): Boolean = TABLE.containsKey(diameterMm)

    /** The table's printed area, or null when the diameter is not one of its twelve. */
    fun printedAreaMm2(diameterMm: Int): Double? = TABLE[diameterMm]?.areaMm2

    /** The table's printed mass per metre, or null when the diameter is not one of its twelve. */
    fun printedMassKgPerM(diameterMm: Int): Double? = TABLE[diameterMm]?.massKgPerM

    /**
     * One line for a printed row: the table's own area and mass with the citation, or the wording that says
     * the diameter is not the table's.
     */
    fun rowLabel(diameterMm: Int): String {
        val row = TABLE[diameterMm] ?: return "Ø$diameterMm - $BY_AGREEMENT"
        return "Ø$diameterMm - $CITATION: area ${num(row.areaMm2)} mm2, mass ${num(row.massKgPerM)} kg/m"
    }

    private fun num(v: Double): String = if (v % 1.0 == 0.0) v.toLong().toString() else v.toString()
}
