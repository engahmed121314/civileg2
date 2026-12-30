package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.exposure.EcpDurabilityRow
import com.civileg.app.domain.calculations.exposure.EcpExposureClass
import com.civileg.app.domain.calculations.exposure.Exposure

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
        val coverMm: Double = 25.0,
        /**
         * حالة إجهاد الحائط التي يختار بها جدول 6-14 صف النسبة الرأسية. الافتراضي [WallStressState.UNSTATED]:
         * تُؤخذ النسبة الحاكمة ويُسمّى الصف على اللوحة، وهو سلوك محافظ لا يترك الصفحة بلا نسبة.
         */
        val stressState: WallStressState = WallStressState.UNSTATED,
        /**
         * The exposure of the wall's surface. The printed cover table keys its minimum on it, so a null here is
         * not a mild exposure: the cover check refuses with that reason rather than reading the mildest row.
         *
         * ACI and SBC read this axis alone. ECP's cover table is keyed on the class of the tension surface instead,
         * which is [ecpExposureClass], and this field carries no class: it is not read on the ECP lane.
         */
        val exposure: Exposure? = null,
        /**
         * ECP only: the exposure class of the tension surface, Table 4-11 (1 to 4). It is the axis Table 4-13 keys
         * a wall's cover on.
         *
         * It is not a second question beside [exposure]: where Table 4-11 names the surface the engineer already
         * chose, the class is read from it (see EcpExposureClass.fromSurface), and this field is only needed where
         * that mapping has no honest answer - the two ground rows, which the print splits into class 1 and class 2.
         * null = not entered and not readable from the surface, and the cover check refuses with that reason.
         */
        val ecpExposureClass: EcpExposureClass? = null,
        /**
         * ECP only: the environment row from Tables 2-21 to 2-23 that clause 2-4-3-2-7 sends cover to. Both that
         * floor and Table 4-13 are minimums, so the larger governs. null = not entered, and the cover check refuses
         * rather than reading Table 4-13 alone on an element the durability tables exist to protect.
         */
        val ecpDurabilityRow: EcpDurabilityRow? = null
    )

    data class ReinforcementResult(
        val barDiameterMm: Double,
        val numberOfBars: Int,
        val spacingMm: Double,
        val areaProvidedMm2: Double,
        val areaRequiredMm2: Double,
        val isSafe: Boolean
    )

    /**
     * حالة إجهاد الحائط عند جدول 6-14 (ECP 203/2025، مطبوع 6-62). الجدول ثلاثة صفوف: قطاع معرض بأكمله
     * لإجهادات شد، قطاع معرض بأكمله لإجهادات ضغط، وقطاع معرض لعزوم انحناء (وجه الشد والمجموع لا يقل عن 0.40%).
     */
    enum class WallStressState { UNSTATED, WHOLLY_IN_TENSION, WHOLLY_IN_COMPRESSION, BENDING }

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
        /** The same steps in English, for the English-only PDF. Empty when the engine has no English side yet: the
         *  page then falls back to [calculationSteps] rather than printing nothing, and the glyph check names the
         *  characters that could not be printed. */
        val calculationStepsEn: List<String> = emptyList(),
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
        /** اسم صف جدول 6-14 المستخدم بالإنجليزية، يُطبع على اللوحة بجانب رقم الجدول. */
        val verticalRowEn: String = "",
        val horizontalMeshDiaMm: Double,     // لكل وجه، جدول 6-14
        val horizontalMeshSpacingMm: Double,
        /**
         * True when the face mesh above is a deep beam's side reinforcement, designed to the clause that asks for it
         * rather than to Table 6-14 alone: on each face, in both directions, at the clause's ratio and inside its
         * spacing cap. False on an ordinary lintel, where the mesh is the wall's.
         */
        val deepSideMesh: Boolean = false,
        /** That clause's ratio expressed as an area on one face, mm2/m, in each direction. 0 when it does not apply. */
        val sideMeshRequiredPerFaceMm2PerM: Double = 0.0,
        /** What the face mesh provides, mm2/m on the same basis: the smaller of the two directions. */
        val sideMeshProvidedPerFaceMm2PerM: Double = 0.0,
        /** The spacing cap the deep-beam clause sets, mm. 0 when it does not apply. */
        val sideMeshSpacingCapMm: Double = 0.0,
        val openingOffsetLeftMm: Double,     // بعد الفتحة عن الطرف الأيسر المستخدم فعلاً
        val coverMm: Double,
        val utilization: Double,             // أكبر نسبة طلب/سعة (عزم، قص، فولاذ)
        /**
         * The moment capacity the design moment is checked against: phi Mn on the ACI/SBC lane, Mu,max (Eq. 4-4) on
         * the ECP lane. NaN when the lane formed none. The status banner does not read it: that capacity comes from
         * the same chooser that sized the section, so Mu over it is a fit ratio, not a code-limit margin. The page
         * prints it as a row of its own instead.
         */
        val flexureCapacityKNm: Double = Double.NaN,
        /**
         * The section's shear ceiling in MPa, the limit the status banner measures the demand against: phi 0.83
         * sqrt(f'c) on a deep lintel (9.9.2.1), phi (Vc + 0.66 sqrt(f'c) b d) / (b d) on an ordinary one (22.5.1.2),
         * and qu,max = min(0.70 sqrt(fcu/gamma_c), 4.4) on ECP (Eq. 4-27). It is not the designed phi Vn: that
         * capacity is sized to the demand, so demand over it sits at 1.0 on any passing design and says nothing
         * about how close the section is to needing to be enlarged.
         */
        val shearCeilingMpa: Double = Double.NaN
    )

    fun design(inputs: Inputs): Result
}