package com.civileg.app.domain.calculations.ecp

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Single-reinforcement flexure limits and lever arm per ECP 203-2025 (scanned PDF file-6f2d5588.pdf).
 *
 * Eq 4-4 (PDF, printed 4-5): Mumax = Rmax * fcu * b * d^2 / gamma_c.
 * Table 4-1 (PDF, printed 4-6): Rmax by steel grade (fy MPa): 240 0.214, 350 0.196, 400 0.189, 420 0.186,
 * 500 0.176, 600 0.165, 700 0.155. For a fy between tabulated grades the next HIGHER grade is used (smaller Rmax,
 * conservative); the printed table carries no note on grades between rows, so interpolation is not prescribed.
 * Eq 4-1/4-2 (PDF): Mu = (As fy/gs)(d - a/2), a = (As fy/gs)/((0.67 fcu/gc) b); lever arm z <= 0.95 d.
 */
object ECP2025Flexure {
    const val GAMMA_C = 1.5

    /**
     * Rmax of Table 4-1, read from the one copy of the table that exists: [ECP2025FlexureLimits].
     *
     * This object used to carry its own list of the same seven grades and the same seven Rmax values. Two copies of a
     * printed table drift, and a design that reads the stale one is wrong in a way no test looks for, so the table now
     * lives in one place and this delegates to it. Grades above 700 MPa take the 700 row, as the table's own convention
     * says; the step to the next higher grade is unchanged.
     */
    fun rMax(fy: Double): Double = ECP2025FlexureLimits.rMax(fy)

    /** The tabulated grade that governs [fy]: the next higher row, or 700 above the last row. */
    fun rowGrade(fy: Double): Double = ECP2025FlexureLimits.rowGrade(fy)

    /** Largest allowed Mu/(fcu b d^2) for single reinforcement: Rmax / gamma_c (Eq 4-4). */
    fun kLimit(fy: Double): Double = rMax(fy) / GAMMA_C

    /** Lever arm z for K = Mu/(fcu b d^2), capped at 0.95 d. */
    fun leverArm(k: Double, d: Double): Double = min(0.95 * d, d * (0.5 + sqrt(max(0.0, 0.25 - k / 0.893))))
}
