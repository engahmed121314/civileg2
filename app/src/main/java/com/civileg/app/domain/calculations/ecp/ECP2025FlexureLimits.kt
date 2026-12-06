package com.civileg.app.domain.calculations.ecp

import kotlin.math.min

/**
 * Single-reinforcement flexural limit per ECP 203-2025, read on the page images of the supplied edition,
 * Table 4-1 printed 4-6: c_max/d, mu_max and Rmax by steel yield stress fy, compression-side steel only.
 * Eq 4-4: Mu,max = Rmax fcu b d^2 / gamma_c. Item 9 of 4-1-2-1: stress block a = 0.8 c.
 *
 * The table prints three columns and the app uses all three. The derived value from c_max/d through the 0.8 c
 * block does not reproduce the printed Rmax column exactly: it sits above it at 240, 350, 500 and 600 N/mm2 and
 * below it at 400, 420 and 700, by 0.9% at 400 and 1.2% at 420. Eq 4-4 names the printed Rmax, so kMax applies
 * that column as it stands; taking the lower of the two held the app under the tabulated ceiling at the two
 * grades used most here, and the staircase engine already reads the column without that clamp. muMax still
 * takes the lower of the two. Between printed rows both columns are interpolated linearly, and the interpolation
 * is labelled as an interpolation, not as a tabulated value.
 *
 * Replaces the balanced-strain K with the 0.9 factor, which allowed about 45% more moment than the code
 * (fcu 25, fy 360: 0.186 vs 0.130).
 */
object ECP2025FlexureLimits {
    const val GAMMA_C = 1.5
    private const val GAMMA_S = 1.15
    private const val BLOCK_DEPTH_FACTOR = 0.8

    /** Table 4-1, c_max/d. */
    private val CMAX_OVER_D = listOf(240.0 to 0.50, 350.0 to 0.45, 400.0 to 0.42, 420.0 to 0.41, 500.0 to 0.39, 600.0 to 0.36, 700.0 to 0.33)
    /** Table 4-1, Rmax. */
    private val RMAX = listOf(240.0 to 0.214, 350.0 to 0.196, 400.0 to 0.189, 420.0 to 0.186, 500.0 to 0.176, 600.0 to 0.165, 700.0 to 0.155)
    /** Table 4-1, mu_max as a coefficient on fcu. */
    private val MU_MAX = listOf(240.0 to 8.56e-4, 350.0 to 5.23e-4, 400.0 to 4.36e-4, 420.0 to 4.08e-4, 500.0 to 3.19e-4, 600.0 to 2.46e-4, 700.0 to 1.96e-4)

    private fun interpolate(t: List<Pair<Double, Double>>, fy: Double): Double {
        if (fy <= t.first().first) return t.first().second
        if (fy >= t.last().first) return t.last().second
        val i = t.indexOfLast { it.first <= fy }
        val (f0, v0) = t[i]; val (f1, v1) = t[i + 1]
        return v0 + (v1 - v0) * (fy - f0) / (f1 - f0)
    }

    /** Lowest and highest grade Table 4-1 prints; outside them the table holds no row to read. */
    const val FY_MIN = 240.0
    const val FY_MAX = 700.0

    /** True when Table 4-1 prints a row at or around this grade, i.e. the limit can be read or interpolated. */
    fun covers(fy: Double): Boolean = fy.isFinite() && fy >= FY_MIN && fy <= FY_MAX

    fun cMaxOverD(fy: Double): Double = interpolate(CMAX_OVER_D, fy)

    /** Table 4-1 Rmax, interpolated between printed rows. */
    fun rMax(fy: Double): Double = interpolate(RMAX, fy)

    /** Table 4-1 mu_max coefficient on fcu, interpolated between printed rows. */
    fun muMaxCoefficient(fy: Double): Double = interpolate(MU_MAX, fy)

    /** K,max = Rmax / gamma_c with K = Mu / (fcu b d^2), the tabulated Rmax column of Table 4-1 (Eq 4-4). */
    fun kMax(fy: Double): Double = rMax(fy) / GAMMA_C

    /** mu_max = As,max / (fcu b d) from Eq 4-5, never above the printed mu_max column. */
    fun muMax(fcu: Double, fy: Double): Double {
        val u = BLOCK_DEPTH_FACTOR * cMaxOverD(fy)
        val derived = (0.67 * fcu / GAMMA_C) * u / (fy / GAMMA_S)
        return min(derived, muMaxCoefficient(fy) * fcu)
    }
}
