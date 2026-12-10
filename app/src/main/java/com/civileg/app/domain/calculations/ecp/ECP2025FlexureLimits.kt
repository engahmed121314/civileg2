package com.civileg.app.domain.calculations.ecp

/**
 * Single-reinforcement flexural limits per ECP 203-2025, read on the page images of the supplied edition.
 * Table 4-1 is printed with three columns by steel yield stress fy: c_max/d, Rmax and mu_max (as a fraction of fcu).
 * The printed columns are the source for the design values here: Eq 4-4 gives Mu,max = Rmax fcu b d^2 / gamma_c, so the
 * capacity coefficient is Rmax / gamma_c, and mu_max is read off the same row (Eq 4-5).
 *
 * Table 4-1 prints seven grades: 240, 350, 400, 420, 500, 600 and 700 N/mm2. A grade between two printed rows is not
 * a printed row, and this object does not step it to a neighbour. [rowFor] hands back the printed row or the refusal as
 * a [Grade], for a caller that wants to branch on it; every limit accessor below reads the row and raises
 * [SteelGradeNotPrintedException] for anything else, so no limit and no design can come out of an unprinted grade.
 * (Stepping up to the next higher row was the old convention and it was safe only in the direction of the table; on the
 * page it is the entered grade that has to be a real one, so the app asks for one.)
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

    /**
     * The printed Table 4-1 row for a grade, or the refusal when the grade is not one the table prints.
     * There is no nullable to fall through and no step to a neighbouring row: a caller has to handle the refusal.
     */
    sealed class Grade {
        abstract val fy: Double

        /** A grade the table prints, carrying its three printed columns. */
        data class Printed(
            override val fy: Double,
            val cMaxOverD: Double,
            val rMax: Double,
            val muMaxPerFcu: Double
        ) : Grade()

        /** A grade the table does not print. [message] is the refusal, in both languages. */
        data class NotPrinted(override val fy: Double, val message: String) : Grade()
    }

    private fun notPrinted(fy: Double): Grade.NotPrinted {
        val f = "%.0f".format(fy)
        return Grade.NotPrinted(
            fy,
            "ECP 203 Table 4-1 prints seven steel grades: 240, 350, 400, 420, 500, 600 and 700 N/mm². A grade of " +
                "$f N/mm² is not one of them: the code admits no steel grade outside these seven (clause 2-5-2, " +
                "Tables 2-7 and 2-8), so there is no row to design a $f bar on, and this design is not stepped to a " +
                "neighbouring row. Enter one of the seven grades. / " +
                "جدول 4-1 من الكود المصري 203 يعرض سبع رتب للصلب: 240 و350 و400 و420 و500 و600 و700 نيوتن/مم². الرتبة " +
                "$f نيوتن/مم² ليست من هذه الرتب: الكود لا يعتمد أي رتبة صلب خارج هذه السبع (بند 2-5-2، وجدولا 2-7 " +
                "و2-8)، فلا يوجد صف لتصميم سيخ $f، ولا تُرفع الرتبة إلى رتبة مجاورة. أدخل إحدى الرتب السبع."
        )
    }

    /** The printed Table 4-1 row for [fy], or the refusal. */
    fun rowFor(fy: Double): Grade {
        val row = TABLE_4_1.firstOrNull { kotlin.math.abs(it.fy - fy) < 1e-9 } ?: return notPrinted(fy)
        return Grade.Printed(row.fy, row.cMaxOverD, row.rMax, row.muMaxPerFcu)
    }

    /**
     * The printed row for [fy], or the refusal raised as an exception so that no caller can reach a limit for a grade
     * the table does not print. An [IllegalArgumentException], so it travels the same path as every other input
     * refusal (ADR-010) and its message reaches the page instead of a number.
     */
    private fun printed(fy: Double): Grade.Printed = when (val g = rowFor(fy)) {
        is Grade.Printed -> g
        is Grade.NotPrinted -> throw SteelGradeNotPrintedException(g.message)
    }

    /** Printed c_max/d of Table 4-1. */
    fun cMaxOverD(fy: Double): Double = printed(fy).cMaxOverD

    /** Printed Rmax of Table 4-1. */
    fun rMax(fy: Double): Double = printed(fy).rMax

    /** K,max = Rmax / gamma_c with K = Mu / (fcu b d^2), Eq 4-4. */
    fun kMax(fy: Double): Double = printed(fy).rMax / GAMMA_C

    /** Printed mu_max of Table 4-1 (Eq 4-5), as a steel ratio: mu_max = (printed coefficient) x fcu. */
    fun muMax(fcu: Double, fy: Double): Double = printed(fy).muMaxPerFcu * fcu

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

    /**
     * The Table 4-2 row of a grade. Table 4-2 prints the same seven grades as Table 4-1, so the grade has already
     * passed the Table 4-1 refusal in [printed] before this is reached.
     */
    private fun row42For(g: Grade.Printed): Row42 = TABLE_4_2.first { kotlin.math.abs(it.fy - g.fy) < 1e-9 }

    /** Printed c_max/d of Table 4-2. */
    fun cMaxOverDRedistributed(fy: Double): Double = row42For(printed(fy)).cMaxOverD

    /** Printed Rmax of Table 4-2: the cap on a section designed on a redistributed moment (Eq 4-4). */
    fun rMaxRedistributed(fy: Double): Double = row42For(printed(fy)).rMax

    /** Printed mu_max of Table 4-2 as a steel ratio: (printed coefficient) x fcu (Eq 4-5). */
    fun muMaxRedistributed(fcu: Double, fy: Double): Double = row42For(printed(fy)).muMaxPerFcu * fcu

    // ---- Cross-check only. The two columns rebuilt from c_max/d and the 0.8 c block. Not used for design. ----

    /** K,max rebuilt from c_max/d; kept to check the printed Rmax column, not to produce a design value. */
    fun kMaxFromStressBlock(fy: Double): Double {
        val u = BLOCK_DEPTH_FACTOR * printed(fy).cMaxOverD
        return (0.67 / GAMMA_C) * u * (1.0 - u / 2.0)
    }

    /** mu_max rebuilt from c_max/d; kept to check the printed mu_max column, not to produce a design value. */
    fun muMaxFromStressBlock(fcu: Double, fy: Double): Double =
        (0.67 * fcu / GAMMA_C) * (BLOCK_DEPTH_FACTOR * printed(fy).cMaxOverD) / (fy / GAMMA_S)
}

/**
 * Raised when a steel grade that Table 4-1 does not print reaches a flexural limit. The message names the seven
 * printed grades in both languages. It is an [IllegalArgumentException] so the page shows it the way it shows every
 * other refused input, and no design is produced for a grade the table was not tabulated for.
 */
class SteelGradeNotPrintedException(message: String) : IllegalArgumentException(message)
