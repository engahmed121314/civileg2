package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode

/**
 * The clear cover the beam engine uses for a code (CalculatorEngine.designBeam), in one place. The engine records it on
 * BeamResult.coverMm and every beam drawing, schedule and weight reads that value. These are the engine's own defaults
 * (ECP 40, ACI 40, SBC 50 mm), not an exposure-class lookup, so they stay labelled as defaults wherever they are shown.
 */
object BeamCover {
    fun defaultMm(code: DesignCode): Double = when (code) {
        DesignCode.SBC -> 50.0
        else -> 40.0
    }

    /** The cover the engine recorded on the result; the code default when the result predates the field (0). */
    fun of(recordedMm: Double, code: DesignCode): Double = if (recordedMm > 0.0) recordedMm else defaultMm(code)
}
