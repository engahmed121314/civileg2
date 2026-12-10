package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.aci.ACIFooting
import com.civileg.app.domain.calculations.base.FootingDesign
import com.civileg.app.domain.calculations.base.FootingDirection
import com.civileg.app.domain.entities.ReinforcementResult
import com.civileg.app.domain.calculations.sbc.SBCFooting

/**
 * Strip and raft flexure for the selected code. ECP takes the entered fcu (cube). SBC and ACI take the entered
 * f'c (cylinder) directly, the same value their shear and punching checks use; no cube-to-cylinder conversion is applied.
 */
object FootingFlexureAtFc {
    fun reinforcement(
        engine: FootingDesign, strength: Double, fy: Double, d: Double, moment: Double, direction: FootingDirection,
        /** Nominal maximum aggregate, mm. ECP needs it: 7-3-3-1 sets the bar spacing from it, and the ECP engine refuses a
         *  spacing check without it. The SBC and ACI rules do not read it. */
        maxAggregateMm: Double?
    ): ReinforcementResult = when (engine) {
        is SBCFooting -> engine.calculateFootingReinforcementFc(strength, fy, 1000.0, 1000.0, d, moment, direction)
        is ACIFooting -> engine.flexurePerMeterFc(strength, fy, d, d, moment, direction)
        else -> engine.calculateFootingReinforcement(strength, fy, 1000.0, 1000.0, d, moment, direction, maxAggregateMm)
    }
}
