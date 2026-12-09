package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode

/**
 * The beam's own weight per metre, kN/m: b x h x 25 kN/m3 (b, h in mm).
 * The beam page prints this number and the engine adds it, so both read this one function.
 */
fun beamSelfWeightKnPerM(widthMm: Double, heightMm: Double): Double =
    25.0 * (widthMm / 1000.0) * (heightMm / 1000.0)

/**
 * A column's own weight, kN: b x d x L x 25 kN/m3, with the length along the member's own axis in mm.
 * A circular column's section is pi d2/4. The column page prints this number and the engine adds it
 * (times the code's dead-load factor), so both read this one function.
 */
fun columnSelfWeightKn(
    widthMm: Double,
    depthMm: Double,
    memberLengthMm: Double,
    isCircular: Boolean = false
): Double {
    val grossArea = if (isCircular) Math.PI * widthMm * widthMm / 4.0 else widthMm * depthMm
    return 25.0 * grossArea * memberLengthMm / 1e9
}

/** The clear cover the beam design uses for a code when the user does not set one, mm. */
fun defaultBeamCoverMm(code: DesignCode): Double = when (code) {
    DesignCode.ECP -> 40.0
    DesignCode.ACI -> 40.0
    DesignCode.SBC -> 50.0
    else -> 40.0
}
