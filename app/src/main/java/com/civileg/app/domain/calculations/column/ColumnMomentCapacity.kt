package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.entities.DesignCode
import kotlin.math.min

/**
 * The uniaxial moment capacity of a column section at an applied axial load, from one strain-compatibility solve.
 *
 * This solver lived inside CalculatorEngine, so the column page had it and the advanced page had a second one of its
 * own; two solvers of the same model, with two bar idealisations, is how one column came to get two answers. It is
 * here, once, and both column pages read it. The body is the one the column page has been reading, moved without a
 * change, so no figure the column page prints moves with it.
 */
object ColumnMomentCapacity {

    fun at(
        code: DesignCode,
        width: Double,
        depth: Double,
        reinforcementArea: Double,
        barDiameter: Double,
        fcu: Double,
        fy: Double,
        axialKn: Double,
        gammaC: Double = 1.5,
        gammaS: Double = 1.15,
        steelRows: List<Pair<Double, Double>>? = null,
        /** The cover the design ran on, so the capacity's bar positions are the design's own and not a constant. */
        coverMm: Double = if (code == DesignCode.SBC) 50.0 else 40.0
    ): Double {
        if (width <= 0.0 || depth <= 0.0 || reinforcementArea <= 0.0) return 0.0
        val cover = coverMm
        val dPrime = (cover + 10.0 + barDiameter / 2.0).coerceAtMost(depth * 0.45)
        val d = depth - dPrime
        val halfSteel = reinforcementArea / 2.0

        val fcDesign = when (code) {
            DesignCode.ECP -> 0.67 * fcu / gammaC
            DesignCode.ACI, DesignCode.SBC -> 0.85 * 0.8 * fcu
        }
        val fsDesign = when (code) {
            DesignCode.ECP -> minOf(fy,420.0) / gammaS
            DesignCode.ACI, DesignCode.SBC -> fy
        }
        val phi = if (code == DesignCode.ECP) 1.0 else 0.65
        val beta1 = when {
            code == DesignCode.ECP -> 0.80
            0.8 * fcu <= 28.0 -> 0.85
            else -> (0.85 - 0.05 * (0.8 * fcu - 28.0) / 7.0).coerceAtLeast(0.65)
        }
        val es = 200000.0
        val epsilonCu = 0.003
        val placed = steelRows != null

        fun solve(rows: List<Pair<Double, Double>>): Double {
            fun stress(c: Double, y: Double) = (epsilonCu * (c - y) / c * es).coerceIn(-fsDesign, fsDesign)

            fun axialAt(c: Double): Double {
                val a = min(beta1 * c, depth)
                var f = fcDesign * width * a
                for ((y, area) in rows) f += area * (stress(c, y) - if (placed && y <= a) fcDesign else 0.0)
                return f
            }

            fun momentAt(c: Double): Double {
                val a = min(beta1 * c, depth)
                var m = fcDesign * width * a * (depth / 2.0 - a / 2.0)
                for ((y, area) in rows) m += area * (stress(c, y) - if (placed && y <= a) fcDesign else 0.0) * (depth / 2.0 - y)
                return phi * m / 1e6
            }

            // Convert the factored demand to the code's nominal/design axial scale.
            val target = if (code == DesignCode.ECP) axialKn * 1000.0 else axialKn / phi * 1000.0
            val pureCompression = axialAt(depth * 20.0)
            val cappedTarget = min(target, pureCompression * 0.98)
            var lo = 1.0
            var hi = depth * 20.0
            repeat(60) {
                val mid = (lo + hi) / 2.0
                if (axialAt(mid) < cappedTarget) lo = mid else hi = mid
            }
            val c = (lo + hi) / 2.0
            return momentAt(c).coerceAtLeast(0.0)
        }

        if (steelRows == null) return solve(listOf(dPrime to halfSteel, d to halfSteel))
        return min(solve(steelRows), solve(steelRows.map { (depth - it.first) to it.second }))
    }
}
