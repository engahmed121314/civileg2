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
        val foundationLengthMm: Double,  // طول الأساس (mm)
        val foundationWidthMm: Double,   // عرض الأساس (mm)
        val foundationThicknessMm: Double, // سماكة الأساس (mm)
        val columnLoadKN: Double,        // حمل العمود المركزي (kN)
        val momentKNm: Double,           // عزم الانقلاب (kN.m)
        val soilBearingCapacityKpa: Double, // سعة التربة المسموحة (kPa)
        val soilUnitWeightKnm3: Double,  // poids النوعي للتربة (kN/m3)
        val frictionAngleDeg: Double,    // زاوية الاحتكاك الداخلية للتربة (degrees)
        val fcu: Double,                 // مقاومة الخرسانة (MPa)
        val fy: Double,                  // إجهاد دخوب الحديد (MPa)
        val embedmentDepthMm: Double,    // عمق دفن الأساس (mm)
        val horizontalForceKN: Double = 0.0 // القوة الأفقية عند القاعدة (kN)، 0 = لا يوجد فحص انزلاق
    )

    data class BearingResult(
        val maxPressureKpa: Double,      // أقصى ضغط تحت الأساس (kPa)
        val minPressureKpa: Double,      // أقل ضغط تحت الأساس (kPa)
        val averagePressureKpa: Double,  // متوسط الضغط (kPa)
        val allowablePressureKpa: Double, // الضغط المسموح (kPa)
        val isSafe: Boolean
    )

    /**
     * Settlement on the soil structure page. Nothing computes it today, and this type now says so rather than
     * reporting a bare isSafe.
     *
     * [computed] is the flag the pile settlement result already carries (SettlementAnalysis.SettlementResult): a
     * consumer must not read NaN as safe, and a row that was not computed is not a row that passed. The two numbers
     * stay NaN when nothing was computed - they are not moved to 0.0, which a reader would take for a settlement of
     * zero - and isSafe is false in that state, so a consumer that ignores [computed] still cannot read this as a pass.
     */
    data class SettlementResult(
        val totalSettlementMm: Double,   // الهبوط الكلي (mm)
        val allowableSettlementMm: Double, // الهبوط المسموح (mm)
        val isSafe: Boolean,
        /** True when a settlement was actually computed. False = the numbers are NaN and isSafe says nothing. */
        val computed: Boolean = false
    ) {
        init {
            require(computed || !isSafe) {
                "A settlement that was not computed cannot report isSafe: a consumer would read it as a pass"
            }
        }
    }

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