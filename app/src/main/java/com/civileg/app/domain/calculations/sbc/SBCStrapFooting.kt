package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.StrapFootingDesign
import com.civileg.app.domain.entities.CodeReference
import com.civileg.core.engineering.StrapFootingDesignEngine

/**
 * تصميم القاعدة الشريطية حسب الكود السعودي SBC 304
 * SBC 304 Strap Footing Design — يوسع ويتطور وليس مجرد حراسة
 *
 * التوسعات:
 * - تحقق InputGuard لكل المدخلات قبل الحساب (ADR-010)
 * - مرجع SBC 304 البند 13 (القواعد)
 * - معاملات تحميل سعودية: 1.2D + 1.6L (SBC 304 §9.2)
 * - غطاء خرساني أكبر في البيئات المالحة (75 مم)
 */
class SBCStrapFooting : StrapFootingDesign {

    companion object {
        // SBC 304-CR-18 Table 5.3.1 (printed p.32), Eq (5.3.1b): U = 1.4.D + 1.7.L (+ 0.5(Lr or R)).
        // 1.2.D + 1.6.L is allowed only with approved special inspection (note [1], printed p.32-32).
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
        val codeInputs = inputs.copy(
            deadLoadFactor = LF_DEAD,
            liveLoadFactor = LF_LIVE
        )

        val result = StrapFootingDesignEngine.design(codeInputs)

        // ── إضافة ملاحظات الكود السعودي ──
        val notes = result.codeNotes.toMutableList()
        notes.add("SBC 304 Table 5.3.1 (printed p.32): γD=${LF_DEAD}, γL=${LF_LIVE}")
        notes.add("SBC 304 §13: Strap Footing Design")
        notes.add(CodeReference.SBC.FOOTING_BEARING)
        notes.add(CodeReference.SBC.FOOTING_REINFORCEMENT)
        notes.add("Cover: ${SBC_COVER_CORROSIVE}mm (بيئة مالحة) / ${SBC_COVER_NORMAL}mm (عادي)")
        notes.add("Min thickness: ${SBC_MIN_THICKNESS}mm")

        return result.copy(codeNotes = notes)
    }
}
