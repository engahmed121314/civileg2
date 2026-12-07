package com.civileg.app.domain.calculations.sbc

import kotlin.math.min

/**
 * Nominal flexural strengths for the joint check of SBC 304-CR-18 18.7.3.2: sum of column Mn >= (6/5) x sum of beam Mn,
 * evaluated at the faces of the joint, strength reduction factor 1.0 (the clause asks for nominal strengths).
 *
 * This object computes numbers only. Nothing calls it yet: whether the check is a row on the column seismic page, and what
 * it does when the axial force for the governing direction is not available, is the user's decision and is not made here.
 *
 * Section analysis follows 22.2: eps_cu 0.003 (22.2.2.1), 0.85 f'c over a = beta1 c (22.2.2.4), beta1 by 22.2.2.4.3, Es 200000
 * (20.2.2.2), steel elastic to fy; a bar inside the stress block displaces 0.85 f'c. f'c is a parameter: the caller states
 * which strength it passes, this object does not convert from cube strength.
 */
object SBCJointStrength {
    private const val ES = 200000.0
    private const val EPS_CU = 0.003

    /** Reinforcement at depthMm from the compression face of the section as analysed, total area areaMm2. */
    data class Layer(val depthMm: Double, val areaMm2: Double)

    internal fun beta1(fcPrime: Double): Double = when {
        fcPrime <= 28.0 -> 0.85
        fcPrime < 55.0 -> 0.85 - 0.05 * (fcPrime - 28.0) / 7.0
        else -> 0.65
    }

    /** Axial force (N, compression +) and moment about mid-height (N.mm) at neutral axis depth c. */
    internal fun forces(widthMm: Double, heightMm: Double, fcPrime: Double, fy: Double, layers: List<Layer>, c: Double): Pair<Double, Double> {
        val a = min(beta1(fcPrime) * c, heightMm)
        val f85 = 0.85 * fcPrime
        var p = f85 * widthMm * a
        var m = p * (heightMm / 2.0 - a / 2.0)
        for (l in layers) {
            var fs = (ES * EPS_CU * (c - l.depthMm) / c).coerceIn(-fy, fy)
            if (l.depthMm <= a) fs -= f85
            p += fs * l.areaMm2
            m += fs * l.areaMm2 * (heightMm / 2.0 - l.depthMm)
        }
        return Pair(p, m)
    }

    /**
     * Nominal moment (kN.m) of a rectangular section at the axial force axialKn (compression positive), by finding the
     * neutral axis depth at which the nominal axial strength equals that force. Null when the force lies outside what the
     * section can carry (above its pure compression strength or below its pure tension strength): no flexural strength exists
     * for that force.
     */
    fun nominalMomentKnM(
        widthMm: Double, heightMm: Double, fcPrime: Double, fy: Double, layers: List<Layer>, axialKn: Double
    ): Double? {
        require(widthMm > 0.0 && heightMm > 0.0 && fcPrime > 0.0 && fy > 0.0) { "Section and material values must be positive." }
        require(layers.isNotEmpty() && layers.all { it.areaMm2 > 0.0 && it.depthMm > 0.0 && it.depthMm < heightMm }) {
            "Every layer needs a positive area and a depth inside the section."
        }
        val target = axialKn * 1000.0
        var lo = 0.1
        var hi = 100.0 * heightMm
        if (target < forces(widthMm, heightMm, fcPrime, fy, layers, lo).first) return null
        if (target > forces(widthMm, heightMm, fcPrime, fy, layers, hi).first) return null
        repeat(200) {
            val mid = 0.5 * (lo + hi)
            if (forces(widthMm, heightMm, fcPrime, fy, layers, mid).first < target) lo = mid else hi = mid
        }
        return forces(widthMm, heightMm, fcPrime, fy, layers, 0.5 * (lo + hi)).second / 1e6
    }

