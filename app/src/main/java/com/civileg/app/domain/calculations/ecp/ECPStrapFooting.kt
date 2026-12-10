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
            // Each line of the step list states the clause that governs it; a line with no established clause prints the app-rule
            // sentence instead. Punching (Eq 4-46) belongs to the footing lines, not to the strap beam's moment or stirrups.
            stepRefs = mapOf(
                com.civileg.core.engineering.StrapFootingDesignEngine.StrapStep.STRAP_MOMENT to "ECP 203-2025 Eq 4-4, Table 4-1",
                com.civileg.core.engineering.StrapFootingDesignEngine.StrapStep.STRAP_SHEAR_STEEL to "ECP 203-2025 Eq 4-4, Table 4-1",
                com.civileg.core.engineering.StrapFootingDesignEngine.StrapStep.STRAP_STIRRUPS to "ECP 203-2025 Eq 4-30"
            ),
            beamRnMax = ECP2025Flexure.kLimit(inputs.fy) * inputs.fcu,  // Eq 4-4 / Table 4-1 (ECP 203-2025 printed 4-5..4-6)
            // ECP 203-2025 6-7-1 items 2 and 5: footing min steel on b*t (0.25% mild, 0.15%-0.18% high grade), at least 5 phi 12 per metre,
            // and a thickness of at least 300 mm and not less than the smaller column dimension. Replaces the unsourced 0.0015*b*h for the footing slabs.
            footingMinSteelRatio = ECP2025FootingRules.minSteelSectionRatio(inputs.fcu, inputs.fy),
            footingMinSteelAreaPerM = ECP2025FootingRules.MIN_BARS_AS_PER_M,
            footingNotThinnerThanColumn = true
        )

        val result = StrapFootingDesignEngine.design(codeInputs)

        // ── إضافة ملاحظات الكود ──
        val notes = result.codeNotes.toMutableList()
        notes.add("ECP 203 §2.3: γD=${LF_DEAD}, γL=${LF_LIVE}")
        notes.add("Cover: ECP 203-2025 durability minima are Tables 2-21..2-23 (printed..2-34) by exposure class; no single cast-against-earth value was located, so the cover is a design input")
        notes.add("ECP 203 §7: Strap Footing Design")
        notes.add(CodeReference.ECP.FOOTING_BEARING)
        notes.add(CodeReference.ECP.FOOTING_REINFORCEMENT)

        return result.copy(codeNotes = notes)
    }
}
