package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.DesignCode
import kotlin.math.*

/**
 * تصميم القواعد المعدنية للمنشآت الحديدية
 * Design of Steel Base Plates for Steel Structures
 *
 * يغطي:
 * - القاعدة المركزية (Concentrically Loaded Base Plates)
 * - القواعد غير المركزية (Eccentric Base Plates)
 * - قواعد الجيب (Pocket Base Plates)
 *
 * المراجع:
 * - ECP 205 (الكود المصري للمنشآت المعدنية) - البنود الخاصة بالقواعد
 * - AISC 360-16 Chapter 14 (Base Plate Design)
 * - AISC Design Guide 1 (Base Plate and Anchor Rod Design, 2nd Ed.)
 *
 * @author Civileg Engineering Team
 */
class SteelBasePlateDesign {

    companion object {
        // ===================== معاملات المقاومة (Resistance Factors) =====================
        // φ factors per AISC 360-16 / ECP 205 LRFD
        private const val PHI_BEARING_CONCRETE = 0.65  // معامل المقاومة لضغط الخرسانة (AISC 360-16 §J8)
        private const val PHI_BENDING_PLATE = 0.90     // معامل المقاومة لانحناء اللوح (AISC 360-16 §F)
        private const val PHI_TENSION_BOLT = 0.75      // معامل المقاومة لشد البراغي (AISC 360-16 Table J3.2)

        // ===================== ECP 205 LRFD =====================
        // 8.11 a: φ = 0.6 for bearing on concrete
        private const val PHI_BEARING_CONCRETE_ECP = 0.60
        // 8.10.6: shear and tensile strength of anchor bolts and threaded tie rods made from round
        // steel bars is decreased by 15%
        private const val ECP_ROUND_BAR_STRENGTH_FACTOR = 0.85
        // 8.11 b-ii: √(A2/A1) ≤ 2, so A2/A1 is capped at 4
        private const val MAX_A2_OVER_A1 = 4.0

        // ===================== ثوابت التصميم (Design Constants) =====================
        private const val MIN_OVERHANG_C = 50.0       // أقل تبريز (mm) - الحد الأدنى
        private const val MAX_OVERHANG_C = 100.0      // أقصى تبريز (mm) - الحد الأقصى
        private const val DEFAULT_OVERHANG_C = 75.0   // التبريز الافتراضي (mm)
        private const val MIN_PLATE_THICKNESS = 12.0  // أقل سماكة للوحة القاعدة (mm)

        // ===================== ثوابت المونة (Grout Constants) =====================
        private const val MIN_GROUT_THICKNESS = 25.0   // أقل سماكة للمونة (mm)
        private const val MAX_GROUT_THICKNESS = 75.0   // أقصى سماكة للمونة (mm)
        private const val DEFAULT_GROUT_THICKNESS = 50.0 // سماكة المونة الافتراضية (mm)

        // ===================== ثوابت البراغي الارتكازية (Anchor Bolt Constants) =====================
        private const val MIN_EDGE_DISTANCE_BOLT = 40.0  // أقل مسافة حافة للبرغي (mm)
        private const val BOLT_SPACING_FACTOR = 3.0       // أقل مسافة بين البراغي (× db)
        // ECP 205 LRFD 8.5.2 Eq 8.2: φv = 0.60، والمعادلة 8.3 تعطي 0.50 Fub للدرجات 4.8 و5.8 و6.8 و10.9
        private const val PHI_ECP_BOLT_SHEAR = 0.60
        // ECP 205 LRFD 8.5.4 Eq 8.5: φt = 0.70، Rnt = 0.66 Fub × As (مساحة الخيط)
        private const val PHI_ECP_ANCHOR_TENSION = 0.70

        // ===================== درجات البراغي (Bolt Grades) =====================
        /**
         * خواص درجات البراغي حسب ISO 898-1 / ECP 205
         */
        enum class BoltGrade(
            val designation: String,
            val fu: Double,  // MPa - إجهاد الشد الأقصى
            val fy: Double   // MPa - إجهاد الخضوع
        ) {
            GRADE_4_6("4.6", 400.0, 240.0),
            GRADE_4_8("4.8", 400.0, 320.0),
            GRADE_5_6("5.6", 500.0, 300.0),
            GRADE_5_8("5.8", 500.0, 400.0),
            GRADE_6_8("6.8", 600.0, 480.0),
            GRADE_8_8("8.8", 800.0, 640.0),
            GRADE_10_9("10.9", 1000.0, 900.0);

            fun getGradeName(): String = designation
        }

        // ===================== أقطار البراغي القياسية (Standard Bolt Diameters) =====================
        val STANDARD_BOLT_DIAMETERS = listOf(
            12.0, 16.0, 20.0, 22.0, 24.0, 27.0, 30.0, 33.0, 36.0, 42.0, 48.0
        )

        // ===================== سماكات اللوح القياسية (Standard Plate Thicknesses) =====================
        val STANDARD_PLATE_THICKNESSES = listOf(
            12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0, 28.0, 30.0,
            32.0, 35.0, 38.0, 40.0, 45.0, 50.0, 55.0, 60.0, 65.0, 70.0, 75.0, 80.0, 90.0, 100.0
        )
    }

    // ===================== كيانات البيانات (Data Classes) =====================

    /**
     * نتيجة تصميم البراغي الارتكازية
     * Anchor Bolt Design Result
     */
    data class AnchorBoltResult(
        val numberOfBolts: Int,          // عدد البراغي
        val boltDiameter: Double,        // قطر البرغي (mm)
        val boltGrade: String,           // درجة البرغي ("4.6", "8.8", etc.)
        val tensionCapacity: Double,     // سعة الشد لكل برغي (kN)
        val requiredTension: Double,     // الشد المطلوب لكل برغي (kN)
        val shearCapacity: Double,       // سعة القص لكل برغي (kN)
        val requiredShear: Double,       // القص المطلوب لكل برغي (kN)
        val boltArea: Double,            // مساحة البرغي الاسمية Ab (mm²)
        val tensileStressArea: Double = 0.0, // مساحة الخيط As (mm²) — أساس ECP 205 LRFD 8.5.2 و8.5.4
        val isSafe: Boolean,             // هل التصميم آمن؟
        val leverArm: Double = 0.0       // C-73: ذراع العزم المفترض (mm) — تقدير 0.4×min(B,L)
    )

    /**
     * نتيجة تصميم المونة
     * Grout Design Result
     */
    data class GroutResult(
        val thickness: Double,           // سماكة المونة (mm)
        val requiredStrength: Double,    // مقاومة المونة المطلوبة (MPa)
        val providedStrength: Double,    // مقاومة المونة المتاحة (MPa)
        val isAdequate: Boolean          // هل المونة كافية؟
    )

    /**
     * نتيجة تصميم قاعدة الجيب
     * Pocket Base Plate Design Result
     */
    data class PocketResult(
        val pocketDepth: Double,         // عمق الجيب (mm)
        val pocketWidth: Double,         // عرض الجيب (mm)
        val pocketLength: Double,        // طول الجيب (mm)
        val boltDiameter: Double,        // قطر البرغي (mm)
        val concreteCover: Double,           // غطاء الخرسانة (mm)
        val isSafe: Boolean              // هل التصميم آمن؟
    )

    /**
     * نتيجة التصميم الشاملة للقاعدة المعدنية
     * Comprehensive Base Plate Design Result
     */
    data class BasePlateResult(
        val plateWidth: Double,           // عرض اللوح (mm) - B
        val plateLength: Double,          // طول اللوح (mm) - L
        val plateThickness: Double,       // سماكة اللوح (mm) - tp
        val maxBearingPressure: Double,   // أقصى ضغط تحمل (MPa)
        val concreteCapacity: Double,     // سعة الخرسانة (MPa)
        val bearingPhi: Double,           // φ المستخدم في التحمل على الخرسانة
        val a2OverA1: Double,             // نسبة A2/A1 المستخدمة في √(A2/A1)
        val anchorBolts: AnchorBoltResult, // نتيجة تصميم البراغي
        val grout: GroutResult,           // نتيجة تصميم المونة
        val isSafe: Boolean,              // هل التصميم آمن؟
        val utilizationRatio: Double,     // معامل الاستغلال
        val warnings: List<String>,       // تحذيرات التصميم
        val codeNotes: List<String>,      // ملاحظات الكود
        val refusal: String? = null       // سبب رفض التصميم (null = صُممت)
    )

    /**
     * نتيجة تصميم القاعدة غير المركزية
     * Eccentric Base Plate Design Result
     */
    data class EccentricBasePlateResult(
        val plateWidth: Double,           // عرض اللوح (mm) - B
        val plateLength: Double,          // طول اللوح (mm) - L
        val plateThickness: Double,       // سماكة اللوح (mm) - tp
        val maxBearingPressure: Double,   // أقصى ضغط تحمل (MPa)
        val minBearingPressure: Double,   // أقل ضغط تحمل (MPa) (قد يكون سالب = شد)
        val effectiveBearingLength: Double, // الطول الفعال للتحمل (mm)
        val concreteCapacity: Double,     // سعة الخرسانة (MPa)
        val bearingPhi: Double,           // φ المستخدم في التحمل على الخرسانة
        val a2OverA1: Double,             // نسبة A2/A1 المستخدمة في √(A2/A1)
        val anchorBolts: AnchorBoltResult, // نتيجة تصميم البراغي
        val grout: GroutResult,           // نتيجة تصميم المونة
        val isSafe: Boolean,              // هل التصميم آمن؟
        val tensionSide: Boolean,         // هل يوجد شد في أحد الجانبين؟
        val utilizationRatio: Double,     // معامل الاستغلال
        val warnings: List<String>,       // تحذيرات التصميم
        val codeNotes: List<String>       // ملاحظات الكود
    )

