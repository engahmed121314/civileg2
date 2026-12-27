// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.StrapFootingDesign
import com.civileg.app.domain.entities.CodeReference
import com.civileg.core.engineering.StrapFootingDesignEngine
import kotlin.math.max
import kotlin.math.sqrt

/**
 * تصميم القاعدة الشريطية حسب ECP 203
 * معاملات تحميل ECP §2.3: γD = 1.4, γL = 1.6
 */
class ECPStrapFooting : StrapFootingDesign {

    companion object {
        // ECP 203 §2.3: معاملات التحميل
        private const val LF_DEAD = 1.4
        private const val LF_LIVE = 1.6
        private const val GAMMA_S = 1.15
        /** Nominal maximum aggregate, mm. The app's existing assumption, not a design input: the minimum clear
         *  distance between adjacent bars depends on it, so the refusal sentence names it. */
        private const val STRAP_AGGREGATE_MM = 20.0
    }

    override fun design(inputs: StrapFootingDesignEngine.Inputs): StrapFootingDesignEngine.Result {
        // ── InputGuard (ADR-010) — ECP 203 §2.3 ──
        InputGuard.notNull("inputs", inputs)
        InputGuard.positive("fcu", inputs.fcu)
        InputGuard.positive("fy", inputs.fy)
        InputGuard.positive("column1Load", inputs.column1Load)
        InputGuard.positive("column2Load", inputs.column2Load)
        InputGuard.positive("soilBearingCapacity", inputs.soilBearingCapacity)
        InputGuard.positive("distanceBetweenColumns", inputs.distanceBetweenColumns)
        InputGuard.nonNegative("column1Width", inputs.column1Width)
        InputGuard.nonNegative("column2Width", inputs.column2Width)

        // ── حقن معاملات تحميل ECP §2.3 ──
        val codeInputs = inputs.copy(
            deadLoadFactor = LF_DEAD,
            liveLoadFactor = LF_LIVE,
            // ECP 203-2025 Eq 4-46 punching (edge column alpha 3, interior 4), K-method flexure and Eq 4-30 concrete
            // shear share (cracked, with stirrups) instead of the ACI-style 0.33*sqrt(fcu), phi/Rn and 0.17*sqrt(fcu).
            punchingQcup = { fcu, d, b0, colB, colT, edge ->
                ECP2025ConcreteShear.punchingQcup(
                    fcu, d, b0, colB, colT,
                    if (edge) ColumnPosition.EDGE else ColumnPosition.INTERIOR
                )
            },
            flexureAs = { mu, b, d, fcu, fy ->
                val k = mu * 1e6 / (fcu * b * d * d)
                if (k > ECP2025Flexure.kLimit(fy)) Double.NaN  // Eq 4-4 / Table 4-1
                else mu * 1e6 / (fy / GAMMA_S * ECP2025Flexure.leverArm(k, d))
            },
            beamQcu = 0.12 * sqrt(inputs.fcu / ECP2025ConcreteShear.GAMMA_C),
            beamRnMax = ECP2025Flexure.kLimit(inputs.fy) * inputs.fcu,  // Eq 4-4 / Table 4-1 (ECP 203 printed 4-5..4-6)
            // ECP 203-2025 divides the stirrup steel by gamma_s, so Vs = Av·fy·d/(gamma_s·s). 1/1.15 is the number this
            // line already carried; it is passed here so the engine never has to assume which code it is designing to.
            stirrupSteelFactor = 1.0 / GAMMA_S,
            // ECP 203-2025 6-7-1 items 2 and 5: footing min steel on b*t (0.25% mild, 0.15%-0.18% high grade), at least 5 phi 12 per metre,
            // and a thickness of at least 300 mm and not less than the smaller column dimension. Replaces the unsourced 0.0015*b*h for the footing slabs.
            footingMinSteelRatio = ECP2025FootingRules.minSteelSectionRatio(inputs.fcu, inputs.fy),
            footingMinSteelAreaPerM = ECP2025FootingRules.MIN_BARS_AS_PER_M,
            footingNotThinnerThanColumn = true,
            // ECP 203-2025 7-3-3-1, the minimum clear distance between bars: the greater of the largest single-bar
            // diameter, the equivalent bundle diameter and 1.5 x the nominal maximum aggregate, per figure 7-2-أ
            // for single bars. The clause is recorded at ECPFooting.kt:423-429, which says it is not applied on that
            // path because the aggregate is not an input. The 20 mm aggregate is the app's existing assumption, so
            // the basis string carries it into the sentence the refusal prints.
            clearSpacingMm = { dia -> maxOf(dia, 1.5 * STRAP_AGGREGATE_MM) },
            clearSpacingBasis = "ECP 203 7-3-3-1, ${STRAP_AGGREGATE_MM.toInt()} mm nominal maximum aggregate assumed"
        )

        val result = StrapFootingDesignEngine.design(codeInputs)

        // ── إضافة ملاحظات الكود ──
        val notes = result.codeNotes.toMutableList()
        notes.add("ECP 203 §2.3: γD=${LF_DEAD}, γL=${LF_LIVE}")
        notes.add("ECP 203 durability minima are Tables 2-21..2-23 by exposure class; no single cast-against-earth value was located, so the cover is a design input")
        notes.add("ECP 203 §7: Strap Footing Design")
        notes.add(CodeReference.ECP.FOOTING_BEARING)
        notes.add(CodeReference.ECP.FOOTING_REINFORCEMENT)

        return result.copy(codeNotes = notes)
    }
}
