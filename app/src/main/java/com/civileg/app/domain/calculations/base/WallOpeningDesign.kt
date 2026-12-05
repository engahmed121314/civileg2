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
        /** الغطاء الخرساني الصافي (mm)، ECP 203-2025 جدول (2-21). */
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

    /**
     * What a warning line is, set where the engine adds it. FAILURE: a check ran and failed. NOT_ASSESSED: a check or
     * design step that was not performed (a limitation, not a result). INFO: a statement that is neither.
     * Consumers map by this kind, never by matching text.
     */
    enum class WarningKind { FAILURE, NOT_ASSESSED, INFO }

    data class Result(
        val openingReinforcement: ReinforcementResult,    // تسليح حول الفتحة
        val headerBeamReinforcement: ReinforcementResult, // تسليح الكمر العلوي فوق الفتحة
        val sillReinforcement: ReinforcementResult,       // تسليح العتبة السفلية
        val verticalReinforcementEachSide: ReinforcementResult, // تسليح رأسي على كل جانب
        val maxStressMpa: Double = 0.0,                   // مهمل: فحص الإجهاد حُذف (لا مصدر كودي)
        val status: Status,
        val warnings: List<String> = emptyList(),
        /** English twins of [warnings], index-parallel; every export prints these. */
        val warningsEn: List<String> = emptyList(),
        /** Parallel to [warnings] (same size) where the engine supplies it (ACI/SBC and ECP both do); empty where it does not, and a missing kind reads as NOT_ASSESSED. */
        val warningKinds: List<WarningKind> = emptyList(),
        val codeNotes: List<String> = emptyList(),
        val calculationSteps: List<String> = emptyList(),
        /** تفاصيل تصميم الكمرة العلوية والتسليح (تملؤها محركات ECP فقط حالياً). */
        val lintel: LintelDetail? = null
    ) {
        /**
         * Kind of warning i. The engine's own kind always wins. With none, a FAIL result reads as FAILURE (fail loud:
         * never understate a failed page) and any other status reads as NOT_ASSESSED (never a failure nobody claimed).
         */
        fun warningKindAt(i: Int): WarningKind =
            warningKinds.getOrNull(i) ?: if (status == Status.FAIL) WarningKind.FAILURE else WarningKind.NOT_ASSESSED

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
        val utilization: Double              // أكبر نسبة طلب/سعة (عزم، قص، فولاذ)
    )

    fun design(inputs: Inputs): Result
}