    /**
     * نتيجة تصميم قاعدة الجيب
     * Pocket Base Plate Result
     */
    data class PocketBasePlateResult(
        val plateWidth: Double,           // عرض اللوح (mm) - B
        val plateLength: Double,          // طول اللوح (mm) - L
        val plateThickness: Double,       // سماكة اللوح (mm) - tp
        val pocket: PocketResult,         // تفاصيل الجيب
        val anchorBolts: AnchorBoltResult, // نتيجة تصميم البراغي
        val grout: GroutResult,           // نتيجة تصميم المونة
        val isSafe: Boolean,              // هل التصميم آمن؟
        val utilizationRatio: Double,     // معامل الاستغلال
        val warnings: List<String>,       // تحذيرات التصميم
        val codeNotes: List<String>       // ملاحظات الكود
    )

    /**
     * مدخلات تصميم القاعدة المركزية
     * Concentric Base Plate Design Input
     */
    data class ConcentricInput(
        val Pu: Double,             // محصلة القوة المحورية (kN) - محصلة الأحمال
        val Mux: Double,            // العزم حول المحور X (kN.m)
        val Muy: Double,            // العزم حول المحور Y (kN.m)
        val Vu: Double,             // قوة القص (kN)
        val bf: Double,             // عرض شفة العمود (mm)
        val dc: Double,             // عمق العمود (mm)
        val Fy: Double,             // إجهاد الخضوع للصلب (MPa)
        val fpc: Double,            // مقاومة ضغط الخرسانة (MPa)
        val a2OverA1: Double = 2.0, // نسبة مساحة سطح الخرسانة المساندة إلى مساحة اللوح A2/A1 (تُحد ب 4)
        val groutStrength: Double = 0.0, // مقاومة المونة (MPa) - إذا صفر = تساوي الخرسانة
        val overhangC: Double = DEFAULT_OVERHANG_C, // التبريز (mm)
        val numAnchorBolts: Int = 4,       // عدد البراغي
        val boltGrade: BoltGrade = BoltGrade.GRADE_4_6, // درجة البراغي
        val boltDiameter: Double = 20.0,   // قطر البرغي (mm)
        val isHookedBolt: Boolean = true   // هل البرغي معقوف؟
    )

    /**
     * مدخلات تصميم القاعدة غير المركزية
     * Eccentric Base Plate Design Input
     */
    data class EccentricInput(
        val Pu: Double,             // القوة المحورية (kN) - موجبة للضغط
        val Mux: Double,            // العزم حول المحور X (kN.m)
        val Muy: Double,            // العزم حول المحور Y (kN.m)
        val Vu: Double,             // قوة القص (kN)
        val bf: Double,             // عرض شفة العمود (mm)
        val dc: Double,             // عمق العمود (mm)
        val Fy: Double,             // إجهاد الخضوع للصلب (MPa)
        val fpc: Double,            // مقاومة ضغط الخرسانة (MPa)
        val a2OverA1: Double = 2.0, // نسبة مساحة سطح الخرسانة المساندة إلى مساحة اللوح A2/A1 (تُحد ب 4)
        val groutStrength: Double = 0.0, // مقاومة المونة (MPa)
        val overhangC: Double = DEFAULT_OVERHANG_C, // التبريز (mm)
        val boltGrade: BoltGrade = BoltGrade.GRADE_4_6, // درجة البراغي
        val boltDiameter: Double = 24.0,   // قطر البرغي (mm)
        val isHookedBolt: Boolean = true   // هل البرغي معقوف؟
    )

    /**
     * مدخلات تصميم قاعدة الجيب
     * Pocket Base Plate Design Input
     */
    data class PocketInput(
        val Pu: Double,             // محصلة القوة المحورية (kN)
        val Mux: Double,            // العزم حول المحور X (kN.m)
        val Muy: Double,            // العزم حول المحور Y (kN.m)
        val Vu: Double,             // قوة القص (kN)
        val bf: Double,             // عرض شفة العمود (mm)
        val dc: Double,             // عمق العمود (mm)
        val Fy: Double,             // إجهاد الخضوع للصلب (MPa)
        val fpc: Double,            // مقاومة ضغط الخرسانة (MPa)
        val boltGrade: BoltGrade = BoltGrade.GRADE_4_6, // درجة البراغي
        val boltDiameter: Double = 20.0,   // قطر البرغي (mm)
        val concreteCover: Double = 50.0   // غطاء الخرسانة (mm)
    )

    // ============================================================================
    // ==================== 1. القاعدة المركزية (Concentric Base Plate) ===========
    // ============================================================================
    // المرجع: AISC 360-16 Chapter 14 / ECP 205
    // ============================================================================

