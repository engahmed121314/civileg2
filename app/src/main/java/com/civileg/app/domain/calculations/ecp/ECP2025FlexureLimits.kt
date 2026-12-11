package com.civileg.app.domain.calculations.ecp

import kotlin.math.abs

/**
 * Single-reinforcement flexural limits per ECP 203-2025, read on the page images of the supplied edition.
 * Table 4-1 is printed with three columns by steel yield stress fy: c_max/d, Rmax and mu_max (as a fraction of fcu).
 * The printed columns are the source for the design values here: Eq 4-4 gives Mu,max = Rmax fcu b d^2 / gamma_c, so the
 * capacity coefficient is Rmax / gamma_c, and mu_max is read off the same row (Eq 4-5).
 * fy between tabulated rows takes the next HIGHER tabulated grade, whose value is the lower one and therefore the
 * conservative one. The printed table carries no note on grades between rows (printed 4-6: its only footnote attaches
 * to the steel-grade column and points to the yield/proof-stress tables in Chapter Two), so interpolation is not
 * prescribed and the step is the honest default. Below 240 N/mm2 the 240 row is used; above 700 the 700 row.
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

    /**
     * The seven steel grades Table 4-1 is printed for, in printed order. A page that asks the engineer to choose a
     * grade reads this list rather than carrying its own copy, so the choices cannot drift from the table.
     */
    val PRINTED_GRADES: List<Double> = TABLE_4_1.map { it.fy }

    /** The row of the next higher tabulated grade; a grade above 700 takes the 700 row. */
    private fun rowFor(fy: Double): Row = TABLE_4_1.firstOrNull { fy <= it.fy } ?: TABLE_4_1.last()

    /** The tabulated grade that governs [fy]: the next higher row, or 700 above the last row. */
    fun rowGrade(fy: Double): Double = rowFor(fy).fy

    /**
     * The sentence a page carries when the grade it was handed is not one Table 4-1 prints, or null when it is.
     *
     * The table steps to the next higher printed grade, whose Rmax and mu_max are the lower ones, so the step is the
     * conservative row and it stays. What was wrong is that it was silent: a man reading fy = 360 on his sheet was
     * getting the 400 row's limits with nothing on the page saying so. This sentence says so, and it moves no number.
     */
    fun unprintedGradeNote(fy: Double): String? {
        val row = rowFor(fy)
        if (abs(fy - row.fy) <= 1e-9) return null
        return "Steel grade fy = ${grade(fy)} N/mm\u00b2 is not a grade Table 4-1 prints; the ${grade(row.fy)} row " +
            "governs, the next higher printed grade, whose Rmax and mu_max are the lower ones"
    }

    /** A grade as a person writes it: 360, not 360.0. */
    private fun grade(fy: Double): String =
        if (abs(fy - Math.round(fy)) < 1e-9) Math.round(fy).toString() else fy.toString()

    /** Printed c_max/d of Table 4-1. */
    fun cMaxOverD(fy: Double): Double = rowFor(fy).cMaxOverD

    /** Printed Rmax of Table 4-1. */
    fun rMax(fy: Double): Double = rowFor(fy).rMax

    /** K,max = Rmax / gamma_c with K = Mu / (fcu b d^2), Eq 4-4. */
    fun kMax(fy: Double): Double = rMax(fy) / GAMMA_C

    /** Printed mu_max of Table 4-1 (Eq 4-5), as a steel ratio: mu_max = (printed coefficient) x fcu. */
    fun muMax(fcu: Double, fy: Double): Double = rowFor(fy).muMaxPerFcu * fcu

    // ---- Table 4-2: the limits that govern whenever moments are redistributed ----

    /**
     * One printed row of Table 4-2: the same three columns as Table 4-1, for sections whose moments are
     * redistributed by 10%. Every Rmax in this table is below the Table 4-1 row of the same grade, and its
     * mu_max is a smaller coefficient on fcu, so Table 4-2 is never the looser of the two.
     */
    private data class Row42(val fy: Double, val cMaxOverD: Double, val rMax: Double, val muMaxPerFcu: Double)

    private val TABLE_4_2 = listOf(
        Row42(240.0, 0.40, 0.180, 6.85e-4),
        Row42(350.0, 0.35, 0.161, 4.11e-4),
        Row42(400.0, 0.32, 0.150, 3.29e-4),
        Row42(420.0, 0.31, 0.146, 3.03e-4),
        Row42(500.0, 0.29, 0.137, 2.38e-4),
        Row42(600.0, 0.27, 0.128, 1.83e-4),
        Row42(700.0, 0.25, 0.120, 1.46e-4)
    )

    /** The Table 4-2 row of the next higher tabulated grade, on the same convention as Table 4-1. */
    private fun row42For(fy: Double): Row42 = TABLE_4_2.firstOrNull { fy <= it.fy } ?: TABLE_4_2.last()

    /** Printed c_max/d of Table 4-2. */
    fun cMaxOverDRedistributed(fy: Double): Double = row42For(fy).cMaxOverD

    /** Printed Rmax of Table 4-2: the cap on a section designed on a redistributed moment (Eq 4-4). */
    fun rMaxRedistributed(fy: Double): Double = row42For(fy).rMax

    /** Printed mu_max of Table 4-2 as a steel ratio: (printed coefficient) x fcu (Eq 4-5). */
    fun muMaxRedistributed(fcu: Double, fy: Double): Double = row42For(fy).muMaxPerFcu * fcu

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
