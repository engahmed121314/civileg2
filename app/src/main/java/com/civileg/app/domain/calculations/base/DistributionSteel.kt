package com.civileg.app.domain.calculations.base

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min

/**
 * DIST-STEEL-1: footing distribution steel selection per metre width.
 * The old code picked a diameter whose count fell in 5..20 and then clamped the spacing
 * floor(1000/n) into [100, maxSp]; when more than 10 bars/m were needed the spacing was
 * silently raised to 100 mm and the provided steel fell below the required distAs.
 * Now the smallest diameter whose spacing floor(1000/n) lies in [100, maxSp] is used; if
 * none fits, a light case takes 12 mm at maxSp (provides >= required) and a heavy case
 * takes 25 mm at floor(1000/n) even below 100 mm (provided >= required).
 */
data class DistributionSteel(val diameter: Double, val barsPerMeter: Int, val spacing: Double) {
    /** Steel provided per metre width, mm2. */
    val providedAs: Double get() = (1000.0 / spacing) * PI * diameter * diameter / 4.0

    companion object {
        private val DIAMETERS = listOf(12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0)

        fun select(distAs: Double, d: Double): DistributionSteel {
            // No clause in this tree supports a footing distribution spacing, so nothing here invents one: the 750
            // that stood in this expression is a rib clear-spacing number borrowed into a mat, and it is gone. The
            // remaining 3d/450 pair is still uncited - FootingDistributionSpacing.of(code) says so, and the caller
            // applies no code cap until the code is read.
            val maxSp = min(450.0, 3.0 * d)
            for (dia in DIAMETERS) {
                val area = PI * dia * dia / 4.0
                val n = ceil(distAs / area).toInt().coerceAtLeast(1)
                val sp = floor(1000.0 / n)
                if (sp in 100.0..maxSp) return DistributionSteel(dia, n, sp)
            }
            val a12 = PI * 12.0 * 12.0 / 4.0
            val n12 = ceil(distAs / a12).toInt().coerceAtLeast(1)
            if (floor(1000.0 / n12) > maxSp) {
                return DistributionSteel(12.0, ceil(1000.0 / maxSp).toInt(), maxSp)
            }
            val a25 = PI * 25.0 * 25.0 / 4.0
            val n25 = ceil(distAs / a25).toInt()
            return DistributionSteel(25.0, n25, floor(1000.0 / n25))
        }
    }
}
