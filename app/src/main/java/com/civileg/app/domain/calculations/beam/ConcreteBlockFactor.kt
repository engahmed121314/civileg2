// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.entities.DesignCode

/**
 * The concrete stress-block depth factor beta1, one rule in one place.
 *
 * ECP 203-2025 fixes the block at 0.8 of the neutral-axis depth, so beta1 is 0.8 for every grade. ACI 318 and
 * SBC 304 state it on the cylinder strength f'c: 0.85 up to 28 MPa, then 0.05 less for each 7 MPa, and 0.65
 * from 55 MPa. This app enters the cube strength, so f'c = 0.8 fcu is the conversion those two codes take here.
 *
 * It was the one live member of a dead engine: CalculatorEngine's beam capacity check needs x = a / beta1 to
 * reach the tension strain the provided steel attains, and that call is the reason the rule could not simply be
 * deleted with the engine. The engine is gone; the rule lives where the beam's own rules live.
 */
object ConcreteBlockFactor {

    /** ECP 203-2025 4-1-2-1 item 9: the block depth is 0.8 of the neutral-axis depth. */
    const val ECP_BLOCK_DEPTH = 0.8

    /** beta1 for [fcuMpa], the cube strength this app enters, under [code]. */
    fun beta1(fcuMpa: Double, code: DesignCode): Double {
        InputGuard.inRange("fcu", fcuMpa, 15.0, 80.0)
        if (code == DesignCode.ECP) return ECP_BLOCK_DEPTH
        val fcPrime = fcuMpa * 0.8
        return when {
            fcPrime <= 28.0 -> 0.85
            fcPrime >= 55.0 -> 0.65
            else -> 0.85 - 0.05 * (fcPrime - 28.0) / 7.0
        }
    }
}
