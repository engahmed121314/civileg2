package com.civileg.app.domain.calculations.base

/**
 * The ring tension in the wall of a circular tank: fixed base, free top, triangular (hydrostatic) load.
 *
 * The coefficient is read from the printed table against H2/(D t), and the tension is coefficient x w x H x R, with w the
 * liquid's weight per cubic metre, H the loaded height and R the radius.
 *
 * The table's heights are measured from the FREE TOP: its columns run 0.0H at the top down to 0.9H, and the chapter's own
 * worked example for H2/(D t) = 10 carries the 1.0H value at the fixed base as 0.000. So the base is not a column of the
 * table and no tension is taken at it.
 *
 * The table is read at every printed height and its largest coefficient governs. That point moves with H2/(D t): for a
 * stiff wall the largest is at the free top, for a slender one it is around mid-height. The height the largest was read
 * at is reported with the coefficient, because a reader cannot assume mid-height.
 *
 * Between two printed rows of H2/(D t) the coefficient is interpolated LINEARLY at each height, and the interpolation is
 * stated wherever the value is reported: a coefficient read between rows is not a coefficient the table prints.
 *
 * Outside the printed range no coefficient is estimated. [coefficient] returns null and the caller says the geometry is
 * outside the table rather than falling back to a constant with no basis.
 */
object TankRingTension {

    /** The printed heights, in H, measured from the free top: 0.0H to 0.9H. The base, 1.0H, is not printed. */
    val heights: List<Double> = listOf(0.0, 0.1, 0.2, 0.3, 0.4, 0.5, 0.6, 0.7, 0.8, 0.9)

    /** H2/(D t) against the printed coefficients at [heights], in the same order. */
    private val ROWS: List<Pair<Double, List<Double>>> = listOf(
        0.4 to listOf(0.149, 0.134, 0.120, 0.101, 0.082, 0.066, 0.049, 0.029, 0.014, 0.004),
        0.8 to listOf(0.263, 0.239, 0.215, 0.190, 0.160, 0.130, 0.096, 0.063, 0.034, 0.010),
        1.2 to listOf(0.283, 0.271, 0.254, 0.234, 0.209, 0.180, 0.142, 0.099, 0.054, 0.016),
        1.6 to listOf(0.265, 0.268, 0.268, 0.266, 0.250, 0.226, 0.185, 0.134, 0.075, 0.023),
        2.0 to listOf(0.234, 0.251, 0.273, 0.285, 0.285, 0.274, 0.232, 0.172, 0.104, 0.031),
        3.0 to listOf(0.134, 0.203, 0.267, 0.322, 0.357, 0.362, 0.330, 0.262, 0.157, 0.052),
        4.0 to listOf(0.067, 0.164, 0.256, 0.339, 0.403, 0.429, 0.409, 0.334, 0.210, 0.073),
        5.0 to listOf(0.025, 0.137, 0.245, 0.346, 0.428, 0.477, 0.469, 0.398, 0.259, 0.092),
        6.0 to listOf(0.018, 0.119, 0.234, 0.344, 0.441, 0.504, 0.514, 0.447, 0.301, 0.112),
        8.0 to listOf(-0.011, 0.104, 0.218, 0.335, 0.443, 0.534, 0.575, 0.530, 0.381, 0.151),
        10.0 to listOf(-0.011, 0.098, 0.208, 0.323, 0.437, 0.542, 0.608, 0.589, 0.440, 0.179),
        12.0 to listOf(-0.005, 0.097, 0.202, 0.312, 0.429, 0.543, 0.628, 0.633, 0.494, 0.211),
        14.0 to listOf(-0.002, 0.098, 0.200, 0.306, 0.420, 0.539, 0.639, 0.666, 0.541, 0.241),
        16.0 to listOf(0.000, 0.099, 0.199, 0.304, 0.412, 0.531, 0.641, 0.687, 0.582, 0.265)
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

    /**
     * The coefficient at every printed height, in the order of [heights], or null when [parameter] is outside the
     * printed range.
     */
    fun coefficients(parameter: Double): List<Double>? {
        if (parameter < minParameter || parameter > maxParameter) return null
        var lower = 0
        for (i in 0 until ROWS.size - 1) {
            if (parameter <= ROWS[i + 1].first) { lower = i; break }
        }
        val (p0, row0) = ROWS[lower]
        val (p1, row1) = ROWS[lower + 1]
        val t = if (p1 == p0) 0.0 else (parameter - p0) / (p1 - p0)
        return heights.indices.map { row0[it] + (row1[it] - row0[it]) * t }
    }

    /** The largest coefficient in the row, or null when [parameter] is outside the printed range. */
    fun coefficient(parameter: Double): Double? = coefficients(parameter)?.max()

    /**
     * The printed height, in H, where the largest coefficient was read, or null when [parameter] is outside the table.
     *
     * Where two printed heights carry the same largest coefficient the lower of the two is reported.
     */
    fun governingHeight(parameter: Double): Double? {
        val row = coefficients(parameter) ?: return null
        val largest = row.max()
        return heights[row.indexOfFirst { it == largest }]
    }

    /**
     * The ring tension coefficient x w x H x R in kN per metre, or null when [parameter] is outside the printed table.
     */
    fun tensionKnPerM(
        loadedHeightM: Double,
        diameterM: Double,
        wallThicknessM: Double,
        gammaW: Double
    ): Double? = coefficient(parameter(loadedHeightM, diameterM, wallThicknessM))
        ?.times(gammaW * loadedHeightM * diameterM / 2.0)

    /**
     * The line that lets a reader check the lookup: the parameter, the coefficient and the height it was read at, and the
     * two printed rows it was interpolated between - or that the parameter is outside the table and no tension was
     * computed.
     */
    fun basis(loadedHeightM: Double, diameterM: Double, wallThicknessM: Double): String {
        val p = parameter(loadedHeightM, diameterM, wallThicknessM)
        val c = coefficient(p)
            ?: return "HOOP TENSION: NOT COMPUTED. H2/(D t) = ${"%.2f".format(p)} IS OUTSIDE THE PRINTED TABLE " +
                "(${"%.1f".format(minParameter)} TO ${"%.0f".format(maxParameter)}), AND NO COEFFICIENT IS ESTIMATED " +
                "OUTSIDE IT."
        val h = governingHeight(p) ?: 0.0
        val row = (0 until ROWS.size - 1).firstOrNull { p <= ROWS[it + 1].first } ?: (ROWS.size - 2)
        val (p0, _) = ROWS[row]
        val (p1, _) = ROWS[row + 1]
        // Numbers only: the parameter, the coefficient, the height it governs at, and the two printed rows it sits
        // between. How the value between two rows was formed is a comment here and a line in the report's method, not a
        // sentence on the sheet.
        val trace = if (p == p0 || p == p1) "" else ", ROWS ${"%.1f".format(p0)} AND ${"%.1f".format(p1)}"
        return "HOOP TENSION: H2/(D t) = ${"%.2f".format(p)}, COEFFICIENT ${"%.4f".format(c)} AT " +
            "${"%.1f".format(h)}H$trace."
    }
}
