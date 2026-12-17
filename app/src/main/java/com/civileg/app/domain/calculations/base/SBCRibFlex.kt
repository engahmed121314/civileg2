package com.civileg.app.domain.calculations.base

import kotlin.math.max
import kotlin.math.min

/**
 * SBC 304-CR-18 flexure for a waffle rib, as a [WaffleRibCalc.Flex] so the rib design path reads one model per code.
 *
 * Rectangular block 0.85 f'c over a = As fy / (0.85 f'c b), c = a / beta1 with beta1 from Table 22.2.2.4.3, and phi from
 * the net tensile strain per Tables 21.2.1 and 21.2.2 - 0.90 at and past eps_t = 0.005, interpolating from 0.65 below
 * eps_y. Capacity = phi As fy (d - a/2).
 *
 * The steel for a moment is solved from that same capacity function rather than from a second closed form: the
 * capacity is not monotone in As once phi starts falling, so the solver scans up to the As that puts the neutral axis
 * at the compression face and then bisects the first interval where capacity reaches the demand. One formula, one
 * place to be wrong.
 */
object SBCRibFlex {
    private const val ES = 200000.0
    private const val EPS_CU = 0.003

    fun beta1(fcPrime: Double): Double = when {
        fcPrime <= 28.0 -> 0.85
        fcPrime >= 55.0 -> 0.65
        else -> 0.85 - 0.05 * (fcPrime - 28.0) / 7.0
    }

    fun flex(fcPrime: Double, fy: Double, b: Double): WaffleRibCalc.Flex {
        val epsY = fy / ES
        fun phiFor(eps: Double): Double =
            if (eps >= 0.005) 0.90 else max(0.65, 0.65 + 0.25 * (eps - epsY) / (0.005 - epsY))
        fun depthOfBlock(asMm2: Double): Double = asMm2 * fy / (0.85 * fcPrime * b)
        fun cap(d: Double, asMm2: Double): Double {
            if (asMm2 <= 0.0 || d <= 0.0) return 0.0
            val a = depthOfBlock(asMm2)
            val c = a / beta1(fcPrime)
            val eps = EPS_CU * (d - c) / c
            if (eps <= 0.0) return 0.0
            return phiFor(eps) * asMm2 * fy * (d - a / 2.0) / 1e6
        }
        // The largest steel that still yields a positive strain: a = beta1 d.
        val asAtZeroStrain = 0.85 * fcPrime * b * beta1(fcPrime) * 1.0 / fy
        fun req(d: Double, mu: Double): Double {
            if (d <= 0.0 || mu <= 0.0) return 0.0
            val hi = asAtZeroStrain * d
            val steps = 200
            var prev = 0.0
            var lo = 0.0
            var found = -1.0
            for (i in 1..steps) {
                val x = hi * i / steps
                if (cap(d, x) >= mu) { lo = prev; found = x; break }
                prev = x
            }
            if (found < 0.0) return Double.POSITIVE_INFINITY   // no steel inside the section carries this moment
            var a = lo
            var bHi = found
            repeat(80) {
                val mid = (a + bHi) / 2.0
                if (cap(d, mid) < mu) a = mid else bHi = mid
            }
            return bHi
        }
        return WaffleRibCalc.Flex(
            ::req, ::cap, null,
            "SBC 304-CR-18 22.2: 0.85 f'c block, beta1 Table 22.2.2.4.3, phi from eps_t per Tables 21.2.1/21.2.2, " +
                "capacity phi As fy (d - a/2); As solved from that capacity, no second closed form"
        )
    }

    /** 9.6.1.2, the same rule the app already applies to a beam: As,min = max(0.25 sqrt(f'c)/fy, 1.4/fy) b d. */
    fun minimumSteelMm2(fcPrime: Double, fy: Double, b: Double, d: Double): Double =
        max(0.25 * kotlin.math.sqrt(fcPrime) / fy, 1.4 / fy) * b * d

    /** The smaller of two candidate areas, for a caller that has a calculated and a minimum area. */
    fun atLeastMinimum(calculated: Double, minimum: Double): Double = max(calculated, minimum)

    /** Guard against a caller handing in a non-positive section: no capacity, no requirement. */
    fun usable(d: Double, b: Double): Boolean = d > 0.0 && b > 0.0 && min(d, b).isFinite()
}
