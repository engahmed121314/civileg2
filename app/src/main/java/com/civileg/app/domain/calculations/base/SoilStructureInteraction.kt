package com.civileg.app.domain.calculations.base

/**
 * واجهة تفاعل المنشأ مع التربة (Soil-Structure Interaction) عبر الأكواد المختلفة (ECP/ACI/SBC).
 *
 * تُستخدم لتحليل توزيع الضغوط تحت الأساسات، حساب الهبوط، وتقييم التفاعل بين
 * البنية والتربة تحتها.
 *
 * الوحدات: mm للأبعاد، kN/kN.m للأحمال، kPa لضغط التربة، MPa للإجهادات.
 */
interface SoilStructureInteraction {
    data class Inputs(
        // Only what a check on this page reads. Thickness, embedment, unit weight, fcu and fy were collected and
        // validated here and read by nothing: this page computes bearing pressure and no-tension from statics, and
        // no concrete design. The drawing and the report still ask for thickness and embedment, because they draw
        // and print a section; those are page geometry, not design inputs, and they no longer reach the engine.
        val foundationLengthMm: Double,  // طول الأساس (mm)
        val foundationWidthMm: Double,   // عرض الأساس (mm)
        val columnLoadKN: Double,        // حمل العمود المركزي (kN)
        val momentKNm: Double,           // عزم الانقلاب (kN.m)
        val soilBearingCapacityKpa: Double, // سعة التربة المسموحة (kPa)
        val frictionAngleDeg: Double,    // زاوية الاحتكاك الداخلية للتربة (degrees)
        val horizontalForceKN: Double = 0.0 // القوة الأفقية عند القاعدة (kN)، 0 = لا يوجد فحص انزلاق
    )

    data class BearingResult(
        val maxPressureKpa: Double,      // أقصى ضغط تحت الأساس (kPa)
        val minPressureKpa: Double,      // أقل ضغط تحت الأساس (kPa)
        val averagePressureKpa: Double,  // متوسط الضغط (kPa)
        val allowablePressureKpa: Double, // الضغط المسموح (kPa)
        val isSafe: Boolean
    )

    data class SettlementResult(
        val totalSettlementMm: Double,   // الهبوط الكلي (mm)
        val allowableSettlementMm: Double, // الهبوط المسموح (mm)
        val isSafe: Boolean
    )

    data class StabilityResult(
        val factorOfSafetyOverturning: Double,  // معامل الأمان ضد الانقلاب
        val factorOfSafetySliding: Double,      // معامل الأمان ضد الانزلاق
        val factorOfSafetyBearing: Double,      // نسبة الضغط المسموح إلى أقصى ضغط
        val isSafe: Boolean
    )

    data class Result(
        val bearing: BearingResult,
        val settlement: SettlementResult,
        val stability: StabilityResult,
        val maxSoilPressureKpa: Double,
        val minSoilPressureKpa: Double,
        val isSafe: Boolean,
        val bearingChecksPass: Boolean = false,
        val verdict: String = "",
        val warnings: List<String> = emptyList(),
        val codeNotes: List<String> = emptyList(),
        val calculationSteps: List<String> = emptyList()
    )

    fun design(inputs: Inputs): Result
}