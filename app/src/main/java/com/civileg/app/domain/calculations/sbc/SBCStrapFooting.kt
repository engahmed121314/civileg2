package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.StrapFootingDesign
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
 * - غطاء خرساني أكبر في البيئات المالحة (75 مم)
 */
class SBCStrapFooting : StrapFootingDesign {

    companion object {
        // SBC 304-CR-18 Table 5.3.1, Eq (5.3.1b): U = 1.4.D + 1.7.L (+ 0.5(Lr or R)).
        // 1.2.D + 1.6.L is allowed only with approved special inspection (note [1]).
        private const val LF_DEAD = 1.4
        private const val LF_LIVE = 1.7

        // SBC 304 §4: الغطاء الخرساني
        private const val SBC_COVER_CORROSIVE = 75.0  // mm — البيئة المالحة (السعودية)
        private const val SBC_COVER_NORMAL = 50.0     // mm — عادي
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

        // ── حقن معاملات تحميل SBC 304 جدول 5.3.1 (ص 31) ──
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
            // As,min on gross area, SBC 304-CR-18 Table 8.6.1.1: 0.0020 for fy<420, max(0.0018*420/fy, 0.0014) for fy>=420 (same rule as SBCFooting)
            footingMinSteelRatio = if (inputs.fy < 420.0) 0.0020 else max(0.0018 * 420.0 / inputs.fy, 0.0014),
            beamRnMax = rnBal  // phi*Mn/(b d^2) of the balanced section (as the field doc says); was built from fcu
        )

        val result = StrapFootingDesignEngine.design(codeInputs)

        // ── إضافة ملاحظات الكود السعودي ──
        val notes = result.codeNotes.toMutableList()
        notes.add("SBC 304 Table 5.3.1: γD=${LF_DEAD}, γL=${LF_LIVE}")
        notes.add("SBC 304 §13: Strap Footing Design")
        notes.add(CodeReference.SBC.FOOTING_BEARING)
        notes.add(CodeReference.SBC.FOOTING_REINFORCEMENT)
        // The cover this design ran on is the page's field, not either constant. The two constants are the app's own
        // environment values, cited to a table we have not read, so the sheet must not print either as the cover or as
        // a figure confirmed from that table.
        // The number below is the one this lane handed the engine, and not a field read back from the result: the
        // engine's Result carries the cover only as text inside codeNotes, so there is no record here to read. The
        // design cannot have run on anything other than the inputs it was given.
        val coverUsed = if (inputs.cover % 1.0 == 0.0) "%.0f".format(inputs.cover) else "%.1f".format(inputs.cover)
        notes.add(
            "Cover: $coverUsed mm, the value entered on the page and the cover this design ran on. " +
                "${SBC_COVER_CORROSIVE.toInt()} mm (بيئة مالحة) and ${SBC_COVER_NORMAL.toInt()} mm (عادي) are the app's " +
                "two environment values, cited to SBC 304 Table 20.6.1.3.1, which this app has not read (CLAUSE_LOG F-06); " +
                "neither is a figure this app has confirmed from that table."
        )
        notes.add("Min thickness: ${SBC_MIN_THICKNESS}mm")

        return result.copy(codeNotes = notes)
    }
}
