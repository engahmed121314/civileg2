package com.civileg.app.domain.calculations.base

/**
 * واجهة تصميم فتحات الحوائط (Wall Opening Design) عبر الأكواد المختلفة (ECP/ACI/SBC).
 *
 * تُستخدم عندما يُفتح فتحة في حائط خرساني مسلح (حامل أو غير حامل) وتُصمم
 * التسليح حول الفتحة لتعويض الخرسانة المفقودة وتوزيع الأحمال بأمان.
 *
 * الوحدات: mm للأبعاد، kN/kN.m للأحمال، MPa للإجهادات.
 */
interface WallOpeningDesign {
    data class Inputs(
        val wallHeightMm: Double,        // ارتفاع الحائط (mm)
        val wallThicknessMm: Double,     // سماكة الحائط (mm)
        val openingWidthMm: Double,      // عرض الفتحة (mm)
        val openingHeightMm: Double,     // ارتفاع الفتحة (mm)
        val openingFromBaseMm: Double,   // مسافة أسفل الفتحة من قاعدة الحائط (mm)
        val wallLengthMm: Double,        // طول الحائط بين الدعامات (mm)
        val fcu: Double,                 // مقاومة الخرسانة (MPa)
        val fy: Double,                  // إجهاد دخوب الحديد (MPa)
        /** الحمل الخطي النهائي (factored) فوق الفتحة شاملاً الوزن الذاتي، kN/m. يجوز أن يكون صفراً. */
        val loadAboveOpeningKNm: Double,
        /**
         * تأكيد صريح من المستخدم أن [loadAboveOpeningKNm] حمل نهائي (مُعامَل) وشامل الوزن الذاتي.
         * بدونه لا يُعتمد أي حكم بالأمان: النتيجة NOT_ASSESSED حتى لو نجحت كل الفحوص.
         */
        val loadBasisConfirmed: Boolean = false,
        /** بعد الفتحة عن طرف الحائط الأيسر (mm). null = الفتحة في منتصف الحائط. */
        val openingOffsetFromLeftMm: Double? = null,
        /**
         * الغطاء الخرساني الصافي (mm): قيمة يدخلها المستخدم وتُستخدم كما هي.
         * الحد الأدنى للمتانة على مسار ECP يتوقف على الظروف البيئية: الجداول (2-21) إلى (2-23).
         * على مسار SBC 304-CR-18: جدول 20.6.1.3.1. على مسار ACI 318: مدخل برنامج بلا بند مُسند.
         */
        val coverMm: Double = 25.0
    )

    data class ReinforcementResult(
        val barDiameterMm: Double,
        val numberOfBars: Int,
        val spacingMm: Double,
        val areaProvidedMm2: Double,
        val areaRequiredMm2: Double,
        val isSafe: Boolean
    )

    /** الحكم الوحيد للصفحة: ناجح / فاشل / معلّق (لا يوجد حكمان معاً). */
    enum class Status { PASS, FAIL, NOT_ASSESSED }

    data class Result(
        val openingReinforcement: ReinforcementResult,    // تسليح حول الفتحة
        val headerBeamReinforcement: ReinforcementResult, // تسليح الكمر العلوي فوق الفتحة
        val sillReinforcement: ReinforcementResult,       // تسليح العتبة السفلية
        val verticalReinforcementEachSide: ReinforcementResult, // تسليح رأسي على كل جانب
        val maxStressMpa: Double = 0.0,                   // مهمل: فحص الإجهاد حُذف (لا مصدر كودي)
        val status: Status,
        val warnings: List<String> = emptyList(),
        /** English twins of [warnings], index-parallel; every export prints these. */
        val warningsEn: List<String>? = emptyList(), // null when the row predates the field (a restored design)
        val codeNotes: List<String> = emptyList(),
        val calculationSteps: List<String> = emptyList(),
        /**
         * المدخلات التي حُسبت منها هذه النتيجة: الشكل والتقرير يُرسمان منها، لا من قراءة ثانية للحقول.
         * null في صف مُستعاد يسبق وجود هذا الحقل؛ حينها لا يُرسم شيء ولا تُستبدل قيمة صفرية.
         */
        val inputs: Inputs? = null,
        /** تفاصيل تصميم الكمرة العلوية والتسليح (تملؤها محركات ECP فقط حالياً). */
        val lintel: LintelDetail? = null
    ) {
        /** اختصار توافقي: آمن فقط عندما يكون الحكم PASS صراحة. */
        val isSafe: Boolean get() = status == Status.PASS
    }

    /**
     * نتائج تصميم الكمرة العلوية (العتب) وشبكة الحائط، كلها من ECP 203-2025.
     * الأبعاد mm، الإجهادات MPa.
     */
    data class LintelDetail(
        val depthMm: Double,                 // h = ارتفاع الحائط - مسافة الفتحة عن القاعدة - ارتفاع الفتحة
        val effectiveDepthMm: Double,        // d
        val spanMm: Double,                  // البحر الفعال Le (بند 6-3-1-2)
        val clearSpanMm: Double,             // Ln = عرض الفتحة الصافي
        val spanToDepth: Double,             // Le/d
        val mode: String,                    // DEEP | BEAM | STRUT_AND_TIE (1.25 < Le/d <= 4) | NO_SECTION
        val designMomentKNm: Double,
        val designShearKN: Double,           // Qu عند القطاع الحرج
        val shearStressMpa: Double,          // qu
        val shearStressLimitMpa: Double,     // qu,max
        val stirrupDiaMm: Double,
        val stirrupLegs: Int,
        val stirrupSpacingMm: Double,
        val verticalMeshDiaMm: Double,       // لكل وجه، جدول 6-14
        val verticalMeshSpacingMm: Double,
        val horizontalMeshDiaMm: Double,     // لكل وجه، جدول 6-14
        val horizontalMeshSpacingMm: Double,
        val openingOffsetLeftMm: Double,     // بعد الفتحة عن الطرف الأيسر المستخدم فعلاً
        val coverMm: Double,
        val utilization: Double,             // أكبر نسبة طلب/سعة لمعيار من الكود (قص، أو عزم عند فشله فعلاً)
        val utilizationMember: String? = null, // FLEXURE_BAR_FIT عندما يحكم رقم العنوان نسبة انحناء/مطابقة تسليح
        val flexureFitRatio: Double? = null  // mu/phi*Mn: نسبة مطابقة انحناء تُعرض كسطر، ولا تدخل رقم العنوان إلا عند فشلها
    )

    fun design(inputs: Inputs): Result
}