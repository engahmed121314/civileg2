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
        val horizontalForceKN: Double = 0.0, // القوة الأفقية عند القاعدة (kN)، 0 = لا يوجد فحص انزلاق
        /**
         * قطاع العمود. البند 6-7-1 item 5 يجعل الحد الأدنى لسماكة القاعدة هو الأكبر بين 300 مم والبعد الأصغر للعمود،
         * فلا يمكن تكوين ذلك الحد بدون هذين البُعدين. صفر يعني أنهما لم يُدخلا، والصف يقول ذلك ولا يفترض قطاعًا.
         */
        val columnWidthMm: Double = 0.0,
        val columnDepthMm: Double = 0.0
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
        /**
         * e = M/P in mm, and L/6 in mm on the design's own L, as the engine formed them. A drawing that divides the
         * inputs again, or takes its kern from a length it clamped for layout, reaches a different answer than the
         * verdict beside it; these fields are what it reads instead.
         */
        val eccentricityMm: Double = 0.0,
        val kernLimitMm: Double = 0.0,
        /** e <= L/6 on the design's own L: full contact, as the engine decided it. */
        val fullContact: Boolean = false,
        val verdict: String = "",
        /**
         * The same verdict in English, for the two sheets this page exports: the DXF sheet and the drawing the PDF
         * carries. Both print English throughout, so handing them [verdict] put an Arabic sentence on an English
         * sheet - and the drawing had to split it on an Arabic comma to fit it, which put an Arabic literal in an
         * export writer. Empty means the engine has no English form; the sheets then print no verdict rather than
         * falling back to the Arabic one.
         */
        val verdictEn: String = "",
        val warnings: List<String> = emptyList(),
        val codeNotes: List<String> = emptyList(),
        val calculationSteps: List<String> = emptyList(),
        /**
         * الصفوف نفسها بالإنجليزية. تقرير PDF الإنجليزي يأخذ هذه القائمة؛ تسليمه القائمة العربية يطبع خطوات عربية
         * على ورقة إنجليزية. فارغة تعني أن المحرك لا يملكها، فيقع المستهلك على العربية كما يفعل محرك فتحات الحوائط.
         */
        val calculationStepsEn: List<String> = emptyList()
    )

    fun design(inputs: Inputs): Result
}