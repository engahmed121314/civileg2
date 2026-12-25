package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.StrapFootingDesign
import com.civileg.app.domain.calculations.beam.BeamBarLayout
import com.civileg.app.domain.entities.CodeReference
import com.civileg.core.engineering.StrapFootingDesignEngine
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * تصميم القاعدة الشريطية حسب الكود السعودي SBC 304
 * SBC 304 Strap Footing Design — يوسع ويتطور وليس مجرد حراسة
 *
 * التوسعات:
 * - تحقق InputGuard لكل المدخلات قبل الحساب (ADR-010)
 * - مرجع SBC 304 البند 13 (القواعد)
 * - معاملات تحميل سعودية: 1.4D + 1.7L (SBC 304 جدول 5.3.1، المعادلة 5.3.1ب؛ 1.2D + 1.6L ملاحظة [1] بشرط مهندس فحص خاص معتمد وغير مطروحة)
 * - غطاء خرساني حسب حالة التعرض: 75 مم للصب على التربة، و50 مم للسطح المعرض للجو (أسياخ 18 إلى 50 مم)
 */
class SBCStrapFooting : StrapFootingDesign {

    companion object {
        // SBC 304-CR-18 Table 5.3.1, Eq (5.3.1b): U = 1.4.D + 1.7.L (+ 0.5(Lr or R)).
        // 1.2.D + 1.6.L is allowed only with approved special inspection (note [1]).
        private const val LF_DEAD = 1.4
        private const val LF_LIVE = 1.7

        // SBC 304-CR-18 20.6.1.3.1: cover comes from the exposure condition of the face, not from the exposure class of 19.3.
        private const val SBC_COVER_CAST_AGAINST_GROUND = 75.0         // mm — cast against and permanently in contact with ground
        private const val SBC_COVER_EXPOSED_WEATHER_DIA18_TO_50 = 50.0 // mm — exposed to weather or in contact with ground, Dia 18 to Dia 50
        private const val SBC_MIN_THICKNESS = 300.0   // mm — أقل سماكة للقاعدة
    }

    override fun design(inputs: StrapFootingDesignEngine.Inputs): StrapFootingDesignEngine.Result {
        // ── InputGuard: تحقق صارم قبل أي حساب (ADR-010: loud failures, no silent zeros) ──
        InputGuard.notNull("inputs", inputs)
        InputGuard.positive("fcu", inputs.fcu)
        InputGuard.positive("fy", inputs.fy)
        InputGuard.positive("column1Load", inputs.column1Load)
        InputGuard.positive("column2Load", inputs.column2Load)
        InputGuard.positive("soilBearingCapacity", inputs.soilBearingCapacity)
        InputGuard.positive("distanceBetweenColumns", inputs.distanceBetweenColumns)
        InputGuard.nonNegative("column1Width", inputs.column1Width)
        InputGuard.nonNegative("column2Width", inputs.column2Width)

        // ── حقن معاملات تحميل SBC 304 جدول 5.3.1 ──
        // SBC 304-CR-18 works on f'c = 0.8 fcu (same as SBCFooting); the engine's legacy paths use fcu directly with no phi,
        // which overstated every capacity. Hooks below put phi and f'c in.
        val fcPrime = 0.8 * inputs.fcu
        val phiShear = 0.75
        val phiFlex = 0.90
        val beta1 = if (fcPrime <= 28.0) 0.85 else max(0.65, 0.85 - 0.05 * (fcPrime - 28.0) / 7.0)
        val rhoBal = 0.85 * beta1 * (fcPrime / inputs.fy) * (0.003 / (0.003 + inputs.fy / 200000.0))
        val rnBal = phiFlex * rhoBal * inputs.fy * (1.0 - 0.5 * rhoBal * inputs.fy / (0.85 * fcPrime))
        val codeInputs = inputs.copy(
            deadLoadFactor = LF_DEAD,
            liveLoadFactor = LF_LIVE,
            // Two-way shear, SBC 304-CR-18 Table 22.6.5.2: vc = least of 0.33, 0.17(1+2/beta), 0.083(2+alpha_s d/b0), times sqrt(f'c);
            // alpha_s = 40 interior, 30 edge (22.6.5.3). Returned as phi*vc (phi = 0.75).
            punchingQcup = { _, d, b0, colB, colT, edge ->
                val beta = max(colB, colT) / min(colB, colT).coerceAtLeast(1.0)
                val alphaS = if (edge) 30.0 else 40.0
                val r = sqrt(fcPrime)
                phiShear * minOf(0.33 * r, 0.17 * (1.0 + 2.0 / beta) * r, 0.083 * (2.0 + alphaS * d / b0) * r)
            },
            // Rn-rho method with phi = 0.90 and f'c (as SBCFooting.calculateFootingReinforcement); NaN above the balanced section.
            flexureAs = { mu, b, d, _, fy ->
                val rn = mu * 1e6 / (phiFlex * b * d * d)
                val term = 1.0 - 2.0 * rn / (0.85 * fcPrime)
                if (term <= 0.0 || rn > rnBal / phiFlex) Double.NaN
                else (0.85 * fcPrime / fy) * (1.0 - sqrt(term)) * b * d
            },
            // One-way shear, 22.5.5.1: phi*0.17*sqrt(f'c)
            beamQcu = phiShear * 0.17 * sqrt(fcPrime),
            // The stirrup term takes the same phi as the concrete term beside it (22.5.5.1 for the steel, the factor
            // from 9.3.2.3): Vs = Av·fyt·d/s times 0.75. 0.87 is ECP's 1/gamma_s, and it overstated phi·Vs here.
            stirrupSteelFactor = phiShear,
            // As,min on gross area, SBC 304-CR-18 Table 8.6.1.1: 0.0020 for fy<420, max(0.0018*420/fy, 0.0014) for fy>=420 (same rule as SBCFooting)
            footingMinSteelRatio = if (inputs.fy < 420.0) 0.0020 else max(0.0018 * 420.0 / inputs.fy, 0.0014),
            beamRnMax = rnBal,  // phi*Mn/(b d^2) of the balanced section (as the field doc says); was built from fcu
            // SBC 304-CR 25.2.1: clear spacing in a row at least the greatest of 25 mm, the bar diameter and 4/3 of
            // the maximum aggregate (BeamBarLayout holds the same rule for this code with the app's 20 mm aggregate).
            clearSpacingMm = { dia -> BeamBarLayout.clearSpacing(BeamBarLayout.Code.SBC_ACI, dia.toInt()) },
            clearSpacingBasis = "SBC 304-CR 25.2.1, 20 mm nominal maximum aggregate assumed"
        )

        val result = StrapFootingDesignEngine.design(codeInputs)

        // ── إضافة ملاحظات الكود السعودي ──
        val notes = result.codeNotes.toMutableList()
        notes.add("SBC 304 Table 5.3.1: γD=${LF_DEAD}, γL=${LF_LIVE}")
        notes.add("SBC 304 §13: Strap Footing Design")
        notes.add(CodeReference.SBC.FOOTING_BEARING)
        notes.add(CodeReference.SBC.FOOTING_REINFORCEMENT)
        notes.add("Cover, SBC 304 20.6.1.3.1: ${SBC_COVER_CAST_AGAINST_GROUND}mm cast against ground; ${SBC_COVER_EXPOSED_WEATHER_DIA18_TO_50}mm exposed to weather, Dia 18 to Dia 50")
        notes.add("Min thickness: ${SBC_MIN_THICKNESS}mm")

        return result.copy(codeNotes = notes)
    }
}
