package com.civileg.app.domain.calculations.ecp

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Single-reinforcement flexure limits and lever arm per ECP 203-2025 (scanned PDF file-6f2d5588.pdf).
 *
 * Eq 4-4 (PDF, printed 4-5): Mumax = Rmax * fcu * b * d^2 / gamma_c.
 * Table 4-1 (PDF, printed 4-6): Rmax by steel grade (fy MPa): 240 0.214, 350 0.196, 400 0.189, 420 0.186,
 * 500 0.176, 600 0.165, 700 0.155.
 * Eq 4-1/4-2 (PDF): Mu = (As fy/gs)(d - a/2), a = (As fy/gs)/((0.67 fcu/gc) b); lever arm z <= 0.95 d.
 *
 * The table itself is not copied here: [ECP2025FlexureLimits] holds the printed rows and the refusal for a grade the
 * table does not print, and this object reads its Rmax from there. The second copy that used to sit here stepped a
 * grade between rows up to the next higher row on its own, which is how a 360 N/mm2 design could come out on the 400
 * row; one table, one refusal, one answer.
 */
object ECP2025Flexure {
    const val GAMMA_C = 1.5

    /** The printed Table 4-1 row for [fy], or the refusal. */
    fun rowFor(fy: Double): ECP2025FlexureLimits.Grade = ECP2025FlexureLimits.rowFor(fy)

    /** Rmax of Table 4-1 (Eq 4-4), for a grade the table prints. */
    fun rMax(fy: Double): Double = ECP2025FlexureLimits.rMax(fy)

    /**
     * The grade whose printed row governs [fy]. Table 4-1 is not stepped, so for a printed grade this is the grade
     * itself, and for any other grade it is still the entered grade: the row that answers for it is the refusal.
     */
    fun rowGrade(fy: Double): Double = ECP2025FlexureLimits.rowFor(fy).fy

    /** Largest allowed Mu/(fcu b d^2) for single reinforcement: Rmax / gamma_c (Eq 4-4). */
    fun kLimit(fy: Double): Double = ECP2025FlexureLimits.kMax(fy)

    /** Lever arm z for K = Mu/(fcu b d^2), capped at 0.95 d. */
    fun leverArm(k: Double, d: Double): Double = min(0.95 * d, d * (0.5 + sqrt(max(0.0, 0.25 - k / 0.893))))
}
