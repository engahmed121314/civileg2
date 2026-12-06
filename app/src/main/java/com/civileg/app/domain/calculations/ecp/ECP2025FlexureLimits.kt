package com.civileg.app.domain.calculations.ecp

/**
 * Single-reinforcement flexural limits per ECP 203-2025, read on the page images of the supplied edition.
 * Table 4-1 is printed with three columns by steel yield stress fy: c_max/d, Rmax and mu_max (as a fraction of fcu).
 * The printed columns are the source for the design values here: Eq 4-4 gives Mu,max = Rmax fcu b d^2 / gamma_c, so the
 * capacity coefficient is Rmax / gamma_c, and mu_max is read off the same row (Eq 4-5).
 * fy between tabulated rows is interpolated linearly (an interpolation, not a tabulated value).
 * The table's own span is 240 to 700 N/mm2: outside it the table covers no grade, so every value here is NaN and a
 * caller must refuse the grade rather than take the end row as if it were that grade's row.
 * Replaces the balanced-strain K with the 0.9 factor, which allowed about 45% more moment than the code (fcu 25, fy 360: 0.186 vs 0.130).
 */
object ECP2025FlexureLimits {
    const val GAMMA_C = 1.5
    private const val GAMMA_S = 1.15
    private const val BLOCK_DEPTH_FACTOR = 0.8   // 4-1-2-1 item 9: equivalent rectangular block a = 0.8 c

    /** One printed row of Table 4-1. muMaxPerFcu is the printed mu_max divided by fcu. */
    private data class Row(val fy: Double, val cMaxOverD: Double, val rMax: Double, val muMaxPerFcu: Double)

    private val TABLE_4_1 = listOf(
        Row(240.0, 0.50, 0.214, 8.56e-4),
        Row(350.0, 0.45, 0.196, 5.23e-4),
        Row(400.0, 0.42, 0.189, 4.36e-4),
        Row(420.0, 0.41, 0.186, 4.08e-4),
        Row(500.0, 0.39, 0.176, 3.19e-4),
        Row(600.0, 0.36, 0.165, 2.46e-4),
        Row(700.0, 0.33, 0.155, 1.96e-4)
    )

    /** Lowest grade Table 4-1 prints a row for. */
    const val FY_MIN = 240.0

    /** Highest grade Table 4-1 prints a row for. */
    const val FY_MAX = 700.0

    /** True when Table 4-1 prints a row for this grade, or two rows it can be interpolated between. */
    fun covers(fy: Double): Boolean = fy >= FY_MIN && fy <= FY_MAX

    private fun interpolate(fy: Double, pick: (Row) -> Double): Double {
        val t = TABLE_4_1
        if (!covers(fy)) return Double.NaN   // no row for this grade, and the end row is not it
        if (fy <= t.first().fy) return pick(t.first())
        if (fy >= t.last().fy) return pick(t.last())
        val i = t.indexOfLast { it.fy <= fy }
        val r0 = t[i]
        val r1 = t[i + 1]
        val v0 = pick(r0)
        val v1 = pick(r1)
        return v0 + (v1 - v0) * (fy - r0.fy) / (r1.fy - r0.fy)
    }

    /** Printed c_max/d of Table 4-1. */
    fun cMaxOverD(fy: Double): Double = interpolate(fy) { it.cMaxOverD }

    /** Printed Rmax of Table 4-1. */
    fun rMax(fy: Double): Double = interpolate(fy) { it.rMax }

    /** K,max = Rmax / gamma_c with K = Mu / (fcu b d^2), Eq 4-4. */
    fun kMax(fy: Double): Double = rMax(fy) / GAMMA_C

    /** Printed mu_max of Table 4-1 (Eq 4-5), as a steel ratio: mu_max = (printed coefficient) x fcu. */
    fun muMax(fcu: Double, fy: Double): Double = interpolate(fy) { it.muMaxPerFcu } * fcu

    // ---- Cross-check only. The two columns rebuilt from c_max/d and the 0.8 c block. Not used for design. ----

    /** K,max rebuilt from c_max/d; kept to check the printed Rmax column, not to produce a design value. */
    fun kMaxFromStressBlock(fy: Double): Double {
        val u = BLOCK_DEPTH_FACTOR * cMaxOverD(fy)
        return (0.67 / GAMMA_C) * u * (1.0 - u / 2.0)
    }

    /** mu_max rebuilt from c_max/d; kept to check the printed mu_max column, not to produce a design value. */
    fun muMaxFromStressBlock(fcu: Double, fy: Double): Double =
        (0.67 * fcu / GAMMA_C) * (BLOCK_DEPTH_FACTOR * cMaxOverD(fy)) / (fy / GAMMA_S)
}
