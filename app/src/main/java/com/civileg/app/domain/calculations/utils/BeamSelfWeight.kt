package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode

/**
 * The beam's own weight per metre, kN/m: b x h x 25 kN/m3 (b, h in mm).
 * The beam page prints this number and the engine adds it, so both read this one function.
 */
fun beamSelfWeightKnPerM(widthMm: Double, heightMm: Double): Double =
    25.0 * (widthMm / 1000.0) * (heightMm / 1000.0)

/** The clear cover the beam design uses for a code when the user does not set one, mm. */
fun defaultBeamCoverMm(code: DesignCode): Double = when (code) {
    DesignCode.ECP -> 40.0
    DesignCode.ACI -> 40.0
    DesignCode.SBC -> 50.0
    else -> 40.0
}
