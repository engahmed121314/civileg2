package com.civileg.app.domain.calculations.ecp

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Single-reinforcement flexure limits and lever arm per ECP 203-2025 (scanned PDF file-6f2d5588.pdf).
 *
 * Eq 4-4 (PDF, printed 4-5): Mumax = Rmax * fcu * b * d^2 / gamma_c.
 * Table 4-1 (PDF, printed 4-6): Rmax by steel grade (fy MPa): 240 0.214, 350 0.196, 400 0.189, 420 0.186,
 * 500 0.176, 600 0.165, 700 0.155. The table is printed for those seven grades and no other, so a grade between
 * rows has no Rmax and this object does not step it to a neighbour: [rowFor] returns the printed row or the refusal.
 * Eq 4-1/4-2 (PDF): Mu = (As fy/gs)(d - a/2), a = (As fy/gs)/((0.67 fcu/gc) b); lever arm z <= 0.95 d.
 *
 * Table 4-1 has one copy in the app and it lives in [ECP2025FlexureLimits]; this object reads it from there rather
 * than carrying a second list that can drift from it.
 */
object ECP2025Flexure {
    const val GAMMA_C = 1.5

    /** The printed Table 4-1 row for [fy], or the refusal. */
    fun rowFor(fy: Double): ECP2025FlexureLimits.Grade = ECP2025FlexureLimits.rowFor(fy)

    /** Largest allowed Mu/(fcu b d^2) for single reinforcement: Rmax / gamma_c (Eq 4-4), for a printed grade. */
    fun kLimit(g: ECP2025FlexureLimits.Grade.Printed): Double = g.rMax / GAMMA_C

    /** Lever arm z for K = Mu/(fcu b d^2), capped at 0.95 d. No grade enters this: it is geometry. */
    fun leverArm(k: Double, d: Double): Double = min(0.95 * d, d * (0.5 + sqrt(max(0.0, 0.25 - k / 0.893))))
}
