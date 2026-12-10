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

/** The lane's practical minimum waist, mm: a construction assumption, not a code check. */
fun stairMinWaistMm(code: DesignCode): Double = when (code) {
    DesignCode.ECP -> com.civileg.app.domain.calculations.ecp.ECPStaircase.MIN_WAIST
    DesignCode.ACI -> com.civileg.app.domain.calculations.aci.ACIStaircase.MIN_WAIST
    DesignCode.SBC -> com.civileg.app.domain.calculations.sbc.SBCStaircase.MIN_WAIST
}

/**
 * The waist depth a stair lane adopts, mm. The app sizes it because the page has no thickness input:
 * the smallest 10 mm multiple meeting the code's deemed-to-satisfy span/thickness row, never below the
 * lane's practical minimum. A cantilever step spans the stair width, so its span is the width.
 * The stair page prints this depth and the engine designs on it, so both read this one function.
 */
fun stairWaistThicknessMm(
    spanMm: Double,
    stairWidthMm: Double,
    fy: Double,
    code: DesignCode,
    cantileverStep: Boolean
): Double {
    val thicknessSpanMm = if (cantileverStep) stairWidthMm else spanMm
    val requiredWaistMm = when (code) {
        DesignCode.ECP -> thicknessSpanMm * (0.40 + fy / 700.0) / if (cantileverStep) 10.0 else 25.0
        DesignCode.ACI, DesignCode.SBC -> thicknessSpanMm / 20.0 * (0.4 + fy / 700.0)
    }
    return maxOf(kotlin.math.ceil(requiredWaistMm / 10.0) * 10.0, stairMinWaistMm(code))
}

/**
 * The waist's own weight per m2 of inclined surface, kN/m2: t x 25 kN/m3.
 * The stair page prints this number and the engine adds it when the engineer says the typed dead load
 * leaves the waist out, so both read this one function.
 */
fun stairWaistSelfWeightKnM2(waistThicknessMm: Double): Double = waistThicknessMm / 1000.0 * 25.0

/**
 * cos(theta) for a flight, the factor that turns a load measured on the slope into a load on plan.
 * Written as the lanes write it, through degrees, so the printed factor is the factor they applied.
 */
fun stairSlopeCosTheta(spanM: Double, totalRiseM: Double): Double {
    val slopeAngleDeg = Math.toDegrees(kotlin.math.atan(totalRiseM / spanM))
    return kotlin.math.cos(Math.toRadians(slopeAngleDeg))
}

/**
 * A slab's own weight per m2 of plan, kN/m2: t x 25 kN/m3.
 * The slab page prints this number and the engine designs on the dead load as entered, which means the
 * total that has to contain it, so both read this one function.
 */
fun slabSelfWeightKnM2(thicknessMm: Double): Double = thicknessMm / 1000.0 * 25.0

/**
 * The self weight a waffle panel carries per m2 of plan, kN/m2, as the waffle design takes it: the full solid
 * depth, topping plus rib, with no credit for the voids. It is an envelope, and it is deliberately on the safe
 * side. The page prints this number and the engine designs from it, so the two cannot differ.
 */
fun waffleEnvelopeSelfWeightKnM2(toppingThicknessMm: Double, ribHeightMm: Double): Double =
    slabSelfWeightKnM2(toppingThicknessMm + ribHeightMm)
