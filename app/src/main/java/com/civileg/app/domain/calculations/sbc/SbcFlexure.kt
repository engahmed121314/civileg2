package com.civileg.app.domain.calculations.sbc

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * SBC 304-CR-18 flexure with the strength reduction factor the section actually earns.
 *
 * Table 21.2.1 gives phi = 0.90 for tension-controlled flexure and 0.65 for compression-controlled members with tied
 * reinforcement. Table 21.2.2 fixes the boundary: a section is tension-controlled at eps_t >= eps_ty + 0.003, with
 * eps_ty = fy/Es (21.2.2.1) and Es = 200,000 MPa (20.2.2.2), and compression-controlled at eps_t <= eps_ty; between
 * the two, phi varies linearly from 0.65 to 0.90.
 *
 * Sizing steel with a fixed phi = 0.90 as the divisor is only right while the section stays tension-controlled. On a
 * section that does not, it understates the steel: phi is above the code's value, so the capacity it implies is above
 * the capacity the section has. This helper closes the loop instead of assuming: it sizes the steel at a phi, reads
 * eps_t back from the section it just sized, takes the phi that eps_t earns, and repeats until the two agree. phi only
 * ever falls as the steel grows, so the iteration is monotone and settles in a few passes.
 *
 * phi for shear (0.75, Table 21.2.1) is not here: it does not depend on the section's strain.
 */
object SbcFlexure {

    /** Es, SBC 304-CR-18 20.2.2.2 (printed p.169 carries Tables 21.2.1 and 21.2.2). */
    const val ES = 200000.0

    /** Table 21.2.1: tension-controlled flexure. */
    const val PHI_TENSION_CONTROLLED = 0.90

    /** Table 21.2.1: compression-controlled, tied reinforcement. */
    const val PHI_COMPRESSION_CONTROLLED = 0.65

    /** Table 21.2.2 boundary: eps_t at and above this is tension-controlled. */
    fun epsTensionControlled(fy: Double): Double = fy / ES + 0.003

    /** Table 21.2.2 boundary: eps_t at and below this is compression-controlled. */
    fun epsCompressionControlled(fy: Double): Double = fy / ES

    /** beta_1, SBC 304-CR-18 22.2.2.4.3: 0.85 down to 0.65 as f'c rises from 28 to 56 MPa. */
    fun beta1(fcPrime: Double): Double =
        if (fcPrime <= 28.0) 0.85 else max(0.65, 0.85 - 0.05 * (fcPrime - 28.0) / 7.0)

    /** phi from eps_t, Table 21.2.1 and 21.2.2, linear between the two boundaries. */
    fun phiFor(epsT: Double, fy: Double): Double {
        val ety = epsCompressionControlled(fy)
        val etc = epsTensionControlled(fy)
        return when {
            epsT <= ety -> PHI_COMPRESSION_CONTROLLED
            epsT >= etc -> PHI_TENSION_CONTROLLED
            else -> PHI_COMPRESSION_CONTROLLED +
                (PHI_TENSION_CONTROLLED - PHI_COMPRESSION_CONTROLLED) * (epsT - ety) / (etc - ety)
        }
    }

    /**
     * One solved flexural section.
     *
     * [hasSolution] is false when no amount of steel up to [rhoMax] carries [muKnm] even at phi = 0.65: the section is
     * compression-controlled and the answer is more depth, not more steel. [capped] is true when the steel that would
     * carry the moment exceeds [rhoMax] and was held at it.
     */
    data class Steel(
        val asRequired: Double,
        val rho: Double,
        val phi: Double,
        val epsT: Double,
        val iterations: Int,
        val hasSolution: Boolean,
        val capped: Boolean
    )

