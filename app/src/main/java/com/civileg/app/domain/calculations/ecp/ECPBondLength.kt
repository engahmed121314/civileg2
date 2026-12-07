package com.civileg.app.domain.calculations.ecp

/**
 * Bond length of a single bar, as multiples of the bar diameter, from the bond length table in ECP 203-2025.
 *
 * Source: the bond length table on printed page 4-53. The page prints a table number that this file deliberately does
 * not cite: the digit run is not reliable in the available scan and the number has not been settled against the
 * contents page yet. The columns are bar type and grade, the rows are the concrete cube strength, and the values below
 * are the tension and compression multiples for straight bars with projections (the ribbed deformed bars used here).
 *
 * Read from that page:
 *   ribbed deformed, fy 350 / 400 / 420:  fcu 20: 60/40, 25: 55/40, 30: 50/40, 35: 45/40, 40: 42/40, 45 and above: 40/40
 *   high strength, fy 500:                fcu 20: not tabulated, 25: 67/40, 30: 65/40, 35: 57/40, 40: 53/40, 45 and above: 50/40
 *   plain bars, fy 240 / 280:             fcu 20: 38/35, 25: 36/35, 30 and above: 35/35
 *
 * A grade or a concrete strength the table does not print has no value here: both functions return NaN, and a caller
 * must say so rather than take the nearest row.
 */
object ECPBondLength {

    /** The grade bands the table prints a column for. */
    private enum class Band { PLAIN_240_280, RIBBED_350_420, HIGH_500 }

    /** The table's column for this grade, or null when it prints none (it has no column above fy 500). */
    private fun band(fy: Double): Band? = when {
        fy <= 280.0 -> Band.PLAIN_240_280
        fy <= 420.0 -> Band.RIBBED_350_420
        fy <= 500.0 -> Band.HIGH_500
        else -> null
    }

    /** fcu row, tension multiple, compression multiple. A row applies at its own fcu and above, up to the next row. */
    private val ROWS: Map<Band, List<Triple<Double, Double, Double>>> = mapOf(
        Band.PLAIN_240_280 to listOf(
            Triple(20.0, 38.0, 35.0), Triple(25.0, 36.0, 35.0), Triple(30.0, 35.0, 35.0)
        ),
        Band.RIBBED_350_420 to listOf(
            Triple(20.0, 60.0, 40.0), Triple(25.0, 55.0, 40.0), Triple(30.0, 50.0, 40.0),
            Triple(35.0, 45.0, 40.0), Triple(40.0, 42.0, 40.0), Triple(45.0, 40.0, 40.0)
        ),
        Band.HIGH_500 to listOf(
            Triple(25.0, 67.0, 40.0), Triple(30.0, 65.0, 40.0), Triple(35.0, 57.0, 40.0),
            Triple(40.0, 53.0, 40.0), Triple(45.0, 50.0, 40.0)
        )
    )

    /** True when the table prints a row and a column for this grade and concrete strength. */
    fun covers(fcu: Double, fy: Double): Boolean = !multiple(fcu, fy, tension = true).isNaN()

    /** Bond length in tension, as a multiple of the bar diameter, or NaN when the table does not cover this pair. */
    fun tensionMultiple(fcu: Double, fy: Double): Double = multiple(fcu, fy, tension = true)

    /** Bond length in compression, as a multiple of the bar diameter, or NaN when the table does not cover this pair. */
    fun compressionMultiple(fcu: Double, fy: Double): Double = multiple(fcu, fy, tension = false)

    private fun multiple(fcu: Double, fy: Double, tension: Boolean): Double {
        val rows = band(fy)?.let { ROWS[it] } ?: return Double.NaN
        if (fcu < rows.first().first - 1e-9) return Double.NaN
        val row = rows.last { it.first <= fcu + 1e-9 }
        return if (tension) row.second else row.third
    }
}
