package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.StrapFootingDesign
import com.civileg.app.domain.entities.CodeReference
import com.civileg.core.engineering.StrapFootingDesignEngine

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

        // ── حقن معاملات تحميل ACI §9.2 ──
        val codeInputs = inputs.copy(
            deadLoadFactor = LF_DEAD,
            liveLoadFactor = LF_LIVE,
            // phi*Mn/(b d^2) of the balanced section: rho_bal = 0.85*beta1*(f'c/fy)*0.003/(0.003+fy/Es), Rn = phi*rho*fy*(1 - 0.5*rho*fy/(0.85 f'c)), phi = 0.90,
            // f'c = 0.8 fcu as in ACIFooting (that conversion is not verified from the printed text). The earlier expression left out the /fy of rho_bal,
            // giving a NEGATIVE Rn for fcu = 25, fy = 360 and a NaN strap depth.
            beamRnMax = run {
                val fc = 0.8 * inputs.fcu
                val beta1 = if (fc <= 28.0) 0.85 else maxOf(0.65, 0.85 - 0.05 * (fc - 28.0) / 7.0)
                val rhoBal = 0.85 * beta1 * (fc / inputs.fy) * (0.003 / (0.003 + inputs.fy / 200000.0))
                0.90 * rhoBal * inputs.fy * (1.0 - 0.5 * rhoBal * inputs.fy / (0.85 * fc))
            }
        )

        val result = StrapFootingDesignEngine.design(codeInputs)

        // ── إضافة ملاحظات الكود ──
        val notes = result.codeNotes.toMutableList()
        notes.add("ACI 318 §9.2: γD=${LF_DEAD}, γL=${LF_LIVE}")
        notes.add("ACI 318 §13: Strap Footing Design")
        notes.add(CodeReference.ACI.FOOTING_BEARING)
        notes.add(CodeReference.ACI.FOOTING_REINFORCEMENT)

        // The text these checks rest on is not held in this project: ACI 318 22.6.5.2 for two-way shear, 22.5.5.1 for
        // one-way shear, 22.2 for flexure, and the phi factors of chapter 21. Supplying the hooks would mean placing a
        // phi nobody here can point at, so the checks are reported as not performed instead of computed on the raw
        // number with the legacy paths, which use the entered value as a concrete strength and apply no phi.
        notes.add(
            "Punching, one-way shear and flexure were not performed on this path: ACI 318 22.6.5.2 (two-way shear), " +
                "22.5.5.1 (one-way shear), 22.2 (flexure) and the phi factors of chapter 21 are not held in this project. " +
                "The figures in those rows come from the engine's legacy paths, which read the entered number as a " +
                "concrete strength and apply no phi; they are shown as not performed, not as results."
        )

        return result.copy(codeNotes = notes, strengthChecksPerformed = false)
    }
}