    /**
     * Required steel for a singly reinforced rectangular section, in mm^2, with phi taken from the section's own
     * strain (Table 21.2.1, 21.2.2) rather than assumed.
     *
     * @param muKnm design moment, kN.m
     * @param b section width, mm
     * @param d effective depth, mm
     * @param fcPrime f'c = 0.8 fcu, MPa
     * @param fy steel yield, MPa
     * @param rhoMax reinforcement ratio ceiling for the section, default 0.025
     */
    fun requiredSteel(
        muKnm: Double,
        b: Double,
        d: Double,
        fcPrime: Double,
        fy: Double,
        rhoMax: Double = 0.025
    ): Steel {
        if (muKnm <= 0.0 || b <= 0.0 || d <= 0.0) {
            return Steel(0.0, 0.0, PHI_TENSION_CONTROLLED, Double.POSITIVE_INFINITY, 0, true, false)
        }
        val mu = muKnm * 1e6
        val b1 = beta1(fcPrime)

        fun sectionAt(phi: Double): Triple<Double, Double, Boolean>? =
            rectangularAt(phi, mu, b, d, fcPrime, fy, rhoMax, b1)

        val at90 = sectionAt(PHI_TENSION_CONTROLLED)
        if (at90 == null) {
            // Not even at phi = 0.90, the most favourable factor, is there a tension-steel solution: the section is too
            // shallow for the moment, and a smaller phi only makes it worse.
            return Steel(Double.NaN, Double.NaN, PHI_TENSION_CONTROLLED, Double.NaN, 0, false, false)
        }

        // Tension-controlled at phi = 0.90 is the whole answer, and the common case on a footing.
        if (at90.second >= epsTensionControlled(fy)) {
            return Steel(at90.first * b * d, at90.first, PHI_TENSION_CONTROLLED, at90.second, 0, true, at90.third)
        }

        // Otherwise phi and the section are coupled: phi sets the steel, the steel sets eps_t, eps_t sets phi. The
        // residual g(phi) = phi(eps_t(phi)) - phi is monotone over [0.65, 0.90] (a smaller phi means more steel, a
        // smaller eps_t and a smaller phi still), so bisect it instead of chasing the fixed point.
        var lo = PHI_COMPRESSION_CONTROLLED
        var hi = PHI_TENSION_CONTROLLED
        if (sectionAt(lo) == null) {
            // The steel needed at phi = 0.65 is past the section's balanced point: more depth, not more steel.
            return Steel(Double.NaN, Double.NaN, lo, Double.NaN, 0, false, true)
        }
        var iterations = 0
        var phi = hi
        while (iterations < 80 && hi - lo > 1e-10) {
            iterations++
            phi = 0.5 * (lo + hi)
            val at = sectionAt(phi)
            if (at == null) {
                hi = phi
                continue
            }
            if (phiFor(at.second, fy) > phi) lo = phi else hi = phi
        }
        val at = sectionAt(phi) ?: sectionAt(lo) ?: at90
        return Steel(at.first * b * d, at.first, phiFor(at.second, fy), at.second, iterations, true, at.third)
    }

    /**
     * A rectangular section of width [b] at a given phi: reinforcement ratio, eps_t and whether the steel was held at
     * [rhoMax]. Null when the moment has no tension-steel solution at that phi.
     */
    private fun rectangularAt(
        phi: Double,
        mu: Double,
        b: Double,
        d: Double,
        fcPrime: Double,
        fy: Double,
        rhoMax: Double,
        b1: Double
    ): Triple<Double, Double, Boolean>? {
        val rn = mu / (phi * b * d * d)
        val discriminant = 1.0 - 2.0 * rn / (0.85 * fcPrime)
        if (discriminant <= 0.0) return null
        val rhoNeeded = (0.85 * fcPrime / fy) * (1.0 - sqrt(discriminant))
        val capped = rhoNeeded > rhoMax
        val rhoUsed = if (capped) rhoMax else rhoNeeded
        // a = As fy/(0.85 f'c b), c = a/beta_1, eps_t = 0.003 (d - c)/c
        val a = rhoUsed * fy * d / (0.85 * fcPrime)
        val c = a / b1
        val eps = if (c > 0.0) 0.003 * (d - c) / c else Double.POSITIVE_INFINITY
        return Triple(rhoUsed, eps, capped)
    }

