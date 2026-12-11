package com.civileg.app.domain.calculations.ecp

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Single-reinforcement flexure limits and lever arm per ECP 203-2025 (scanned PDF file-6f2d5588.pdf).
 *
 * Eq 4-4 (PDF, printed 4-5): Mumax = Rmax * fcu * b * d^2 / gamma_c.
 * The Rmax rows are not repeated here: they live once, in [ECP2025FlexureLimits] (printed 4-6), which
 * is the only place the printed table is written down. For a fy between tabulated grades the next HIGHER grade is
 * used (smaller Rmax, conservative); the printed table carries no note on grades between rows, so
 * interpolation is not prescribed.
 * Eq 4-1/4-2 (PDF): Mu = (As fy/gs)(d - a/2), a = (As fy/gs)/((0.67 fcu/gc) b); lever arm z <= 0.95 d.
 */
object ECP2025Flexure {
    const val GAMMA_C = ECP2025FlexureLimits.GAMMA_C

    /** Rmax of the printed table, read from the one shared copy; grades above 700 use the 700 row. */
    fun rMax(fy: Double): Double = ECP2025FlexureLimits.rMax(fy)

    /** The tabulated grade that governs [fy]: the next higher row, or 700 above the last row. */
    fun rowGrade(fy: Double): Double = (table.firstOrNull { fy <= it.first } ?: table.last()).first

    /** Largest allowed Mu/(fcu b d^2) for single reinforcement: Rmax / gamma_c (Eq 4-4). */
    fun kLimit(fy: Double): Double = ECP2025FlexureLimits.kMax(fy)

    /** Lever arm z for K = Mu/(fcu b d^2), capped at 0.95 d. */
    fun leverArm(k: Double, d: Double): Double = min(0.95 * d, d * (0.5 + sqrt(max(0.0, 0.25 - k / 0.893))))
}
