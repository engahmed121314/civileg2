package com.civileg.app.domain.calculations.base

/**
 * The vertical bending moment at the base of a circular tank wall: fixed base, free top, triangular (hydrostatic) load.
 *
 * The coefficient is read from the printed table against H2/(D t) and the moment is coefficient x w x H^3, where H is the
 * loaded height, D the clear diameter and t the wall thickness. The table is printed at 1.0H, which is the fixed base and
 * the section that governs every row of it.
 *
 * Between two printed rows the coefficient is interpolated LINEARLY, and the interpolation is stated wherever the value
 * is reported: a coefficient read between rows is not a coefficient the table prints.
 *
 * Outside the printed range no coefficient is estimated. [coefficient] returns null and the caller says the geometry is
 * outside the table rather than falling back to a constant with no basis.
 */
object TankWallMoment {

    /**
     * H2/(D t) against the printed coefficient at 1.0H: rows 0.4 to 16 are the main table, rows 20 to 56 its
     * supplementary extension for H2/(D t) above 16.
     */
    private val ROWS: List<Pair<Double, Double>> = listOf(
        0.4 to 0.1205,
        0.8 to 0.0795,
        1.2 to 0.0602,
        1.6 to 0.0505,
        2.0 to 0.0436,
        3.0 to 0.0333,
        4.0 to 0.0268,
        5.0 to 0.0222,
        6.0 to 0.0187,
        8.0 to 0.0146,
        10.0 to 0.0122,
        12.0 to 0.0104,
        14.0 to 0.0090,
        16.0 to 0.0079,
        20.0 to 0.0063,
        24.0 to 0.0053,
        32.0 to 0.0040,
        40.0 to 0.0032,
        48.0 to 0.0026,
        56.0 to 0.0023
    )

    /** The lowest H2/(D t) the table prints. */
    val minParameter: Double get() = ROWS.first().first

    /** The highest H2/(D t) the table prints. */
    val maxParameter: Double get() = ROWS.last().first

    /** H2/(D t) for a circular wall. All three in metres; D is the clear diameter. */
    fun parameter(loadedHeightM: Double, diameterM: Double, wallThicknessM: Double): Double {
        require(diameterM > 0.0) { "diameter must be positive" }
        require(wallThicknessM > 0.0) { "wall thickness must be positive" }
        return loadedHeightM * loadedHeightM / (diameterM * wallThicknessM)
    }

    /** The coefficient at 1.0H, or null when [parameter] is outside the printed range. */
    fun coefficient(parameter: Double): Double? {
        if (parameter < minParameter || parameter > maxParameter) return null
        for (i in 0 until ROWS.size - 1) {
            val (p0, c0) = ROWS[i]
            val (p1, c1) = ROWS[i + 1]
            if (parameter <= p1) return c0 + (c1 - c0) * (parameter - p0) / (p1 - p0)
        }
        return ROWS.last().second
    }

    /** The moment coefficient x w x H^3 in kN.m per metre, or null when the parameter is outside the table. */
    fun momentKnM(loadedHeightM: Double, diameterM: Double, wallThicknessM: Double, gammaW: Double): Double? =
        coefficient(parameter(loadedHeightM, diameterM, wallThicknessM))
            ?.times(gammaW * loadedHeightM * loadedHeightM * loadedHeightM)

    /**
     * The line that lets a reader check the lookup: the parameter, the coefficient, and the two printed rows it was
     * interpolated between - or that the parameter is outside the table and no moment was computed.
     */
    fun basis(loadedHeightM: Double, diameterM: Double, wallThicknessM: Double): String {
        val p = parameter(loadedHeightM, diameterM, wallThicknessM)
        val c = coefficient(p)
            ?: return "WALL MOMENT: NOT COMPUTED. H2/(D t) = ${"%.2f".format(p)} IS OUTSIDE THE PRINTED TABLE " +
                "(${"%.1f".format(minParameter)} TO ${"%.0f".format(maxParameter)}), AND NO COEFFICIENT IS ESTIMATED OUTSIDE IT."
        val row = (0 until ROWS.size - 1).firstOrNull { p <= ROWS[it + 1].first } ?: (ROWS.size - 2)
        val (p0, _) = ROWS[row]
        val (p1, _) = ROWS[row + 1]
        // Numbers only: the parameter, the coefficient, and the two printed rows it sits between. How the value between
        // two rows was formed is a comment here and a line in the report's method, not a sentence on the sheet.
        val trace = if (p == p0 || p == p1) "" else ", ROWS ${"%.1f".format(p0)} AND ${"%.1f".format(p1)}"
        return "WALL MOMENT: H2/(D t) = ${"%.2f".format(p)}, COEFFICIENT ${"%.4f".format(c)} AT 1.0H$trace."
    }
}
