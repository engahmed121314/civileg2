// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.StrapFootingDesign
import com.civileg.app.domain.calculations.beam.BeamBarLayout
import com.civileg.app.domain.entities.CodeReference
import com.civileg.core.engineering.StrapFootingDesignEngine
import kotlin.math.sqrt

/**
 * تصميم القاعدة الشريطية حسب ACI 318
 * معاملات تحميل ACI §9.2: γD = 1.2, γL = 1.6
 */
class ACIStrapFooting : StrapFootingDesign {

    companion object {
        // ACI 318 §9.2: معاملات التحميل
        private const val LF_DEAD = 1.2
        private const val LF_LIVE = 1.6
    }

    override fun design(inputs: StrapFootingDesignEngine.Inputs): StrapFootingDesignEngine.Result {
        // ── InputGuard: loud failures, no silent zeros (ADR-010) ──
        InputGuard.notNull("inputs", inputs)
        InputGuard.positive("fcu", inputs.fcu)
        InputGuard.positive("fy", inputs.fy)
        InputGuard.positive("column1Load", inputs.column1Load)
        InputGuard.positive("column2Load", inputs.column2Load)
        InputGuard.positive("soilBearingCapacity", inputs.soilBearingCapacity)
        InputGuard.positive("distanceBetweenColumns", inputs.distanceBetweenColumns)
        InputGuard.nonNegative("column1Width", inputs.column1Width)
        InputGuard.nonNegative("column2Width", inputs.column2Width)

        // ── حقن معاملات تحميل ACI §9.2 ومعاملات الاختزال ──
        // ACI's capacities need both the strength conversion and phi. This file used to inject neither: punching ran
        // 0.33 sqrt(fcu) and one-way shear 0.17 sqrt(fcu) with no phi, which overstates each of them by 1.49 against
        // 0.75 x 0.33 x sqrt(0.8 fcu). The strap beam depth was already sized on f'c = 0.8 fcu, so one design carried
        // two concretes at once. f'c = 0.8 fcu stays the app's assumption, exactly as it already is in ACIFooting; it
        // is not a rule we have read in the print.
        val fcPrime = 0.8 * inputs.fcu
        val phiShear = 0.75
        val phiFlex = 0.90
        val beta1 = if (fcPrime <= 28.0) 0.85 else maxOf(0.65, 0.85 - 0.05 * (fcPrime - 28.0) / 7.0)
        val rhoBal = 0.85 * beta1 * (fcPrime / inputs.fy) * (0.003 / (0.003 + inputs.fy / 200000.0))
        val rnBal = phiFlex * rhoBal * inputs.fy * (1.0 - 0.5 * rhoBal * inputs.fy / (0.85 * fcPrime))
        val codeInputs = inputs.copy(
            deadLoadFactor = LF_DEAD,
            liveLoadFactor = LF_LIVE,
            // Two-way shear, ACI 22.6.5.2: vc = least of 0.33, 0.17(1+2/beta), 0.083(2+alpha_s d/b0), times sqrt(f'c);
            // alpha_s = 40 interior, 30 edge (22.6.5.3). Returned as phi*vc with phi = 0.75.
            punchingQcup = { _, d, b0, colB, colT, edge ->
                val beta = maxOf(colB, colT) / minOf(colB, colT).coerceAtLeast(1.0)
                val alphaS = if (edge) 30.0 else 40.0
                val r = sqrt(fcPrime)
                phiShear * minOf(0.33 * r, 0.17 * (1.0 + 2.0 / beta) * r, 0.083 * (2.0 + alphaS * d / b0) * r)
            },
            // Rn-rho method with phi = 0.90 on f'c; NaN above the balanced section, which the engine reports as a depth problem.
            flexureAs = { mu, b, d, _, fy ->
                val rn = mu * 1e6 / (phiFlex * b * d * d)
                val term = 1.0 - 2.0 * rn / (0.85 * fcPrime)
                if (term <= 0.0 || rn > rnBal / phiFlex) Double.NaN
                else (0.85 * fcPrime / fy) * (1.0 - sqrt(term)) * b * d
            },
            // One-way shear, ACI 22.5.5.1: phi*0.17*sqrt(f'c)
            beamQcu = phiShear * 0.17 * sqrt(fcPrime),
            // The stirrup term takes the same phi: ACI 318M-14 11.4.7.2 gives Vs = Av·fyt·d/s and 9.3.2.3 reduces it
            // by phi = 0.75. The engine used 0.87 (ECP's 1/gamma_s) on this lane too, which made phi·Vs 16% larger
            // than the code's beside a Vc that was already reduced.
            stirrupSteelFactor = phiShear,
            // phi*Mn/(b d^2) of the balanced section. This was the only term that used 0.8 fcu. The earlier expression
            // left out the /fy of rho_bal, giving a NEGATIVE Rn for fcu = 25, fy = 360 and a NaN strap depth.
            beamRnMax = rnBal,
            // SBC 304-CR 25.2.1 (ACI 318M-14 25.2.1): clear spacing in a row at least the greatest of 25 mm, the bar
            // diameter and 4/3 of the maximum aggregate. BeamBarLayout holds the same rule for this code with the app's
            // 20 mm aggregate, so the row is held to one value here and in the beam paths.
            clearSpacingMm = { dia -> BeamBarLayout.clearSpacing(BeamBarLayout.Code.SBC_ACI, dia.toInt()) },
            clearSpacingBasis = "SBC 304-CR 25.2.1 / ACI 318 25.2.1, 20 mm nominal maximum aggregate assumed"
        )

        val result = StrapFootingDesignEngine.design(codeInputs)

        // ── إضافة ملاحظات الكود ──
        val notes = result.codeNotes.toMutableList()
        notes.add("ACI 318 §9.2: γD=${LF_DEAD}, γL=${LF_LIVE}")
        notes.add("ACI 318 §13: Strap Footing Design")
        notes.add(CodeReference.ACI.FOOTING_BEARING)
        notes.add(CodeReference.ACI.FOOTING_REINFORCEMENT)

        return result.copy(codeNotes = notes)
    }
}