    /**
     * تصميم القاعدة المركزية - الأحمال المركزة على العمود
     * Design of concentrically loaded base plates
     *
     * يتعامل مع:
     * - الأحمال المحورية فقط
     * - الأحمال المحورية مع عزوم صغيرة (انحراف مركزي صغير)
     *
     * المرجع: AISC 360-16 §14.1 / ECP 205 البند الخاص بالقواعد المركزية
     *
     * @param input مدخلات التصميم
     * @return نتيجة التصميم الشاملة
     */
    fun designConcentricBasePlate(input: ConcentricInput, code: DesignCode): BasePlateResult {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("Fy", input.Fy)
        InputGuard.positive("fpc", input.fpc)
        InputGuard.positive("bf", input.bf)
        InputGuard.positive("dc", input.dc)
        InputGuard.nonNegative("Pu", input.Pu)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        codeNotes.add(basePlateReferenceNote(code))
        codeNotes.add("التصميم حسب AISC 360-16 الفصل 14 و ECP 205")
        codeNotes.add("طريقة التصميم: LRFD (Load and Resistance Factor Design)")
        addBearingBasisNotes(codeNotes, code)
        codeNotes.add(String.format(
            "√(A2/A1) المستخدم = %.3f (A2/A1 = %.2f)",
            concentrationFactor(input.a2OverA1), input.a2OverA1.coerceIn(1.0, MAX_A2_OVER_A1)
        ))

        // ==================== 1.1 حساب الانحراف المركزي (Eccentricity) ====================
        // e = √(Mux² + Muy²) / Pu  - المعادلة (1)
        val Mu_resultant = sqrt(input.Mux.pow(2) + input.Muy.pow(2)) // kN.m
        val e_mm = if (input.Pu > 0.01) {
            (Mu_resultant * 1000.0) / input.Pu  // تحويل kN.m إلى kN.mm ثم قسمة على kN = mm
        } else {
            0.0
        }

        codeNotes.add(String.format(
            "الانحراف المركزي e = √(Mux² + Muy²)/Pu = %.1f mm",
            e_mm
        ))

        // ==================== 1.2 حساب المساحة المطلوبة للوح القاعدة ====================
        // A_req = Pu / (φ * f'c)  - المعادلة (2)
        // مع مراعاة معامل التركيز للخرسانة A2/A1
        val Pu_N = input.Pu * 1000.0 // تحويل kN إلى N
        val phiBearing = bearingPhi(code)
        val phi_fc = phiBearing * 0.85 * input.fpc // MPa - φ*0.85*f'c per AISC J8 / ECP 8.11

        // المساحة المطلوبة مع معامل تركيز مقدرة (A2/A1 ≈ 2)
        // √(A2/A1) ≤ 2 per AISC 360-16 §J8 / ECP 205 LRFD 8.11 b-ii,
        // φPp = φ*0.85*f'c*A1*√(A2/A1) ≤ φ*1.7*f'c*A1
        val concentration = concentrationFactor(input.a2OverA1)
        val A_req = Pu_N / (phi_fc * concentration) // mm²

        codeNotes.add(String.format(
            "المساحة المطلوبة A_req = Pu/(φ·f'c·√(A2/A1)) = %.0f mm²",
            A_req
        ))

        // ==================== 1.3 حساب أبعاد اللوح (B و L) ====================
        // الحد الأدنى: B ≥ bf + 2c , L ≥ dc + 2c  - AISC 360-16 §14.1
        val c = input.overhangC.coerceIn(MIN_OVERHANG_C, MAX_OVERHANG_C)

        // B: عرض اللوح (عمودي على الشفة) - AISC 360-16 Eq. 14.1
        var B = input.bf + 2 * c
        var L = input.dc + 2 * c

        // التأكد من أن المساحة كافية
        var A_provided = B * L
        if (A_provided < A_req) {
            // زيادة الأبعاد بشكل متناسب لتغطية المساحة المطلوبة
            val scaleFactor = sqrt(A_req / A_provided)
            B *= scaleFactor
            L *= scaleFactor
            // تقريب للأعلى لأقرب 5 مم
            B = ceil(B / 5.0) * 5.0
            L = ceil(L / 5.0) * 5.0
        }

        // التأكد من أن B ≥ bf + 2*c و L ≥ dc + 2*c بعد التعديل
        B = max(B, input.bf + 2 * c)
        L = max(L, input.dc + 2 * c)

        A_provided = B * L

        codeNotes.add(String.format(
            "أبعاد اللوح: B = %.0f mm, L = %.0f mm, المساحة = %.0f mm²",
            B, L, A_provided
        ))

        // ==================== 1.4 الانحراف المركزي: نطاق هذه الصفحة ====================
        // AISC DG1 §3.4: توزيع الضغط الخطي (1 + 6e/B) صالح حتى e = B/6 فقط.
        // بعد ذلك يصبح جزء من اللوح غير ملامس ولا يوجد في هذه الصفحة نموذج له، فتُرفض الحالة
        // بدل طباعة ضغط تحمل لا تصفه المعادلة. تبويب «غير مركزية (Eccentric)» يصمم هذه الحالة.
        if (e_mm > B / 6.0) {
            return refusedConcentric(input, B, L, e_mm, phiBearing, codeNotes, warnings)
        }

        // ==================== 1.5 حساب ضغط التحمل الفعلي ====================
        // f_pu = Pu / (B × L) × (1 + 6e/B)
        val f_pu_uniform = Pu_N / (B * L) // MPa - ضغط التحمل المنتظم
        val maxBearingPressure = f_pu_uniform * (1.0 + 6.0 * e_mm / B)

        // ==================== 1.6 فحص ضغط التحمل على الخرسانة ====================
        // φ*0.85*f'c*√(A2/A1) ≤ φ*1.7*f'c  - AISC 360-16 §J8 / ECP 205 LRFD 8.11 b-ii
        val concreteCapacity = phi_fc * concentration
        val bearingRatio = maxBearingPressure / concreteCapacity

        if (bearingRatio > 1.0) {
            warnings.add(String.format(
                "ضغط التحمل (%.2f MPa) يتجاوز سعة الخرسانة (%.2f MPa) - يجب زيادة أبعاد القاعدة",
                maxBearingPressure, concreteCapacity
            ))
        }

        // ==================== 1.7 حساب سماكة اللوح (Plate Thickness) ====================
        // المرجع: AISC 360-16 §14.1 / AISC Design Guide 1

        // حساب أطوال الكابولي - AISC 360-16 Eq. 14.3, 14.4
        // m = (B - 0.8*bf) / 2  - مسافة تبريز من الشفة
        val m = (B - 0.8 * input.bf) / 2.0
        // n = (L - 0.95*dc) / 2  - مسافة تبريز من العمق
        val n = (L - 0.95 * input.dc) / 2.0

        // λ = max(√(2m²), √(2n²), √(m² + n²))  - AISC 360-16 Eq. 14.5
        val lambda_m = sqrt(2.0 * m.pow(2))
        val lambda_n = sqrt(2.0 * n.pow(2))
        val lambda_mn = sqrt(m.pow(2) + n.pow(2))
        val lambda = maxOf(lambda_m, lambda_n, lambda_mn)

        codeNotes.add(String.format(
            "أطوال الكابولي: m = %.1f mm, n = %.1f mm, λ = %.1f mm",
            m, n, lambda
        ))

        // حساب سماكة اللوح المطلوبة - AISC 360-16 Eq. 14.6 + DG1 Eq 3.3.7
        // tp = sqrt(2*Pu_n / (φ*Fy*B*L)) * lambda  حيث lambda = max(m,n,λn)
        // الصيغة الصحيحة: tp = sqrt(2*Pu * lambda² / (φ*Fy*B*L))
        val tp_required = sqrt(2.0 * Pu_N * lambda * lambda / (PHI_BENDING_PLATE * input.Fy * B * L))

        // حساب السماكة الأدنى البديلة - المعادلة المحافظة داخل الجذر
        // tp_min = sqrt(2 * Pu * m² / (φ*Fy*B*L))
        val tp_min_from_m = sqrt(2.0 * Pu_N * m.pow(2) / (PHI_BENDING_PLATE * input.Fy * B * L))

        // السماكة المطلوبة هي الأكبر
        val tp_calc = max(tp_required, tp_min_from_m)

        // تقريب لأقرب سماكة قياسية
        val tp = selectStandardThickness(tp_calc)

        if (tp < MIN_PLATE_THICKNESS) {
            warnings.add(String.format(
                "السماكة المحسوبة (%.1f mm) أقل من الحد الأدنى (%.0f mm) - تم استخدام الحد الأدنى",
                tp_calc, MIN_PLATE_THICKNESS
            ))
        }

        codeNotes.add(String.format(
            "سماكة اللوح المحسوبة = %.1f mm → السماكة القياسية = %.0f mm",
            tp_calc, tp
        ))

        // ==================== 1.8 تصميم البراغي الارتكازية ====================
        val anchorBolts = designAnchorBolts(
            Pu = input.Pu,
            Mux = input.Mux,
            Muy = input.Muy,
            Vu = input.Vu,
            B = B,
            L = L,
            bf = input.bf,
            dc = input.dc,
            boltGrade = input.boltGrade,
            boltDiameter = input.boltDiameter,
            numBolts = input.numAnchorBolts,
            isHookedBolt = input.isHookedBolt,
            code = code
        )

        // ==================== 1.9 تصميم المونة ====================
        val grout = designGrout(
            fpc = input.fpc,
            groutStrength = input.groutStrength,
            thickness = DEFAULT_GROUT_THICKNESS
        )

        // ==================== 1.10 حساب معامل الاستغلال ====================
        // معامل الاستغلال = أقصى (نسبة ضغط التحمل، نسبة سماكة اللوح)
        val bearingUtilization = maxBearingPressure / concreteCapacity
        val thicknessUtilization = tp_calc / tp // tp هو السماكة القياسية ≥ tp_calc
        val boltUtilization = if (anchorBolts.tensionCapacity > 0) {
            anchorBolts.requiredTension / anchorBolts.tensionCapacity
        } else 0.0

        val utilizationRatio = maxOf(bearingUtilization, thicknessUtilization, boltUtilization)

        // ==================== 1.11 التحقق النهائي من الأمان ====================
        val isSafe = bearingUtilization <= 1.0 && thicknessUtilization <= 1.0 && anchorBolts.isSafe

        return BasePlateResult(
            plateWidth = B,
            plateLength = L,
            plateThickness = tp,
            maxBearingPressure = maxBearingPressure,
            concreteCapacity = concreteCapacity,
            bearingPhi = phiBearing,
            a2OverA1 = input.a2OverA1.coerceIn(1.0, MAX_A2_OVER_A1),
            anchorBolts = anchorBolts,
            grout = grout,
            isSafe = isSafe,
            utilizationRatio = utilizationRatio,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    /**
     * قاعدة مركزية خارج نطاق هذه الصفحة (e > B/6): تُرفض ولا تُطبع لها أرقام.
     * الأبعاد B و L هي ما ينتج عن التحميل المحوري فقط، والباقي أصفار لأن التصميم لم يُنجز.
     */
    private fun refusedConcentric(
        input: ConcentricInput,
        B: Double,
        L: Double,
        e: Double,
        phiBearing: Double,
        codeNotes: List<String>,
        warnings: List<String>
    ): BasePlateResult = BasePlateResult(
        plateWidth = B,
        plateLength = L,
        plateThickness = 0.0,
        maxBearingPressure = 0.0,
        concreteCapacity = 0.0,
        bearingPhi = phiBearing,
        a2OverA1 = input.a2OverA1.coerceIn(1.0, MAX_A2_OVER_A1),
        anchorBolts = AnchorBoltResult(
            numberOfBolts = 0,
            boltDiameter = 0.0,
            boltGrade = "",
            tensionCapacity = 0.0,
            requiredTension = 0.0,
            shearCapacity = 0.0,
            requiredShear = 0.0,
            boltArea = 0.0,
            isSafe = false
        ),
        grout = GroutResult(
            thickness = 0.0,
            requiredStrength = 0.0,
            providedStrength = 0.0,
            isAdequate = false
        ),
        isSafe = false,
        utilizationRatio = 0.0,
        warnings = warnings,
        codeNotes = codeNotes,
        refusal = String.format(
            "الانحراف المركزي e = %.1f mm أكبر من B/6 = %.1f mm: هذه الصفحة تصمم القاعدة المركزية فقط، ولا تصف معادلة الضغط الخطي حالة يخرج فيها جزء من اللوح عن التلامس. استخدم تبويب «غير مركزية (Eccentric)».",
            e, B / 6.0
        )
    )

    // ============================================================================
    // ========== 2. القاعدة غير المركزية (Eccentric Base Plate) =================
    // ============================================================================
    // المرجع: AISC 360-16 Chapter 14 / ECP 205 / AISC Design Guide 1
    // ============================================================================

    /**
     * تصميم القاعدة غير المركزية - أحمال محورية مع عزوم كبيرة
     * Design of eccentrically loaded base plates
     *
     * حالات التصميم:
     * - ضغط كامل (Full Compression): لا يوجد شد في البراغي
     * - ضغط جزئي (Partial Compression): ضغط على جزء فقط + شد في البراغي
     * - رفع (Uplift): القوة المحورية صفر أو سحب
     *
     * المرجع: AISC 360-16 §14.3 / ECP 205 / AISC Design Guide 1 Sec. 3.3
     *
     * @param input مدخلات التصميم
     * @return نتيجة التصميم
     */
    fun designEccentricBasePlate(input: EccentricInput, code: DesignCode): EccentricBasePlateResult {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("Fy", input.Fy)
        InputGuard.positive("fpc", input.fpc)
        InputGuard.positive("bf", input.bf)
        InputGuard.positive("dc", input.dc)
        InputGuard.nonNegative("Pu", input.Pu)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        codeNotes.add(basePlateReferenceNote(code))
        codeNotes.add("التصميم حسب AISC 360-16 الفصل 14 و ECP 205 - قاعدة غير مركزية")
        codeNotes.add("طريقة التصميم: LRFD")
        addBearingBasisNotes(codeNotes, code)
        codeNotes.add(String.format(
            "√(A2/A1) المستخدم = %.3f (A2/A1 = %.2f)",
            concentrationFactor(input.a2OverA1), input.a2OverA1.coerceIn(1.0, MAX_A2_OVER_A1)
        ))

        // ==================== 2.1 تحويل الوحدات ====================
        val Pu_N = input.Pu * 1000.0 // kN → N
        val Mx_Nmm = input.Mux * 1e6  // kN.m → N.mm
        val My_Nmm = input.Muy * 1e6  // kN.m → N.mm
        val Mu_Nmm = sqrt(Mx_Nmm.pow(2) + My_Nmm.pow(2)) // العزم المحصلة

        // ==================== 2.2 تحديد عدد البراغي حسب حجم العزوم ====================
        // 4 براغي للعزوم الصغيرة، 6 أو 8 للعزوم الكبيرة
        val e_total = if (input.Pu > 0.01) Mu_Nmm / Pu_N else 0.0
        val numBolts = when {
            e_total > 200.0 -> 8  // عزوم كبيرة جداً
            e_total > 100.0 -> 6  // عزوم متوسطة
            else -> 4             // عزوم صغيرة
        }

        codeNotes.add(String.format(
            "الانحراف المركزي الكلي e = %.1f mm → عدد البراغي = %d",
            e_total, numBolts
        ))

        // ==================== 2.3 حساب الأبعاد الأولية ====================
        // أبعاد أكبر للتعامل مع العزوم
        val c = input.overhangC.coerceIn(MIN_OVERHANG_C, MAX_OVERHANG_C)
        var B = input.bf + 2 * c
        var L = input.dc + 2 * c

        // للقواعد غير المركزية، نزيد الأبعاد بنسبة تتناسب مع العزم
        if (input.Pu > 0.01) {
            val eccentricityFactor = 1.0 + (e_total / (max(B, L) / 6.0)).coerceAtMost(1.0)
            B *= sqrt(eccentricityFactor)
            L *= sqrt(eccentricityFactor)
        }

        // تقريب
        B = ceil(B / 5.0) * 5.0
        L = ceil(L / 5.0) * 5.0

        // التأكد من الحد الأدنى
        B = max(B, input.bf + 2 * MIN_OVERHANG_C)
        L = max(L, input.dc + 2 * MIN_OVERHANG_C)

        codeNotes.add(String.format(
            "أبعاد اللوح المبدئية: B = %.0f mm, L = %.0f mm",
            B, L
        ))

        // ==================== 2.4 حساب ضغط التحمل مع العزوم ====================
        // تحديد اتجاه العزم الرئيسي (نستخدم المحور الأطول)
        // f_max = P/(BL) + M×y/I = P/(BL) × (1 + 6e/L)
        // f_min = P/(BL) × (1 - 6e/L)

        val f_uniform = if (B * L > 0) Pu_N / (B * L) else 0.0 // MPa

        // حساب الانحراف حول المحورين
        val ex = if (input.Pu > 0.01) Mx_Nmm / Pu_N else 0.0
        val ey = if (input.Pu > 0.01) My_Nmm / Pu_N else 0.0

        // نستخدم المحور الأكثر حرجاً
        val e_critical = maxOf(
            if (L > 0) ex / L else 0.0,
            if (B > 0) ey / B else 0.0
        )

        val maxBearingPressure = f_uniform * (1.0 + 6.0 * e_critical)
        val minBearingPressure = f_uniform * (1.0 - 6.0 * e_critical)

        val tensionSide = minBearingPressure < 0

        codeNotes.add(String.format(
            "ضغط التحمل: أقصى = %.2f MPa، أدنى = %.2f MPa%s",
            maxBearingPressure, minBearingPressure,
            if (tensionSide) " (يوجد شد - يحتاج براغي)" else " (ضغط كامل)"
        ))

        // ==================== 2.5 حساب الطول الفعال للتحمل ====================
        // إذا كان يوجد شد (tension side)، نحسب الطول الفعال للضغط
        val effectiveBearingLength = if (tensionSide && L > 0) {
            // للعزوم الكبيرة: ضغط على جزء فقط
            // y = L/2 - e, طول الضغط = 3y
            val y = L / 2.0 - ex
            if (y > 0 && y < L / 2.0) {
                3.0 * y
            } else {
                L // ضغط كامل
            }
        } else {
            L // ضغط كامل على كل المساحة
        }

        // ==================== 2.6 فحص ضغط التحمل ====================
        val phiBearing = bearingPhi(code)
        val phi_fc = phiBearing * 0.85 * input.fpc // MPa - φ*0.85*f'c (ECP 205 LRFD 8.11 / AISC 360 J8)
        val concentration = concentrationFactor(input.a2OverA1)
        val concreteCapacity = phi_fc * concentration

        if (maxBearingPressure > concreteCapacity) {
            warnings.add(String.format(
                "ضغط التحمل (%.2f MPa) يتجاوز سعة الخرسانة (%.2f MPa)",
                maxBearingPressure, concreteCapacity
            ))

            // محاولة زيادة الأبعاد
            val scaleFactor = sqrt(maxBearingPressure / concreteCapacity)
            B = ceil(B * scaleFactor / 5.0) * 5.0
            L = ceil(L * scaleFactor / 5.0) * 5.0
            codeNotes.add(String.format(
                "تم زيادة الأبعاد إلى: B = %.0f mm, L = %.0f mm",
                B, L
            ))
        }

        // ==================== 2.7 حساب سماكة اللوح ====================
        // للقواعد غير المركزية: استخدام طريقة الكابولي
        // AISC Design Guide 1, Section 3.4
        val m = (B - 0.8 * input.bf) / 2.0
        val n = (L - 0.95 * input.dc) / 2.0
        val lambda_m = sqrt(2.0 * m.pow(2))
        val lambda_n = sqrt(2.0 * n.pow(2))
        val lambda_mn = sqrt(m.pow(2) + n.pow(2))
        val lambda = maxOf(lambda_m, lambda_n, lambda_mn)

        // معامل زيادة للعزوم
        val momentFactor = if (tensionSide) 1.5 else 1.2

        // tp = λ × √(2 × Pu × momentFactor / (0.9 × Fy × B × L))
        val tp_required = lambda * sqrt(
            2.0 * Pu_N * momentFactor / (PHI_BENDING_PLATE * input.Fy * B * L)
        )
        val tp = selectStandardThickness(tp_required)

        codeNotes.add(String.format(
            "سماكة اللوح: المحسوبة = %.1f mm → القياسية = %.0f mm (معامل عزوم = %.1f)",
            tp_required, tp, momentFactor
        ))

        // ==================== 2.8 تصميم البراغي ====================
        val anchorBolts = designAnchorBolts(
            Pu = input.Pu,
            Mux = input.Mux,
            Muy = input.Muy,
            Vu = input.Vu,
            B = B,
            L = L,
            bf = input.bf,
            dc = input.dc,
            boltGrade = input.boltGrade,
            boltDiameter = input.boltDiameter,
            numBolts = numBolts,
            isHookedBolt = true,
            code = code
        )

        // ==================== 2.9 تصميم المونة ====================
        val grout = designGrout(
            fpc = input.fpc,
            groutStrength = input.groutStrength,
            thickness = DEFAULT_GROUT_THICKNESS
        )

        // ==================== 2.10 حساب معامل الاستغلال ====================
        val bearingUtil = maxBearingPressure / concreteCapacity
        val thickUtil = tp_required / tp
        val boltUtil = if (anchorBolts.tensionCapacity > 0) {
            anchorBolts.requiredTension / anchorBolts.tensionCapacity
        } else 0.0

        val utilizationRatio = maxOf(bearingUtil, thickUtil, boltUtil)
        val isSafe = bearingUtil <= 1.0 && thickUtil <= 1.0 && anchorBolts.isSafe

        if (tensionSide && !anchorBolts.isSafe) {
            warnings.add("يوجد شد في أحد الجانبين - البراغي المختارة غير كافية!")
        }

        return EccentricBasePlateResult(
            plateWidth = B,
            plateLength = L,
            plateThickness = tp,
            maxBearingPressure = maxBearingPressure,
            minBearingPressure = minBearingPressure,
            effectiveBearingLength = effectiveBearingLength,
            concreteCapacity = concreteCapacity,
            bearingPhi = phiBearing,
            a2OverA1 = input.a2OverA1.coerceIn(1.0, MAX_A2_OVER_A1),
            anchorBolts = anchorBolts,
            grout = grout,
            isSafe = isSafe,
            tensionSide = tensionSide,
            utilizationRatio = utilizationRatio,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    // ============================================================================
    // =========== 3. قاعدة الجيب (Pocket Base Plate) ============================
    // ============================================================================
    // المرجع: AISC 360-16 / PCI Design Handbook / ECP 205
    // ============================================================================

    /**
     * تصميم قاعدة الجيب للوصلات المسبقة الصب
     * Design of pocket base plates for precast connections
     *
     * يُستخدم في وصلات الأعمدة المسبقة الصب مع القواعد المصبوبة في الموقع
     *
     * المرجع: PCI Design Handbook / ECP 205 / ACI 318 Chapter 17
     *
     * @param input مدخلات التصميم
     * @return نتيجة التصميم
     */
    fun designPocketBasePlate(input: PocketInput, code: DesignCode): PocketBasePlateResult {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("Fy", input.Fy)
        InputGuard.positive("fpc", input.fpc)
        InputGuard.positive("dc", input.dc)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        codeNotes.add(basePlateReferenceNote(code))
        codeNotes.add("التصميم حسب ECP 205 و PCI Design Handbook - قاعدة جيب")
        codeNotes.add("يُستخدم في وصلات الأعمدة المسبقة الصب")
        addAnchorBasisNotes(codeNotes, code)
        addScopeNote(codeNotes)

        // ==================== 3.1 حساب أبعاد اللوح ====================
        val c = DEFAULT_OVERHANG_C
        val B = input.bf + 2 * c
        val L = input.dc + 2 * c

        codeNotes.add(String.format(
            "أبعاد اللوح: B = %.0f mm, L = %.0f mm",
            B, L
        ))

        // ==================== 3.2 حساب سماكة اللوح ====================
        val Pu_N = input.Pu * 1000.0
        val m = (B - 0.8 * input.bf) / 2.0
        val n = (L - 0.95 * input.dc) / 2.0
        val lambda = maxOf(sqrt(2.0 * m.pow(2)), sqrt(2.0 * n.pow(2)), sqrt(m.pow(2) + n.pow(2)))

        val tp_required = lambda * sqrt(2.0 * Pu_N / (PHI_BENDING_PLATE * input.Fy * B * L))
        val tp = selectStandardThickness(tp_required)

        // ==================== 3.3 تصميم الجيب (Pocket Design) ====================
        // المرجع: PCI Design Handbook / ACI 318 Chapter 17
        // عمق الجيب: 1.5 × قطر البرغي + 50 mm
        val pocketDepth = 1.5 * input.boltDiameter + 50.0

        // عرض الجيب: قطر البرغي + 75 mm لكل جانب
        val pocketWidth = input.boltDiameter + 2 * 75.0

        // طول الجيب يعتمد على عدد البراغي وتباعدها
        val boltSpacing = input.boltDiameter * BOLT_SPACING_FACTOR
        val pocketLength = if (boltSpacing > 0) {
            input.boltDiameter + 2 * 75.0 + (4 - 1) * boltSpacing
        } else {
            pocketWidth
        }

        val pocket = PocketResult(
            pocketDepth = pocketDepth,
            pocketWidth = pocketWidth,
            pocketLength = pocketLength,
            boltDiameter = input.boltDiameter,
            concreteCover = input.concreteCover,
            isSafe = pocketDepth >= 1.5 * input.boltDiameter
        )

        codeNotes.add(String.format(
            "أبعاد الجيب: عمق = %.0f mm, عرض = %.0f mm, طول = %.0f mm",
            pocketDepth, pocketWidth, pocketLength
        ))
        codeNotes.add(String.format(
            "عمق الجيب = 1.5×db + 50 = 1.5×%.0f + 50 = %.0f mm",
            input.boltDiameter, pocketDepth
        ))

        // ==================== 3.4 تصميم البراغي ====================
        val anchorBolts = designAnchorBolts(
            Pu = input.Pu,
            Mux = input.Mux,
            Muy = input.Muy,
            Vu = input.Vu,
            B = B,
            L = L,
            bf = input.bf,
            dc = input.dc,
            boltGrade = input.boltGrade,
            boltDiameter = input.boltDiameter,
            numBolts = 4,
            isHookedBolt = true,
            code = code
        )

        // ==================== 3.5 تصميم المونة ====================
        val grout = designGrout(
            fpc = input.fpc,
            groutStrength = 0.0,
            thickness = MIN_GROUT_THICKNESS
        )

        // ==================== 3.6 حساب معامل الاستغلال ====================
        val boltUtil = if (anchorBolts.tensionCapacity > 0) {
            anchorBolts.requiredTension / anchorBolts.tensionCapacity
        } else 0.0
        val utilizationRatio = maxOf(tp_required / tp, boltUtil)
        val isSafe = utilizationRatio <= 1.0 && anchorBolts.isSafe && pocket.isSafe

        return PocketBasePlateResult(
            plateWidth = B,
            plateLength = L,
            plateThickness = tp,
            pocket = pocket,
            anchorBolts = anchorBolts,
            grout = grout,
            isSafe = isSafe,
            utilizationRatio = utilizationRatio,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    // ============================================================================
    // =========== 4. تصميم البراغي الارتكازية (Anchor Bolt Design) ===============
    // ============================================================================
    // المرجع: AISC 360-16 Table 14-2 / ECP 205 / ACI 318 Chapter 17
    // ============================================================================

    /**
     * تصميم البراغي الارتكازية
     * Design of anchor bolts for base plates
     *
     * @param Pu القوة المحورية (kN)
     * @param Mux العزم حول X (kN.m)
     * @param Muy العزم حول Y (kN.m)
     * @param Vu قوة القص (kN)
     * @param B عرض اللوح (mm)
     * @param L طول اللوح (mm)
     * @param bf عرض شفة العمود (mm)
     * @param dc عمق العمود (mm)
     * @param boltGrade درجة البرغي
     * @param boltDiameter قطر البرغي (mm)
     * @param numBolts عدد البراغي
     * @param isHookedBolt هل البرغي معقوف
     * @return نتيجة تصميم البراغي
     */
    private fun designAnchorBolts(
        Pu: Double,
        Mux: Double,
        Muy: Double,
        Vu: Double,
        B: Double,
        L: Double,
        bf: Double,
        dc: Double,
        boltGrade: BoltGrade,
        boltDiameter: Double,
        numBolts: Int,
        isHookedBolt: Boolean,
        code: DesignCode
    ): AnchorBoltResult {
        // ==================== 4.1 حساب مساحة البرغي ====================
        // Ab = π × db² / 4  (مساحة الاسمية)
        val Ab = PI * boltDiameter.pow(2) / 4.0 // mm²
        // مساحة الخيط As — ECP 205 LRFD 8.5.2 و8.5.4 تحسبان على As لا على Ab
        val As = calculateTensileStressArea(boltDiameter)

        // ==================== 4.2 حساب سعة الشد ====================
        // ECP 205 LRFD 8.5.4 Eq 8.5: φt (0.66 Fub) As، φt = 0.70؛ و8.10.6 يخفضها 15% لبراغي الارتكاز من أسياخ مستديرة.
        // ACI/SBC: AISC 360-16 J9 → Table J3.2 (threaded parts) وJ3.6: φ 0.75 × 0.75 Fu × Ab.
        val tensionCapacity = calculateBoltTensionCapacity(boltDiameter, boltGrade.fu, code, boltGrade.designation)

        // ==================== 4.3 حساب سعة القص ====================
        // ECP 205 LRFD 8.5.2 Eq 8.2: φv (0.6 Fub) As، φv = 0.60، وEq 8.3 (0.5 Fub) للدرجات 4.8/5.8/6.8/10.9؛
        // و8.10.6 يخفضها 15%. ACI/SBC: Table J3.2 (threads not excluded) وJ3.6: φ 0.75 × 0.45 Fu × Ab.
        val shearCapacity = calculateBoltShearCapacity(boltDiameter, boltGrade.fu, code, boltGrade.designation)

        // ==================== 4.4 حساب القوى المؤثرة على كل برغي ====================
        // الشد في البراغي ناتج عن العزوم
        // T_per_bolt = (M - P × L/2) / (n_bolt_tension × arm)
        // حيث arm = المسافة من مركز الضغط إلى مركز البرغي

        val Mu_total = sqrt(Mux.pow(2) + Muy.pow(2)) * 1000.0 // kN.mm

        // الذراع المؤثر (من مركز الضغط إلى مركز مجموعة البراغي المعرضة للشد)
        // للمربع الرباعي: arm ≈ 0.4 × L (تقريباً)
        // C-73: no anchor-layout input exists, so the lever arm keeps the 0.4 estimate
        // (compression-zone centroid to tension anchor line); disclosed in codeNotes.
        val arm = 0.4 * min(B, L)

        // عدد البراغي في جهة الشد (نصف العدد تقريباً)
        val numTensionBolts = max(numBolts / 2, 1)

        // الشد المطلوب لكل برغي (kN)
        val tensionFromMoment = if (arm > 0) {
            Mu_total / (numTensionBolts * arm)
        } else 0.0

        // الشد المطلوب لكل برغي (يُضاف تأثير الضغط المحوري)
        // إذا كان Pu موجب (ضغط)، يقلل الشد في البراغي
        // إذا كان Pu سالب (سحب)، يزيد الشد
        val axialTension = max(0.0, -Pu / numBolts) // فقط إذا كان هناك سحب
        val requiredTension = tensionFromMoment + axialTension // kN

        // ==================== 4.5 حساب القص المطلوب لكل برغي ====================
        val requiredShear = Vu / numBolts // kN (توزيع متساوٍ)

        // ==================== 4.6 فحص التفاعل بين الشد والقص ====================
        // AISC 360-16 Eq. J3-3a:
        // (Tu / φTn) + (Vu / φVn) ≤ 1.0
        val interactionRatio = if (tensionCapacity > 0 && shearCapacity > 0) {
            (requiredTension / tensionCapacity) + (requiredShear / shearCapacity)
        } else 0.0

        // ==================== 4.7 المسافات وطول التثبيت: محذوفة ====================
        // كانت تُطبع كأنها نتائج: المسافة بين البراغي max(3db,40) والمسافة من الحافة max(1.5db,40)
        // وطول التثبيت 12db/8db. لا واحدة منها في ECP 205 ولا في AISC 360، ولا فحص يستخدمها،
        // والصفحة لا تستقبل تخطيط براغي (مواضع) فيمكن فحصها. القيم الحقيقية المرتبطة بالفحص:
        // ECP 205 LRFD 8.5.3 b: e1 ≥ 1.5d والمسافة بين المراكز ≥ 3d لمعاملات α في جدول 8.2.
        // طول التثبيت يتبع تصميم الأساس الخرساني (SBC 304 الفصل 17)، وهو خارج نطاق هذه الصفحة.

        // ==================== 4.8 التحقق النهائي ====================
        val isSafe = interactionRatio <= 1.0 && requiredTension <= tensionCapacity

        return AnchorBoltResult(
            numberOfBolts = numBolts,
            boltDiameter = boltDiameter,
            boltGrade = boltGrade.getGradeName(),
            tensionCapacity = tensionCapacity,
            requiredTension = requiredTension,
            shearCapacity = shearCapacity,
            requiredShear = requiredShear,
            boltArea = Ab,
            tensileStressArea = As,
            isSafe = isSafe,
            leverArm = arm
        )
    }

    // ============================================================================
    // =========== 5. تصميم المونة (Grout Design) =================================
    // ============================================================================
    // المرجع: AISC Design Guide 1 / ACI 318 / ECP 205
    // ============================================================================

    /**
     * تصميم طبقة المونة تحت القاعدة المعدنية
     * Design of grout layer under the base plate
     *
     * @param fpc مقاومة ضغط الخرسانة (MPa)
     * @param groutStrength مقاومة المونة (MPa) - إذا صفر = تساوي الخرسانة
     * @param thickness سماكة المونة (mm)
     * @return نتيجة تصميم المونة
     */
    private fun designGrout(
        fpc: Double,
        groutStrength: Double,
        thickness: Double
    ): GroutResult {
        // مقاومة المونة يجب أن تكون ≥ مقاومة الخرسانة
        // ACI 351.3R / AISC Design Guide 1
        val requiredStrength = fpc
        val providedStrength = if (groutStrength > 0) groutStrength else fpc
        val isAdequate = providedStrength >= requiredStrength

        // التأكد من أن السماكة ضمن الحدود المسموحة
        val finalThickness = thickness.coerceIn(MIN_GROUT_THICKNESS, MAX_GROUT_THICKNESS)

        return GroutResult(
            thickness = finalThickness,
            requiredStrength = requiredStrength,
            providedStrength = providedStrength,
            isAdequate = isAdequate
        )
    }

    // ============================================================================
    // =========== 6. دوال مساعدة (Utility Functions) ============================
    // ============================================================================

    /**
     * اختيار أقرب سماكة قياسية أعلى من أو تساوي السماكة المحسوبة
     * Select the nearest standard plate thickness ≥ required thickness
     *
     * @param required السماكة المحسوبة (mm)
     * @return السماكة القياسية (mm)
     */
    private fun selectStandardThickness(required: Double): Double {
        return STANDARD_PLATE_THICKNESSES.firstOrNull { it >= required }
            ?: STANDARD_PLATE_THICKNESSES.last()
    }

    /**
     * اختيار أقرب قطر قياسي للبرغي أعلى من أو يساوي القطر المطلوب
     * Select the nearest standard bolt diameter ≥ required diameter
     *
     * @param required القطر المطلوب (mm)
     * @return القطر القياسي (mm)
     */
    fun selectStandardBoltDiameter(required: Double): Double {
        return STANDARD_BOLT_DIAMETERS.firstOrNull { it >= required }
            ?: STANDARD_BOLT_DIAMETERS.last()
    }

    /**
     * حساب مساحة البرغي الاسمية
     * Calculate nominal bolt area
     *
     * @param diameter قطر البرغي (mm)
     * @return المساحة (mm²)
     */
    fun calculateBoltArea(diameter: Double): Double {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.positive("diameter", diameter)
        return PI * diameter.pow(2) / 4.0
    }

    /**
     * مساحة مقطع الخيط As (Tensile stress area)
     *
     * ECP 205 LRFD 8.5.2 و8.5.4: المقاومة تُحسب على As لا على المساحة الاسمية Ab.
     * As = π/4 (d − 0.9382 p)² بالخطوة الخشنة p حسب ISO 261.
     *
     * @param diameter قطر البرغي الاسمي (mm)
     * @return مساحة الخيط (mm²)
     */
    fun calculateTensileStressArea(diameter: Double): Double {
        InputGuard.positive("diameter", diameter)
        val pitch = when {
            diameter <= 10.0 -> 1.5
            diameter <= 12.0 -> 1.75
            diameter <= 16.0 -> 2.0
            diameter <= 20.0 -> 2.5
            diameter <= 24.0 -> 3.0
            diameter <= 27.0 -> 3.0
            diameter <= 30.0 -> 3.5
            diameter <= 36.0 -> 4.0
            diameter <= 42.0 -> 4.5
            else -> 5.0
        }
        return PI * (diameter - 0.9382 * pitch).pow(2) / 4.0
    }

    /**
     * حساب سعة الشد لبرغي واحد
     * Calculate tensile capacity of a single bolt
     *
     * ECP: ECP 205 LRFD 8.5.4 Eq 8.5 — φt (0.66 Fub) As، φt = 0.70، على مساحة الخيط؛
     * ثم 8.10.6 يخفض مقاومة المعادلة 8.5 بمقدار 15% لبراغي الارتكاز من أسياخ مستديرة.
     * ACI/SBC: AISC 360-16 J9 → Table J3.2 (threaded parts) وJ3.6 — φ 0.75 × 0.75 Fu × Ab.
     *
     * @param diameter قطر البرغي (mm)
     * @param fu إجهاد الشد الأقصى (MPa)
     * @param code الكود المختار
     * @param gradeDesignation درجة البرغي ("4.6"، "8.8"، …) لتحديد معادلة القص 8.3
     * @return سعة الشد (kN)
     */
    fun calculateBoltTensionCapacity(
        diameter: Double,
        fu: Double,
        code: DesignCode = DesignCode.ACI,
        gradeDesignation: String = ""
    ): Double {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.positive("diameter", diameter)
        InputGuard.positive("fu", fu)
        return when (code) {
            DesignCode.ECP -> PHI_ECP_ANCHOR_TENSION * 0.66 * fu * calculateTensileStressArea(diameter) *
                ECP_ROUND_BAR_STRENGTH_FACTOR / 1000.0
            DesignCode.ACI, DesignCode.SBC ->
                PHI_TENSION_BOLT * 0.75 * fu * calculateBoltArea(diameter) / 1000.0
        }
    }

    /**
     * حساب سعة القص لبرغي واحد
     * Calculate shear capacity of a single bolt
     *
     * ECP: ECP 205 LRFD 8.5.2 Eq 8.2 — φv (0.6 Fub) As·n، φv = 0.60، على مساحة الخيط؛
     * وللدرجات 4.8 و5.8 و6.8 و10.9 المعادلة 8.3 تعطي (0.5 Fub) بدل (0.6 Fub)؛
     * ثم 8.10.6 يخفض مقاومة المعادلة 8.2 بمقدار 15% لبراغي الارتكاز من أسياخ مستديرة.
     * ACI/SBC: AISC 360-16 Table J3.2 (threaded parts) وJ3.6 — φ 0.75 × 0.45 Fu × Ab.
     *
     * @param diameter قطر البرغي (mm)
     * @param fu إجهاد الشد الأقصى (MPa)
     * @param code الكود المختار
     * @param gradeDesignation درجة البرغي ("4.6"، "8.8"، …) لتحديد معادلة القص 8.3
     * @return سعة القص (kN)
     */
    fun calculateBoltShearCapacity(
        diameter: Double,
        fu: Double,
        code: DesignCode = DesignCode.ACI,
        gradeDesignation: String = ""
    ): Double {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.positive("diameter", diameter)
        InputGuard.positive("fu", fu)
        return when (code) {
            DesignCode.ECP -> {
                // 8.5.2 b: المعادلة 8.3 للدرجات 4.8 و5.8 و6.8 و10.9 (0.5 Fub)، وما عداها المعادلة 8.2 (0.6 Fub)
                val coefficient = if (gradeDesignation in setOf("4.8", "5.8", "6.8", "10.9")) 0.50 else 0.60
                PHI_ECP_BOLT_SHEAR * coefficient * fu * calculateTensileStressArea(diameter) *
                    ECP_ROUND_BAR_STRENGTH_FACTOR / 1000.0
            }
            DesignCode.ACI, DesignCode.SBC ->
                PHI_TENSION_BOLT * 0.45 * fu * calculateBoltArea(diameter) / 1000.0
        }
    }

    // ============================================================================
    // =========== 7. أساس الكود (Code Basis) =====================================
    // ============================================================================

    /**
     * φ للتحمل على الخرسانة حسب الكود المختار
     * ECP 205 LRFD 8.11 a: 0.6 / AISC 360 J8: 0.65
     */
    private fun bearingPhi(code: DesignCode): Double = when (code) {
        DesignCode.ECP -> PHI_BEARING_CONCRETE_ECP
        DesignCode.ACI, DesignCode.SBC -> PHI_BEARING_CONCRETE
    }

    /**
     * √(A2/A1) محدودة ب 2، فلا تتجاوز المقاومة 0.85 f'c (2A1)
     * √(A2/A1), capped at 2 so the strength never exceeds 0.85 f'c (2 A1)
     */
    private fun concentrationFactor(a2OverA1: Double): Double =
        min(sqrt(a2OverA1.coerceIn(1.0, MAX_A2_OVER_A1)), 2.0)

    // ECP 205 LRFD 8.10.6: التخفيض 15% يُطبق داخل فرع ECP في دالتي مقاومة الشد والقص، لا على مقاومة AISC.

    /**
     * بند الكود الذي يُطبع على الكارت: يتبع الكود المختار، لا ECP في كل الحالات
     */
    private fun basePlateReferenceNote(code: DesignCode): String = when (code) {
        DesignCode.ECP -> CodeReference.ECP.STEEL_BASE_PLATE
        DesignCode.ACI -> CodeReference.ACI.STEEL_BASE_PLATE
        DesignCode.SBC -> CodeReference.SBC.STEEL_BASE_PLATE
    }

    /**
     * يسمي أساس التحمل على الخرسانة والبند الذي جاء منه على الكارت
     */
    private fun addBearingBasisNotes(notes: MutableList<String>, code: DesignCode) {
        when (code) {
            DesignCode.ECP -> notes.add(
                "التحمل على الخرسانة: ECP 205 LRFD 8.11 — φ = 0.60، Pp = 0.85 f'c A1 √(A2/A1) ≤ 0.85 f'c (2A1)"
            )
            DesignCode.ACI, DesignCode.SBC -> notes.add(
                "التحمل على الخرسانة: AISC 360 J8 — φ = 0.65، Pp = 0.85 f'c A1 √(A2/A1) ≤ 0.85 f'c (2A1)"
            )
        }
        addAnchorBasisNotes(notes, code)
        addScopeNote(notes)
    }

    /**
     * نطاق الصفحة: لا مساند جانبية. السماكة تُحسب على أن اللوح يعمل وحده، والقواعد المُدعَّمة خارجها.
     */
    private fun addScopeNote(notes: MutableList<String>) {
        notes.add(
            "نطاق الصفحة: اللوح مُصمَّم على أنه غير مُدعَّم بمساند جانبية؛ سماكة اللوح تفترض أن اللوح يعمل وحده، " +
                "والقواعد المُدعَّمة (Stiffened Base Plate) ومساندها وتلحيماتها غير مُصمَّمة في هذه الصفحة"
        )
    }

    /**
     * يسمي أساس مقاومة براغي الارتكاز على الكارت
     */
    private fun addAnchorBasisNotes(notes: MutableList<String>, code: DesignCode) {
        when (code) {
            DesignCode.ECP -> {
                notes.add(
                    "براغي الارتكاز: ECP 205 LRFD 8.5.4 Eq 8.5 — φt = 0.70، Rnt = 0.66 Fub × As (مساحة الخيط)؛ " +
                        "و8.5.2 Eq 8.2 — φv = 0.60، Rnv = 0.6 Fub × As (والدرجات 4.8/5.8/6.8/10.9: 0.5 Fub، Eq 8.3)"
                )
                notes.add(
                    "براغي الارتكاز: ECP 205 LRFD 8.10.6 — مقاومة الشد والقص من المعادلتين 8.5 و8.2 تُخفض 15% " +
                        "لبراغي الارتكاز والأسياخ الملولبة المصنوعة من أسياخ مستديرة (عامل 0.85)"
                )
            }
            DesignCode.ACI, DesignCode.SBC -> notes.add(
                "براغي الارتكاز: AISC 360-16 J9 → Table J3.2 (threaded parts، threads not excluded) وJ3.6 — " +
                    "φt Rnt = 0.75 × 0.75 Fu × Ab وφv Rnv = 0.75 × 0.45 Fu × Ab على المساحة الاسمية"
            )
        }
    }

    /**
     * فحص التفاعل بين الشد والقص للبراغي
     * Check tension-shear interaction for anchor bolts
     *
     * المرجع: AISC 360-16 Eq. J3-3a
     * (Tu/φTn) + (Vu/φVn) ≤ 1.0
     *
     * @param Tu الشد المؤثر (kN)
     * @param Vu القص المؤثر (kN)
     * @param phiTn سعة الشد المعدلة (kN)
     * @param phiVn سعة القص المعدلة (kN)
     * @return معامل التفاعل (≤ 1.0 آمن)
     */
    fun checkBoltInteraction(
        Tu: Double,
        Vu: Double,
        phiTn: Double,
        phiVn: Double
    ): Double {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.positive("phiTn", phiTn)
        InputGuard.positive("phiVn", phiVn)
        if (phiTn <= 0 || phiVn <= 0) return Double.MAX_VALUE
        return (Tu / phiTn) + (Vu / phiVn)
    }

    /**
     * حساب ضغط التحمل الأقصى على الخرسانة (مع العزوم)
     * Calculate maximum bearing pressure on concrete (with moments)
     *
     * f_max = P/(B×L) × (1 + 6e/B)  - للعزم في اتجاه واحد
     *
     * @param Pu القوة المحورية (kN)
     * @param Mu العزم (kN.m)
     * @param B عرض القاعدة (mm)
     * @param L طول القاعدة (mm)
     * @param isMomentAlongB هل العزم في اتجاه B؟
     * @return أقصى ضغط تحمل (MPa)
     */
    fun calculateMaxBearingPressure(
        Pu: Double,
        Mu: Double,
        B: Double,
        L: Double,
        isMomentAlongB: Boolean = true
    ): Double {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.positive("B", B)
        InputGuard.positive("L", L)
        val Pu_N = Pu * 1000.0 // kN → N
        val Mu_Nmm = Mu * 1e6  // kN.m → N.mm
        val dimension = if (isMomentAlongB) B else L
        val e = if (Pu > 0.01) Mu_Nmm / Pu_N else 0.0
        val f_uniform = Pu_N / (B * L)

        return if (dimension > 0 && e < dimension / 2.0) {
            f_uniform * (1.0 + 6.0 * e / dimension)
        } else {
            Double.MAX_VALUE // فقدان التلامس - يحتاج تصميم مختلف
        }
    }

    /**
     * التحقق من سعة ضغط الخرسانة
     * Check concrete bearing capacity
     *
     * المرجع: AISC 360-16 §J8 / ECP 205 LRFD 8.11
     * φPp = φ × 0.85 × fc' × A1 × √(A2/A1) ≤ φ × 1.7 × fc' × A1
     *
     * @param Pu القوة المحورية (kN)
     * @param fpc مقاومة الخرسانة (MPa)
     * @param A1 مساحة اللوح (mm²)
     * @param A2 مساحة الخرسانة المحيطة (mm²) - إذا صفر = A1
     * @return زوج (سعة التحمل بـ kN، معامل الاستغلال)
     */
    fun checkConcreteBearing(
        Pu: Double,
        fpc: Double,
        A1: Double,
        A2: Double = 0.0,
        code: DesignCode = DesignCode.ACI
    ): Pair<Double, Double> {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.positive("fpc", fpc)
        InputGuard.positive("A1", A1)
        val phiBearing = bearingPhi(code)
        // معامل التركيز √(A2/A1) ≤ 2
        val concentration = concentrationFactor(if (A2 > A1) A2 / A1 else 1.0)

        // سعة التحمل: φ × 0.85 × fc' × A1 × √(A2/A1)
        val capacity = phiBearing * 0.85 * fpc * A1 * concentration / 1000.0 // kN

        // الحد الأقصى: φ × 1.7 × fc' × A1
        val maxCapacity = phiBearing * 1.7 * fpc * A1 / 1000.0 // kN

        val finalCapacity = min(capacity, maxCapacity)
        val utilizationRatio = if (finalCapacity > 0) Pu / finalCapacity else Double.MAX_VALUE

        return Pair(finalCapacity, utilizationRatio)
    }

    /**
     * توليد تقرير نصي شامل لنتائج التصميم
     * Generate a comprehensive text report for design results
     *
     * @param result نتيجة تصميم القاعدة
     * @return التقرير النصي
     */
    fun generateDesignReport(result: BasePlateResult): String {
        val sb = StringBuilder()

        sb.appendLine("=" .repeat(60))
        sb.appendLine("        تقرير تصميم القاعدة المعدنية")
        sb.appendLine("        Steel Base Plate Design Report")
        sb.appendLine("=".repeat(60))
        sb.appendLine()

        sb.appendLine("─── أبعاد اللوح (Plate Dimensions) ───")
        sb.appendLine(String.format("  عرض اللوح B              = %.0f mm", result.plateWidth))
        sb.appendLine(String.format("  طول اللوح L              = %.0f mm", result.plateLength))
        sb.appendLine(String.format("  سماكة اللوح tp           = %.0f mm", result.plateThickness))
        sb.appendLine()

        sb.appendLine("─── ضغط التحمل (Bearing Pressure) ───")
        sb.appendLine(String.format("  أقصى ضغط تحمل           = %.2f MPa", result.maxBearingPressure))
        sb.appendLine(String.format("  سعة الخرسانة            = %.2f MPa", result.concreteCapacity))
        sb.appendLine(String.format("  φ للتحمل على الخرسانة     = %.2f", result.bearingPhi))
        sb.appendLine(String.format("  √(A2/A1)                = %.3f", concentrationFactor(result.a2OverA1)))
        sb.appendLine(String.format("  معامل الاستغلال          = %.2f", result.utilizationRatio))
        sb.appendLine()

        sb.appendLine("─── البراغي الارتكازية (Anchor Bolts) ───")
        val bolt = result.anchorBolts
        sb.appendLine(String.format("  عدد البراغي              = %d", bolt.numberOfBolts))
        sb.appendLine(String.format("  قطر البرغي               = %.0f mm (%s)", bolt.boltDiameter, bolt.boltGrade))
        sb.appendLine(String.format("  سعة الشد لكل برغي        = %.1f kN", bolt.tensionCapacity))
        sb.appendLine(String.format("  الشد المطلوب لكل برغي    = %.1f kN", bolt.requiredTension))
        sb.appendLine(String.format("  سعة القص لكل برغي        = %.1f kN", bolt.shearCapacity))
        sb.appendLine(String.format("  القص المطلوب لكل برغي    = %.1f kN", bolt.requiredShear))
        sb.appendLine(String.format("  مساحة الخيط As           = %.1f mm²", bolt.tensileStressArea))
        sb.appendLine()

        sb.appendLine("─── المونة (Grout) ───")
        sb.appendLine(String.format("  سماكة المونة              = %.0f mm", result.grout.thickness))
        sb.appendLine(String.format("  مقاومة المونة المطلوبة    = %.0f MPa", result.grout.requiredStrength))
        sb.appendLine(String.format("  مقاومة المونة المتاحة     = %.0f MPa", result.grout.providedStrength))
        sb.appendLine()

        sb.appendLine("─── النتيجة النهائية (Final Result) ───")
        sb.appendLine(String.format("  الحالة: %s", if (result.isSafe) "آمن ✓" else "غير آمن ✗"))
        sb.appendLine(String.format("  معامل الاستغلال الكلي     = %.2f", result.utilizationRatio))
        sb.appendLine()

        // التحذيرات
        if (result.warnings.isNotEmpty()) {
            sb.appendLine("─── تحذيرات (Warnings) ───")
            result.warnings.forEachIndexed { index, warning ->
                sb.appendLine("  ${index + 1}. $warning")
            }
            sb.appendLine()
        }

        // ملاحظات الكود
        if (result.codeNotes.isNotEmpty()) {
            sb.appendLine("─── ملاحظات الكود (Code Notes) ───")
            result.codeNotes.forEachIndexed { index, note ->
                sb.appendLine("  ${index + 1}. $note")
            }
        }

        sb.appendLine()
        sb.appendLine("=".repeat(60))
        sb.appendLine("  ECP 205 / AISC 360-16 Chapter 14")
        sb.appendLine("=".repeat(60))

        return sb.toString()
    }

    /**
     * توليد تقرير نصي شامل لنتائج تصميم القاعدة غير المركزية
     * Generate a comprehensive text report for eccentric base plate results
     *
     * @param result نتيجة التصميم
     * @return التقرير النصي
     */
    fun generateEccentricDesignReport(result: EccentricBasePlateResult): String {
        val sb = StringBuilder()

        sb.appendLine("=" .repeat(60))
        sb.appendLine("    تقرير تصميم القاعدة المعدنية غير المركزية")
        sb.appendLine("    Eccentric Steel Base Plate Design Report")
        sb.appendLine("=".repeat(60))
        sb.appendLine()

        sb.appendLine("─── أبعاد اللوح (Plate Dimensions) ───")
        sb.appendLine(String.format("  عرض اللوح B              = %.0f mm", result.plateWidth))
        sb.appendLine(String.format("  طول اللوح L              = %.0f mm", result.plateLength))
        sb.appendLine(String.format("  سماكة اللوح tp           = %.0f mm", result.plateThickness))
        sb.appendLine()

        sb.appendLine("─── ضغط التحمل (Bearing Pressure) ───")
        sb.appendLine(String.format("  أقصى ضغط تحمل           = %.2f MPa", result.maxBearingPressure))
        sb.appendLine(String.format("  أقل ضغط تحمل            = %.2f MPa", result.minBearingPressure))
        sb.appendLine(String.format("  الطول الفعال للتحمل      = %.0f mm", result.effectiveBearingLength))
        sb.appendLine(String.format("  يوجد شد في أحد الجوانب  = %s", if (result.tensionSide) "نعم" else "لا"))
        sb.appendLine()

        sb.appendLine("─── البراغي الارتكازية (Anchor Bolts) ───")
        val bolt = result.anchorBolts
        sb.appendLine(String.format("  عدد البراغي              = %d", bolt.numberOfBolts))
        sb.appendLine(String.format("  قطر البرغي               = %.0f mm (%s)", bolt.boltDiameter, bolt.boltGrade))
        sb.appendLine(String.format("  سعة الشد لكل برغي        = %.1f kN", bolt.tensionCapacity))
        sb.appendLine(String.format("  الشد المطلوب لكل برغي    = %.1f kN", bolt.requiredTension))
        sb.appendLine()

        sb.appendLine("─── النتيجة النهائية (Final Result) ───")
        sb.appendLine(String.format("  الحالة: %s", if (result.isSafe) "آمن ✓" else "غير آمن ✗"))
        sb.appendLine(String.format("  معامل الاستغلال الكلي     = %.2f", result.utilizationRatio))
        sb.appendLine()

        if (result.warnings.isNotEmpty()) {
            sb.appendLine("─── تحذيرات (Warnings) ───")
            result.warnings.forEachIndexed { index, warning ->
                sb.appendLine("  ${index + 1}. $warning")
            }
            sb.appendLine()
        }

        if (result.codeNotes.isNotEmpty()) {
            sb.appendLine("─── ملاحظات الكود (Code Notes) ───")
            result.codeNotes.forEachIndexed { index, note ->
                sb.appendLine("  ${index + 1}. $note")
            }
        }

        sb.appendLine()
        sb.appendLine("=".repeat(60))

        return sb.toString()
    }

    /**
     * توليد تقرير نصي لنتائج تصميم قاعدة الجيب
     * Generate a text report for pocket base plate results
     *
     * @param result نتيجة التصميم
     * @return التقرير النصي
     */
    fun generatePocketDesignReport(result: PocketBasePlateResult): String {
        val sb = StringBuilder()

        sb.appendLine("=" .repeat(60))
        sb.appendLine("      تقرير تصميم قاعدة الجيب المعدنية")
        sb.appendLine("      Pocket Steel Base Plate Design Report")
        sb.appendLine("=".repeat(60))
        sb.appendLine()

        sb.appendLine("─── أبعاد اللوح (Plate Dimensions) ───")
        sb.appendLine(String.format("  عرض اللوح B              = %.0f mm", result.plateWidth))
        sb.appendLine(String.format("  طول اللوح L              = %.0f mm", result.plateLength))
        sb.appendLine(String.format("  سماكة اللوح tp           = %.0f mm", result.plateThickness))
        sb.appendLine()

        sb.appendLine("─── أبعاد الجيب (Pocket Dimensions) ───")
        sb.appendLine(String.format("  عمق الجيب                = %.0f mm", result.pocket.pocketDepth))
        sb.appendLine(String.format("  عرض الجيب                = %.0f mm", result.pocket.pocketWidth))
        sb.appendLine(String.format("  طول الجيب                = %.0f mm", result.pocket.pocketLength))
        sb.appendLine()

        sb.appendLine("─── البراغي (Anchor Bolts) ───")
        val bolt = result.anchorBolts
        sb.appendLine(String.format("  عدد البراغي              = %d", bolt.numberOfBolts))
        sb.appendLine(String.format("  قطر البرغي               = %.0f mm (%s)", bolt.boltDiameter, bolt.boltGrade))
        sb.appendLine(String.format("  سعة الشد لكل برغي        = %.1f kN", bolt.tensionCapacity))
        sb.appendLine(String.format("  الشد المطلوب لكل برغي    = %.1f kN", bolt.requiredTension))
        sb.appendLine()

        sb.appendLine("─── النتيجة النهائية (Final Result) ───")
        sb.appendLine(String.format("  الحالة: %s", if (result.isSafe) "آمن ✓" else "غير آمن ✗"))
        sb.appendLine(String.format("  معامل الاستغلال الكلي     = %.2f", result.utilizationRatio))
        sb.appendLine()
        sb.appendLine("=".repeat(60))

        return sb.toString()
    }
}