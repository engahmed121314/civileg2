package com.civileg.app.domain.calculations.ecp

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Single-reinforcement flexure limits and lever arm per ECP 203-2025 (scanned PDF file-6f2d5588.pdf).
 *
 * Eq 4-4: Mumax = Rmax * fcu * b * d^2 / gamma_c.
 * Table 4-1 (PDF, printed 4-6) is read in ECP2025FlexureLimits, which holds the printed row and the rule for a grade
 * between rows (the next HIGHER grade, whose Rmax is the lower one). This object keeps the names the engines call and
 * reads every number from there, so the values are not restated here - a comment that lists them is the first step
 * back to a second copy.
 * Eq 4-1/4-2: Mu = (As fy/gs)(d - a/2), a = (As fy/gs)/((0.67 fcu/gc) b); lever arm z <= 0.95 d.
 */
object ECP2025Flexure {
    const val GAMMA_C = 1.5
    // The table lives in ECP2025FlexureLimits, which carries the whole printed row (c_max/d, Rmax, mu_max) for both
    // Table 4-1 and Table 4-2. This object keeps the names the engines already call, so there is one home for the
    // numbers and no second copy to drift from it.

    /**
     * c_max/d of Table 4-1 for [fy]: the shape-independent column of the table, read from the one place the table is
     * kept. The next higher grade governs an untabulated fy, as it does for [rMax], so a grade between rows is never
     * given a deeper neutral axis than the table allows.
     */
    fun cMaxOverD(fy: Double): Double = ECP2025FlexureLimits.cMaxOverD(fy)

    /** Rmax of Table 4-1; grades above 700 MPa are outside the table and use the 700 row (flag at the call site if needed). */
    fun rMax(fy: Double): Double = ECP2025FlexureLimits.rMax(fy)

    /** The tabulated grade that governs [fy]: the next higher row, or 700 above the last row. */
    fun rowGrade(fy: Double): Double = ECP2025FlexureLimits.rowGrade(fy)

    /** Largest allowed Mu/(fcu b d^2) for single reinforcement: Rmax / gamma_c (Eq 4-4). */
    fun kLimit(fy: Double): Double = rMax(fy) / GAMMA_C

    /** Lever arm z for K = Mu/(fcu b d^2), capped at 0.95 d. */
    fun leverArm(k: Double, d: Double): Double = min(0.95 * d, d * (0.5 + sqrt(max(0.0, 0.25 - k / 0.893))))
}