    /**
     * Required steel for a T section: flange width [bf], web width [bw], flange thickness [hf], effective depth [d].
     *
     * While the compression block stays inside the flange the section is a rectangle of width [bf], and this returns
     * the rectangular answer unchanged, from the same code path, so the two cannot drift apart.
     *
     * Once the block runs into the web the section is not a rectangle and must not be sized as one: the block spans
     * the overhang and the web together, C = 0.85 f'c [(bf - bw) hf + bw a], so eps_t comes from a neutral axis that
     * only that section has. For a candidate phi the block depth follows from the quadratic in a, eps_t follows from
     * c = a/beta_1, and the same monotone residual phi(eps_t(phi)) - phi is bisected as in the rectangular case.
     *
     * No solution is reported the way the rectangular entry point reports it - asRequired NaN with hasSolution false -
     * not by saturating at the balanced condition.
     */
    fun requiredSteelT(
        muKnm: Double,
        bf: Double,
        bw: Double,
        hf: Double,
        d: Double,
        fcPrime: Double,
        fy: Double,
        rhoMax: Double = 0.025
    ): Steel {
        if (muKnm <= 0.0 || bf <= 0.0 || bw <= 0.0 || d <= 0.0) {
            return Steel(0.0, 0.0, PHI_TENSION_CONTROLLED, Double.POSITIVE_INFINITY, 0, true, false)
        }
        // A web wider than the flange, or no flange at all, is a rectangle.
        if (bf <= bw || hf <= 0.0) {
            return requiredSteel(muKnm, bf, d, fcPrime, fy, rhoMax)
        }
        val rect = requiredSteel(muKnm, bf, d, fcPrime, fy, rhoMax)
        if (rect.hasSolution) {
            val aRect = rect.asRequired * fy / (0.85 * fcPrime * bf)
            if (aRect <= hf) return rect
        }

        val mu = muKnm * 1e6
        val b1 = beta1(fcPrime)
        val flangeForce = 0.85 * fcPrime * (bf - bw) * hf      // N, the overhang the web block sits beside
        val flangeMoment = flangeForce * (d - hf / 2.0)        // N.mm, its lever arm to the tension steel

        // The T section at a given phi; null when the moment cannot be carried at that phi.
        fun tAt(phi: Double): Triple<Double, Double, Boolean>? {   // a, eps_t, capped
            val k = mu / phi - flangeMoment
            if (k <= 0.0) {
                // The flange alone carries it at this phi: the section is a rectangle of width bf here.
                val r = rectangularAt(phi, mu, bf, d, fcPrime, fy, rhoMax, b1) ?: return null
                val aRect = r.first * fy * d / (0.85 * fcPrime)
                return Triple(aRect, r.second, r.third)
            }
            val discriminant = d * d - 2.0 * k / (0.85 * fcPrime * bw)
            if (discriminant < 0.0) return null
            val a = d - sqrt(discriminant)
            if (a <= hf) {
                val r = rectangularAt(phi, mu, bf, d, fcPrime, fy, rhoMax, b1) ?: return null
                val aRect = r.first * fy * d / (0.85 * fcPrime)
                return Triple(aRect, r.second, r.third)
            }
            val c = a / b1
            val eps = if (c > 0.0) 0.003 * (d - c) / c else Double.POSITIVE_INFINITY
            val asT = 0.85 * fcPrime * ((bf - bw) * hf + bw * a) / fy
            return Triple(a, eps, asT > rhoMax * bw * d)
        }

        val at90 = tAt(PHI_TENSION_CONTROLLED)
        if (at90 == null) {
            // Not even at phi = 0.90 is there a section that carries this moment.
            return Steel(Double.NaN, Double.NaN, PHI_TENSION_CONTROLLED, Double.NaN, 0, false, false)
        }
        // As from the compression the block carries: 0.85 f'c bf a inside the flange, 0.85 f'c [(bf-bw) hf + bw a] once
        // it reaches the web.
        fun steelFor(a: Double): Double =
            if (a <= hf) 0.85 * fcPrime * bf * a / fy
            else 0.85 * fcPrime * ((bf - bw) * hf + bw * a) / fy

        if (at90.second >= epsTensionControlled(fy)) {
            val asArea = steelFor(at90.first)
            return Steel(asArea, asArea / (bw * d), PHI_TENSION_CONTROLLED, at90.second, 0, true, at90.third)
        }

        var lo = PHI_COMPRESSION_CONTROLLED
        var hi = PHI_TENSION_CONTROLLED
        if (tAt(lo) == null) {
            return Steel(Double.NaN, Double.NaN, lo, Double.NaN, 0, false, true)
        }
        var iterations = 0
        var phi = hi
        while (iterations < 80 && hi - lo > 1e-10) {
            iterations++
            phi = 0.5 * (lo + hi)
            val at = tAt(phi)
            if (at == null) {
                hi = phi
                continue
            }
            if (phiFor(at.second, fy) > phi) lo = phi else hi = phi
        }
        val at = tAt(phi) ?: tAt(lo) ?: at90
        val asArea = steelFor(at.first)
        return Steel(asArea, asArea / (bw * d), phiFor(at.second, fy), at.second, iterations, true, at.third)
    }
}
