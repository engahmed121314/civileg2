// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.aci.ACIFooting
import com.civileg.app.domain.calculations.base.FootingDesign
import com.civileg.app.domain.calculations.base.FootingDirection
import com.civileg.app.domain.calculations.ecp.ECPFooting
import com.civileg.app.domain.entities.ReinforcementResult
import com.civileg.app.domain.calculations.sbc.SBCFooting

/**
 * Strip and raft flexure for the selected code. ECP takes the entered fcu (cube). SBC and ACI take the entered
 * f'c (cylinder) directly, the same value their shear and punching checks use; no cube-to-cylinder conversion is applied.
 */
object FootingFlexureAtFc {
    /**
     * [sectionThicknessMm] is the member's own thickness where the caller knows it. ECP needs it because 6-7-1 item 2
     * states its section-area ratio on Ac = b x t, and a caller that passes nothing gets the ratio on b x d instead -
     * the two differ by the cover, so the arm is not the clause's arm even where, as on every section this app can
     * produce, the chapter-4 minimum is the larger of the two. [stripFooting] and [placedBarDiameterMm] turn on that
     * item's permitted alternative bar minimum (eight 10 mm bars per metre) for a strip footing that places a 10 mm bar.
     */
    fun reinforcement(
        engine: FootingDesign, strength: Double, fy: Double, d: Double, moment: Double, direction: FootingDirection,
        sectionThicknessMm: Double? = null, stripFooting: Boolean = false, placedBarDiameterMm: Double = 12.0
    ): ReinforcementResult = when (engine) {
        is SBCFooting -> engine.calculateFootingReinforcementFc(strength, fy, 1000.0, 1000.0, d, moment, direction)
        is ACIFooting -> engine.flexurePerMeterFc(strength, fy, d, d, moment, direction)
        is ECPFooting -> engine.calculateFootingReinforcement(
            strength, fy, 1000.0, 1000.0, d, moment, direction, sectionThicknessMm, stripFooting, placedBarDiameterMm
        )
        else -> engine.calculateFootingReinforcement(strength, fy, 1000.0, 1000.0, d, moment, direction)
    }
}