    /**
     * One beam end at the joint face. Bar depths are measured from the face they are nearest to: topBars from the top face,
     * bottomBars from the bottom face. slabTopBars are slab bars within the effective slab width of 6.3.2 that are developed
     * at the critical section (18.7.3.2 lets them count when the slab is in tension), depth from the top face; leave empty
     * otherwise. flangeThicknessMm, when given, is the slab thickness over a compression flange of width widthMm; the
     * rectangular block must then stay inside it.
     */
    data class BeamEnd(
        val widthMm: Double,
        val heightMm: Double,
        val topBars: List<Layer>,
        val bottomBars: List<Layer>,
        val slabTopBars: List<Layer> = emptyList(),
        val flangeThicknessMm: Double? = null
    )

    private fun fromOtherFace(layers: List<Layer>, heightMm: Double) = layers.map { Layer(heightMm - it.depthMm, it.areaMm2) }

    /** Hogging (top in tension, compression at the bottom). Slab bars join the tension steel here only. */
    fun beamHoggingKnM(e: BeamEnd, fcPrime: Double, fy: Double): Double? {
        if (e.topBars.isEmpty() && e.slabTopBars.isEmpty()) return null
        val tension = fromOtherFace(e.topBars + e.slabTopBars, e.heightMm)
        val compression = e.bottomBars
        return nominalMomentKnM(e.widthMm, e.heightMm, fcPrime, fy, tension + compression, 0.0)
    }

    /**
     * Sagging (bottom in tension, compression at the top). Null when the stress block would pass below a stated flange
     * thickness, because the section is then not rectangular and this object does not analyse a T.
     */
    fun beamSaggingKnM(e: BeamEnd, fcPrime: Double, fy: Double): Double? {
        if (e.bottomBars.isEmpty()) return null
        val tension = fromOtherFace(e.bottomBars, e.heightMm)
        val compression = e.topBars
        val m = nominalMomentKnM(e.widthMm, e.heightMm, fcPrime, fy, tension + compression, 0.0) ?: return null
        e.flangeThicknessMm?.let { hf ->
            // a = beta1 c from the same solution: recompute c by the equilibrium search used above
            val layers = tension + compression
            var lo = 0.1
            var hi = 100.0 * e.heightMm
            repeat(200) {
                val mid = 0.5 * (lo + hi)
                if (forces(e.widthMm, e.heightMm, fcPrime, fy, layers, mid).first < 0.0) lo = mid else hi = mid
            }
            if (beta1(fcPrime) * 0.5 * (lo + hi) > hf) return null
        }
        return m
    }

    /**
     * Sum of beam strengths for one sway direction, over the beams framing into the joint IN THE PLANE CONSIDERED. The
     * clause sums strengths so that the column moments oppose the beam moments: for sway to the right the beam on the left
     * of the joint is in sagging and the beam on the right is in hogging, and the reverse for sway to the left. A missing
     * beam (exterior joint) contributes nothing. Null if any beam's strength cannot be formed.
     */
    fun beamSumKnM(left: BeamEnd?, right: BeamEnd?, swayRight: Boolean, fcPrime: Double, fy: Double): Double? {
        var sum = 0.0
        if (left != null) sum += (if (swayRight) beamSaggingKnM(left, fcPrime, fy) else beamHoggingKnM(left, fcPrime, fy)) ?: return null
        if (right != null) sum += (if (swayRight) beamHoggingKnM(right, fcPrime, fy) else beamSaggingKnM(right, fcPrime, fy)) ?: return null
        return sum
    }

    /** One direction of the check: column strengths summed for that direction's axial forces, and the beam sum for it. */
    data class Direction(val columnSumKnM: Double, val beamSumKnM: Double)

    /**
     * 18.7.3.2: the equation holds for beam moments in both directions, so the ratio is the smaller of
     * columnSum / ((6/5) beamSum) over the directions given. Null when no direction has a beam strength to compare.
     */
    fun jointRatio(directions: List<Direction>): Double? {
        val ratios = directions.filter { it.beamSumKnM > 0.0 }.map { it.columnSumKnM / (1.2 * it.beamSumKnM) }
        return ratios.minOrNull()
    }
}
