package com.civileg.app.domain.calculations.base

import kotlin.math.floor

/**
 * The number of bars a run carries at a given spacing: the number of SPACES across the clear width, plus one.
 *
 * One implementation, because three places ask this question - the isolated footing's two directions, the isolated
 * footing's transverse row, and the combined footing's derived fallback - and three copies of an expression are three
 * chances to answer differently about the same footing.
 *
 * The epsilon is not decoration. An exact division does not always land on its own answer in a double: 1800 mm of
 * clear width at 900/7 = 128.57142857142858 mm is fourteen spaces, and `1800 / (900 / 7)` evaluates to
 * 13.999999999999998, so a bare `floor` answers 13 and the run is counted as 14 bars. That is a quantity the report
 * prices and a bank reads, decided by the last bit of a division. The tolerance is relative to the number of spaces, so
 * it stays far below the half-space that would mean a different count, and an exact division resolves to the answer
 * the arithmetic gives.
 */
object BarRunCount {

    /** Bars across [clearMm] at [spacingMm], never fewer than [atLeast]. Zero when there is no spacing to divide by. */
    fun across(clearMm: Double, spacingMm: Double, atLeast: Int = 5): Int {
        if (!(spacingMm > 0.0) || !clearMm.isFinite()) return 0
        val spaces = clearMm / spacingMm
        if (spaces < 0.0) return atLeast
        val resolved = floor(spaces + 1e-9 * maxOf(1.0, spaces))
        return maxOf(atLeast, resolved.toInt() + 1)
    }
}
