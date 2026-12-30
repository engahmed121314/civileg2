package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.entities.*
import kotlin.math.*

/**
 * ============================
 * تصميم الوصلات المعدنية (Steel Connection Design)
 * ============================
 *
 * فحص الوصلات المساميرية والملحومة حسب:
 * - الكود المصري ECP 205: الفصل الثامن للمسامير، والفصل التاسع للحام (ECP 205 LRFD)
 * - الكود الأمريكي AISC 360 (الفصل J2 للوصلة الملحومة، الفصل J3 للوصلة المساميرية، الفصل J4 للقص الكتلي)
 *
 * يغطي الملف:
 * - حساب مقاومة القص للمسمار (Bolt Shear Capacity)
 * - حساب مقاومة التحمل (Bearing Capacity)
 * - حساب مقاومة الشد للمسمار (Bolt Tension Capacity)
 * - فحص القص المشترك مع الشد (Combined Shear-Tension)
 * - فحص الوصلات الانزلاقية (Slip-Critical Connections)
 * - فحص القص الكتلي (Block Shear)
 * - حساب مقاومة اللحام التفريغي (Fillet Weld Capacity)
 * - المسافات الدنيا والعظمى (Minimum/Maximum Edge Distance & Spacing)
 * - أحجام اللحام الدنيا والعظمى (Min/Max Fillet Weld Size)
 */

// ===================== كيانات النتائج =====================

/**
 * نتيجة تصميم وصلة مساميرية
 * تحتوي على كل المعطيات الحسابية والمخرجات لفحص الوصلة
 */
data class BoltDesignResult(
    val boltDiameter: Double,         // قطر المسمار (مم)
    val boltGrade: BoltGrade,         // درجة المسمار
    val numberOfBolts: Int,           // عدد المسامير
    val boltPattern: BoltPattern,     // نمط توزيع المسامير
    val shearCapacity: Double,        // مقاومة القص لكل مسمار (كيلونيوتن)
    val bearingCapacity: Double,      // مقاومة التحمل لكل مسمار (كيلونيوتن)
    val tensionCapacity: Double,      // مقاومة الشد لكل مسمار (كيلونيوتن)
    val controllingCapacity: Double,  // المقاومة الحاكمة (كيلونيوتن) - أقل مقاومة
    val isSafe: Boolean,              // هل الوصلة آمنة؟
    val utilizationRatio: Double,     // نسبة الإجهاد المستخدم (Utilization Ratio)
    val edgeDistance: Double,         // المسافة من حافة القطاع لمركز المسمار (مم)
    val boltSpacing: Double,          // المسافة بين مراكز المسامير (مم)
    val gaugeDistance: Double,        // المسافة عرضية بين صفوف المسامير (مم)
    val blockShearCheck: BlockShearResult?, // نتيجة فحص القص الكتلي
    val warnings: List<String>,       // تحذيرات التصميم
    val codeNotes: List<String>,      // ملاحظات الكود
    val warningsEn: List<String> = emptyList(),
    val codeNotesEn: List<String> = emptyList()
)

/**
 * نتيجة تصميم وصلة ملحومة
 * تحتوي على كل المعطيات الحسابية والمخرجات لفحص اللحام
 */
data class WeldDesignResult(
    val weldType: WeldType,           // نوع اللحام (تفريغي / خيط / إسفنجي / خاني)
    val weldSize: Double,             // حجم اللحام (مم) - طول ضلع اللحام التفريغي
    val weldLength: Double,           // الطول الفعال لللحام (مم)
    val electrodeType: ElectrodeType, // نوع القطب الملحوم
    val capacity: Double,             // مقاومة اللحام (كيلونيوتن)
    val throatArea: Double,           // مساحة الحلق الفعالة (مم²)
    val isSafe: Boolean,              // هل اللحام آمن؟
    val utilizationRatio: Double,     // نسبة الإجهاد المستخدم
    val warnings: List<String>,       // تحذيرات التصميم
    val codeNotes: List<String>,      // ملاحظات الكود
    /** English twin of [warnings]: one entry per warning, at the same position. The page and the sheet read this. */
    val warningsEn: List<String> = emptyList(),
    /** English twin of [codeNotes]: one entry per note, at the same position. */
    val codeNotesEn: List<String> = emptyList(),
    // Table 9.6: the leg is below the minimum for the thicker part joined. A weld that small is not a
    // permitted weld, so no capacity is printed beside the refusal.
    val sizeBelowMinimum: Boolean = false,
    val requiredMinSizeMm: Double = 0.0
)

/**
 * نتيجة فحص القص الكتلي (Block Shear)
 * حسب AISC 360 القسم J4.3 و ECP 205
 */
data class BlockShearResult(
    val ruptureStrength: Double,      // مقاومة التمزق (كيلونيوتن)
    val yieldStrength: Double,        // مقاومة الخضوع (كيلونيوتن)
    val capacity: Double,             // المقاومة التصميمية (كيلونيوتن)
    val isSafe: Boolean,              // هل يحقق متطلبات الأمان؟
    val utilizationRatio: Double      // نسبة الإجهاد المستخدم
)

/**
 * ============================
 * الفئة الرئيسية لتصميم الوصلات المعدنية
 * ============================
 */
class SteelConnectionDesign {

    companion object {

        /**
         * The block shear check this entry point cannot run, as an unchecked check: label first, then the
         * reason. AISC J4.3 needs the gross and net shear areas and the net tension area of the bolt group;
         * designBoltedConnection takes them as optional areas and this path passes none, because the member
         * path has no bolt geometry to pass. Reported rather than omitted, so a card cannot print the
         * capacity as a complete verdict.
         */
        const val BLOCK_SHEAR_NOT_CHECKED =
            "AISC J4.3 / ECP 205 القص الكتلي: لم يُفحص - مساحات القص والشد للوصلة غير مُمرّرة إلى هذا الاستدعاء، فلا يمكن تكوين الفحص."
        const val BLOCK_SHEAR_NOT_CHECKED_EN =
            "AISC J4.3 / ECP 205 block shear: not checked - the shear and tension areas of the bolt group are not supplied to this call, so the check cannot be formed."

        // ===================== معاملات المقاومة (Resistance Factors) =====================

        // معامل المقاومة للوصلة المساميرية (تحمل / قص / شد) - AISC 360-J3 و ECP 205-5
        private const val PHI_BEARING_CONNECTION = 0.75

        /** ECP 205 8.5.2: phi_v = 0.6, stated beside Eq 8.2 and 8.3. */
        private const val PHI_SHEAR_BOLT_ECP = 0.6

        /** ECP 205 8.5.3 (printed page 8-9): phi_br = 0.70, stated with Eq 8.4. */
        private const val PHI_BEARING_ECP = 0.70

        /** One tonne-force per cm2 in MPa: ECP 205 Table 8.1 prints Fub in t/cm2. */
        private const val T_PER_CM2_TO_MPA = 98.0665
        // معامل المقاومة للوصلة الانزلاقية عند أحمال الخدمة - AISC 360-J3.8
        private const val PHI_SLIP_CRITICAL = 1.0
        // معامل المقاومة للقص الكتلي - AISC 360-J4
        private const val PHI_BLOCK_SHEAR = 0.75
        // معامل المقاومة لللحام التفريغي - AISC 360-J2 (لحام ECP في designEcpWeldedConnection)
        private const val PHI_WELD = 0.75
        // معامل ثبات الاحتكاك للوصلة الانزلاقية - AISC 360-J3.8
        // (معامل الاحتكاك μ مضروب في معامل الثبات Du)
        private const val DU_SLIP_FACTOR = 1.13  // Du = 1.13 for standard holes

        // ===================== جدول معاملات الاحتكاك للوصلات الانزلاقية =====================
        // حسب AISC 360 الجدول J3.8 - معامل الاحتكاك (μ)
        private val FRICTION_COEFFICIENTS = mapOf(
            "CLASS_A" to 0.35,   // سطح فولاذي نظيف (طريقة الشد بالزيت)
            "CLASS_B" to 0.50,   // سطح فولاذي منزوع الصدأ (طريقة الشد بالرمل)
            "CLASS_C" to 0.40    // سطح فولاذي مُعالج بالجلفنة
        )

        // ===================== جدول أقطار المسامير القياسية (مم) =====================
        // المساحات الاسمية والمساحات المقطوعة المسمارية
        private val BOLT_DATA = mapOf(
            // المفتاح: قطر المسمار (مم)، القيمة: مصفوفة [المساحة الاسمية (مم²)، المساحة المقطوعة (مم²)]
            12.0 to arrayOf(113.1, 84.3),
            14.0 to arrayOf(153.9, 115.0),
            16.0 to arrayOf(201.1, 157.0),
            18.0 to arrayOf(254.5, 192.0),
            20.0 to arrayOf(314.2, 245.0),
            22.0 to arrayOf(380.1, 303.0),
            24.0 to arrayOf(452.4, 353.0),
            27.0 to arrayOf(572.6, 459.0),
            30.0 to arrayOf(706.9, 561.0),
            33.0 to arrayOf(855.3, 694.0),
            36.0 to arrayOf(1017.9, 817.0)
        )

        // ===================== جدول المسافات الدنيا من الحافة (مم) =====================
        // حسب AISC 360 الجدول J3.4 و ECP 205 جدول (5.1)
        // القيمة: المسافة الدنيا من حافة القطاع لمركز المسمار
        // C-72: AISC 360-16 Table J3.4M, adopted basis
        // (ECP 205 text not available). Values below were unsourced and too large
        // (e.g. 16→28 vs 22, 30→47 vs 38).
        private val MIN_EDGE_DISTANCE = mapOf(
            16.0 to 22.0,
            20.0 to 26.0,
            22.0 to 28.0,
            24.0 to 30.0,
            27.0 to 34.0,
            30.0 to 38.0,
            36.0 to 46.0
        )

        // ===================== جدول أحجام اللحام التفريغي الدنيا (مم) =====================
        // حسب AISC 360 الجدول J2.4 و ECP 205 جدول (6.2)
        // المفتاح: أقصى سماكة للجزء الأرفع (مم)، القيمة: الحجم الأدنى لللحام التفريغي (مم)
        // الطول الفعال للقيم في النطاقات: الحد الأدنى ≤ السماكة < الحد الأعلى
        private val MIN_FILLET_WELD_SIZE = arrayOf(
            // زوج: [الحد الأعلى للسماكة (مم)، الحجم الأدنى لللحام (مم)]
            doubleArrayOf(6.0, 3.0),
            doubleArrayOf(13.0, 5.0),
            doubleArrayOf(19.0, 6.0),
            doubleArrayOf(38.0, 8.0),
            doubleArrayOf(57.0, 10.0),
            doubleArrayOf(Double.MAX_VALUE, 13.0)
        )

        // ===================== إجهاد القص الاسمي للمسمار Fnv =====================
        /**
         * The nominal bolt shear stress for the ISO grades, ECP 205 LRFD 8.5.2, with Fub
         * from Table 8.1:
         *   a- Eq 8.2: Fnv = 0.6 Fub for grades 4.6, 5.6 and 8.8.
         *   b- Eq 8.3: Fnv = 0.5 Fub for grades 4.8, 5.8, 6.8 and 10.9.
         * This engine's BoltGrade carries three of those: 4.6 and 8.8 take Eq 8.2, 10.9 takes Eq 8.3.
         * Table 8.1 prints Fub in t/cm2 - 4.0 for 4.6, 8.0 for 8.8, 10.0 for 10.9 - which at the
         * code's own 98.0665 MPa per unit is 392.3, 784.5 and 980.7 MPa, not the round 400/800/1000
         * the grade labels suggest. The 0.45 Fub that stood here was AISC Table J3.2's Group A ratio,
         * adopted when this file recorded that the ECP 205 text was not available. The text is
         * available and it prints its own two coefficients, which is why these numbers moved.
         * A325 and A490 are AISC grades that Table 8.1 does not list; they keep Table J3.2's values.
         */
        private fun getBoltShearStress(boltGrade: BoltGrade): Double = when (boltGrade) {
            BoltGrade.GRADE_4_6, BoltGrade.GRADE_8_8 -> 0.6 * table81FubMpa(boltGrade)   // Eq 8.2
            BoltGrade.GRADE_10_9 -> 0.5 * table81FubMpa(boltGrade)                       // Eq 8.3
            BoltGrade.A325 -> 372.0                                                      // AISC Table J3.2
            BoltGrade.A490 -> 469.0                                                      // AISC Table J3.2
        }

        /** The 8.5.2 equation that applies to a grade, for the note text: Eq 8.2 or Eq 8.3. */
        private fun ecpShearEquation(boltGrade: BoltGrade): String = when (boltGrade) {
            BoltGrade.GRADE_4_6, BoltGrade.GRADE_8_8 -> "8.2"
            else -> "8.3"
        }

        /** ECP 205 Table 8.1: Fub in t/cm2 read as MPa at the code's own 98.0665. */
        private fun table81FubMpa(boltGrade: BoltGrade): Double = when (boltGrade) {
            BoltGrade.GRADE_4_6 -> 4.0 * T_PER_CM2_TO_MPA
            BoltGrade.GRADE_8_8 -> 8.0 * T_PER_CM2_TO_MPA
            BoltGrade.GRADE_10_9 -> 10.0 * T_PER_CM2_TO_MPA
            BoltGrade.A325 -> 830.0    // Table 8.1 lists no AISC grade; the AISC Fub, unused by J3.2
            BoltGrade.A490 -> 1040.0
        }

        /** True for a grade ECP 205 Table 8.1 prints, i.e. the ISO grades; false for A325 and A490. */
        private fun isEcpBoltGrade(boltGrade: BoltGrade): Boolean =
            boltGrade != BoltGrade.A325 && boltGrade != BoltGrade.A490

        /**
         * The AISC Table J3.2 basis, kept for the AISC-only bolted card: Group A on the nominal area
         * with phi 0.75, and the ISO grades at the 0.45 Fu ratio this file adopted for them when it
         * recorded that the ECP 205 text was not available. Used only where the caller says the card
         * is AISC; the ECP 205 8.5.2 values above are the ECP basis.
         */
        private fun getBoltShearStressAisc(boltGrade: BoltGrade): Double = when (boltGrade) {
            BoltGrade.GRADE_4_6, BoltGrade.GRADE_8_8, BoltGrade.GRADE_10_9 -> boltGrade.fu * 0.45
            BoltGrade.A325 -> 372.0
            BoltGrade.A490 -> 469.0
        }

        /** The tensile stress area As of a bolt, ECP 205 8.5.2's area for a threaded shear plane. */
        fun getBoltThreadArea(diameter: Double): Double {
            val standardEntry = BOLT_DATA.entries.minByOrNull { abs(it.key - diameter) }
            if (standardEntry != null && abs(standardEntry.key - diameter) < 0.1) {
                return standardEntry.value[1]
            }
            // Outside the table: As is about 0.78 A for a metric thread, which is the table's own ratio.
            return 0.78 * (PI / 4.0) * diameter * diameter
        }

        // ===================== إجهاد الشد الاسمي للمسمار Fnt (MPa) =====================
        // C-72: AISC 360-16 Table J3.2, adopted basis, and it is the whole basis here: A325 Fnt = 620 and
        // A490 Fnt = 780 are the table's own values, and the ISO metric grades take the table's ratio
        // Fnt = 0.75×Fu (620/830 ≈ 0.75, 780/1040 = 0.75) on the nominal body area, which is J3-1.
        // ECP 205 LRFD is held as a document; its bolt tension provision has not been read against this
        // one, so the AISC form is kept deliberately rather than for want of the code, and the card prints
        // AISC 360-16 Table J3.2 beside the value. Shear next to it moved to 8.5.2 because that clause was read.
        private fun getBoltTensionStress(boltGrade: BoltGrade): Double {
            return when (boltGrade) {
                BoltGrade.GRADE_4_6 -> boltGrade.fu * 0.75    // 300 MPa — adopted basis
                BoltGrade.GRADE_8_8 -> boltGrade.fu * 0.75    // 600 MPa — adopted basis
                BoltGrade.GRADE_10_9 -> boltGrade.fu * 0.75   // 750 MPa — adopted basis
                BoltGrade.A325 -> 620.0                         // Table J3.2
                BoltGrade.A490 -> 780.0                         // Table J3.2
            }
        }

        // ===================== معامل قوة الشد المسبق للمسمار (kN) =====================
        // حسب AISC 360 الجدول J3.1 - قوة الشد المسبق Tb
        private fun getBoltPretension(boltGrade: BoltGrade, boltDiameter: Double): Double {
            // Tb = 0.70 * Fu * Ab (لكل مسمار)
            val ab = getBoltThreadedArea(boltDiameter)
            val tb = 0.70 * boltGrade.fu * ab / 1000.0 // التحويل إلى كيلونيوتن
            return tb
        }

        /**
         * حساب المساحة الاسمية للمسمار (مم²)
         * المساحة الاسمية = π/4 × d²
         * [مرجع: AISC 360-J3.6 / ECP 205-5]
         *
         * @param diameter قطر المسمار (مم)
         * @return المساحة الاسمية للمسمار (مم²)
         */
        fun getBoltArea(diameter: Double): Double {
            // البحث في الجدول القياسي أولاً
            val standardEntry = BOLT_DATA.entries.minByOrNull {
                abs(it.key - diameter)
            }
            if (standardEntry != null && abs(standardEntry.key - diameter) < 0.1) {
                return standardEntry.value[0]
            }
            // حساب يدوي إذا لم يكن قياسياً
            return (PI / 4.0) * diameter * diameter
        }

        /**
         * حساب مساحة المقطع المسماري (المساحة الفعالة للمسمار المقطوع) (مم²)
         * تُستخدم عند وجود القص في منطقة الخيوط
         * [مرجع: AISC 360-J3.6 / ECP 205-5]
         *
         * @param diameter قطر المسمار (مم)
         * @return مساحة المقطع المسماري (مم²)
         */
        fun getBoltThreadedArea(diameter: Double): Double {
            // البحث في الجدول القياسي أولاً
            val standardEntry = BOLT_DATA.entries.minByOrNull {
                abs(it.key - diameter)
            }
            if (standardEntry != null && abs(standardEntry.key - diameter) < 0.1) {
                return standardEntry.value[1]
            }
            // تقريب: المساحة المقطوعة ≈ 0.75 × المساحة الاسمية
            return 0.75 * getBoltArea(diameter)
        }
    }

    // ===================== وظائف مساعدة =====================

    /**
     * حساب المسافة الدنيا من حافة القطاع لمركز المسمار (مم)
     * حسب AISC 360 الجدول J3.4 و ECP 205 جدول (5.1)
     * تعتمد على قطر المسمار
     *
     * @param boltDiameter قطر المسمار (مم)
     * @return المسافة الدنيا من الحافة (مم)
     */
    fun getMinEdgeDistance(boltDiameter: Double): Double {
        // البحث في الجدول القياسي - أقرب قطر
        val standardEntry = MIN_EDGE_DISTANCE.entries.minByOrNull {
            abs(it.key - boltDiameter)
        }
        if (standardEntry != null && abs(standardEntry.key - boltDiameter) < 0.1) {
            return standardEntry.value
        }
        // حساب تقريبي لأقطار غير مدرجة في J3.4M: 1.25 × قطر المسمار (قاعدة الجدول
        // للأقطار فوق 36مم، مطبّقة بأساس تبنٍّ) ولا تقل عن 19 مم
        return max(1.25 * boltDiameter, 19.0)
    }

    /**
     * حساب المسافة الدنيا بين مراكز المسامير (مم)
     * حسب AISC 360-J3.3 و ECP 205-5.2
     * المسافة الدنيا = 3 × قطر المسمار (من المركز للمركز)
     *
     * @param boltDiameter قطر المسمار (مم)
     * @return المسافة الدنيا بين المسامير (مم)
     */
    fun getMinBoltSpacing(boltDiameter: Double): Double {
        // 3 أضعاف قطر المسمار - AISC J3.3 و ECP 205-5.2
        return 3.0 * boltDiameter
    }

    /**
     * حساب الحجم الأدنى لللحام التفريغي (مم)
     * حسب AISC 360 الجدول J2.4 و ECP 205 جدول (6.2)
     * يعتمد على سماكة الجزء الأرفع من الوصلة
     *
     * @param plateThickness سماكة الجزء الأرفع (مم)
     * @return الحجم الأدنى لللحام التفريغي (مم)
     */
    fun getMinFilletWeldSize(plateThickness: Double): Double {
        // البحث في جدول الأحجام الدنيا حسب السماكة
        for (entry in MIN_FILLET_WELD_SIZE) {
            if (plateThickness <= entry[0]) {
                return entry[1]
            }
        }
        // إذا كانت السماكة أكبر من كل الحدود
        return MIN_FILLET_WELD_SIZE.last()[1]
    }

    /**
     * حساب الحجم الأقصى لللحام التفريغي (مم)
     * حسب AISC 360-J2.2b
     * - للقطاعات المعدنية: لا يتجاوز سماكة الجزء الأرفع
     * - للألواح: سماكة الجزء الأرفح ناق مم
     *
     * @param plateThickness سماكة الجزء الأرفق (الجزء الأرفع المراد لحامه) (مم)
     * @param isEdgeWeld هل اللحام على حافة لوح؟ (يُطبق الخصم 1.5 مم)
     * @return الحجم الأقصى لللحام التفريغي (مم)
     */
    fun getMaxFilletWeldSize(plateThickness: Double, isEdgeWeld: Boolean = false): Double {
        return if (isEdgeWeld) {
            // عند لحام حافة لوح: السماكة ناق مم - AISC J2.2b
            max(plateThickness - 1.5, 0.0)
        } else {
            // للحالات العادية: لا يتجاوز سماكة الجزء الأرفق
            plateThickness
        }
    }

    // ===================== حسابات الوصلات المساميرية =====================

    /**
     * حساب مقاومة القص لكل مسمار (كيلونيوتن)
     * حسب AISC 360-J3.6 و ECP 205-5.3
     *
     * الصيغة (LRFD):
     *   قص بسيط:  φRn = φ × Fn × Ab
     *   قص مزدوج: φRn = φ × Fn × Ab × 2
     *
     * حيث:
     *   φ = 0.75 (معامل المقاومة للوصلة المساميرية)
     *   Fn = إجهاد القص الاسمي (MPa)
     *   Ab = مساحة المسمار (مم²) - تُستخدم المساحة المقطوعة عند القص في منطقة الخيوط
     *
     * @param boltGrade درجة المسمار
     * @param boltDiameter قطر المسمار (مم)
     * @param isDoubleShear هل القص مزدوج؟
     * @param includeThreadedArea هل القص في منطقة الخيوط؟ (الافتراضي: نعم)
     * @return مقاومة القص لكل مسمار (كيلونيوتن)
     */
    fun calculateBoltShearCapacity(
        boltGrade: BoltGrade,
        boltDiameter: Double,
        isDoubleShear: Boolean = false,
        includeThreadedArea: Boolean = true,
        ecpBasis: Boolean = true
    ): Double {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.notNull("boltGrade", boltGrade)
        InputGuard.positive("boltDiameter", boltDiameter)

        // ECP 205 8.5.2 c: the gross area A is used only where the threads are excluded from the
        // shear planes; where they are not, the tensile stress area As is. This parameter was here
        // and unused - the capacity always took the nominal area, which pairs AISC's threads-included
        // stress with AISC's nominal area and is right only inside AISC. A325 and A490 stay on the
        // AISC pair (Table J3.2 Fnv on the nominal area, phi 0.75); the ISO grades take ECP's.
        // The basis follows the card: an AISC-only caller passes ecpBasis = false and keeps Table J3.2.
        val useEcp = ecpBasis && isEcpBoltGrade(boltGrade)
        val area = when {
            !useEcp -> getBoltArea(boltDiameter)
            includeThreadedArea -> getBoltThreadArea(boltDiameter)
            else -> getBoltArea(boltDiameter)
        }

        // إجهاد القص الاسمي Fn
        val fn = if (useEcp) getBoltShearStress(boltGrade) else getBoltShearStressAisc(boltGrade)

        // معامل القص (بسيط أو مزدوج)
        val shearMultiplier = if (isDoubleShear) 2.0 else 1.0

        // ECP 205 8.5.2: phi_v = 0.6, printed on the same page as Eq 8.2 and 8.3.
        val phi = if (useEcp) PHI_SHEAR_BOLT_ECP else PHI_BEARING_CONNECTION
        val rn = phi * fn * area * shearMultiplier

        // التحويل من N إلى kN
        return rn / 1000.0
    }

    /**
     * حساب مقاومة التحمل لكل مسمار (كيلونيوتن)
     * حسب AISC 360-J3.10 و ECP 205-5.5
     *
     * يتم أخذ الأقل من:
     *   1) φRn = φ × 1.2 × Lc × t × Fu  (عند حافة الثقب)
     *   2) φRn = φ × 2.4 × d × t × Fu   (عند المسافة بين المسامير)
     *
     * حيث:
     *   φ = 0.75
     *   Lc = المسافة الصافية بين حافة الثقب ومركز المسمار (مم)
     *   t = سماكة الجزء المتصل (مم)
     *   Fu = مقاومة الشد القصوى للجزء المتصل (MPa)
     *   d = قطر المسمار (مم)
     *
     * @param boltDiameter قطر المسمار (مم)
     * @param plateThickness سماكة الجزء المتصل (مم)
     * @param fuPlate مقاومة الشد القصوى للوحة المتصلة (MPa)
     * @param edgeDistance المسافة من الحافة لمركز المسمار (مم)
     * @param spacing المسافة بين مراكز المسامير (مم) - تُستخدم لحساب Lc
     * @param holeDiameter قطر الثقب (مم) - الافتراضي: قطر المسمار + 2 مم
     * @return مقاومة التحمل لكل مسمار (كيلونيوتن)
     */
    fun calculateBearingCapacity(
        boltDiameter: Double,
        plateThickness: Double,
        fuPlate: Double,
        edgeDistance: Double,
        spacing: Double,
        holeDiameter: Double = boltDiameter + 2.0,
        /**
         * True where the card is the ECP one. ECP 205 8.5.3 is a different rule from AISC J3-6a, not a different
         * factor on the same one: Eq 8.4 is phi_br d (min sum t)(alpha Fu) with alpha from the end distance, where the
         * AISC form is the lesser of 1.2 Lc t Fu and 2.4 d t Fu. The flag reaches here from designBoltedConnection,
         * which already carries it for the shear.
         */
        ecpBasis: Boolean = false
    ): Double {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.positive("boltDiameter", boltDiameter)
        InputGuard.positive("plateThickness", plateThickness)
        InputGuard.positive("fuPlate", fuPlate)

        if (ecpBasis) {
            // ECP 205 8.5.3 a-, Eq 8.4: phi_br R_br = phi_br d (min sum t)(alpha Fu), phi_br = 0.70.
            //
            // The printed units are cm and t/cm2; in mm and MPa the same expression gives the same number, because one
            // tonne per cm2 is 98.0665 MPa and a centimetre is 10 mm: (d/10)(t/10)(Fu/98.0665) tonnes, times 9.80665
            // kN per tonne, is d t Fu / 1000 kN. The conversion is written out here rather than left as a constant so
            // a reader can check it against the page.
            //
            // min sum t is the smallest sum of plate thicknesses on the same line of force. The page enters one plate
            // thickness, so that is the sum it has.
            val alpha = ecpBearingAlpha(edgeDistance, boltDiameter, spacing)
            return PHI_BEARING_ECP * boltDiameter * plateThickness * alpha * fuPlate / 1000.0
        }

        // حساب المسافة الصافية Lc عند الحافة
        // Lc = المسافة من الحافة لمركز المسمار - نصف قطر الثقب
        val lcEdge = edgeDistance - holeDiameter / 2.0

        // حساب المسافة الصافية Lc بين المسامير
        // Lc = المسافة بين المراكز - قطر الثقب
        val lcSpacing = spacing - holeDiameter

        // الحالة الأولى: عند حافة الثقب - AISC J3.10(a)
        // φRn = φ × 1.2 × Lc × t × Fu
        val rnEdge = PHI_BEARING_CONNECTION * 1.2 * lcEdge * plateThickness * fuPlate

        // الحالة الثانية: عند المسافة بين المسامير - AISC J3.10(b)
        // φRn = φ × 2.4 × d × t × Fu
        val rnSpacing = PHI_BEARING_CONNECTION * 2.4 * boltDiameter * plateThickness * fuPlate

        // الحالة الثالثة: استخدام Lc عند المسافة بين المسامير أيضاً
        val rnSpacingLc = PHI_BEARING_CONNECTION * 1.2 * lcSpacing * plateThickness * fuPlate

        // أخذ الأقل من الحالات الثلاث
        val controllingRn = minOf(rnEdge, rnSpacing, rnSpacingLc)

        // التحويل من N إلى kN
        return controllingRn / 1000.0
    }

    /**
     * The alpha of ECP 205 8.5.3, from the end distance and the bolt spacing.
     *
     * 8.5.3 a- states alpha = 0.8 e1 / d, not more than 2.40, as Eq 8.4's general coefficient.
     *
     * 8.5.3 b- states that for standard holes and short-slotted holes normal to the direction of force, with the end
     * distance not less than 1.5d, the spacing not less than 3d and two or more bolts in the line of force, the alpha
     * of Eq 8.4 is the value in Table 8.2. The table steps against the end distance alone: 2.4 at 3d, 2.0 at 2.5d,
     * 1.6 at 2.0d, 1.2 at 1.5d. Those are 0.8 e1/d at the step, so the table is the equation quantised down to the
     * bottom of each band, and it is read here that way - the band's own value, never more than the equation gives.
     *
     * 8.5.3 c- reduces the Table 8.2 values by 20 per cent for long-slotted holes perpendicular to the load transfer,
     * on the same three detailing conditions. The page does not ask for the hole type, so it cannot say that case was
     * taken, and the reduction is not applied - the card states that instead of assuming standard holes silently.
     *
     * The number of bolts in the line of force is not an input either. The table's conditions are therefore applied
     * whenever the end distance and the spacing allow them, which is the lower of the two coefficients, and the card
     * says so.
     */
    fun ecpBearingAlpha(edgeDistanceMm: Double, boltDiameterMm: Double, spacingMm: Double): Double {
        val ratio = edgeDistanceMm / boltDiameterMm
        val equation = minOf(0.8 * ratio, 2.40)
        if (ratio < 1.5 || spacingMm < 3.0 * boltDiameterMm) return equation
        val table = when {
            ratio >= 3.0 -> 2.40
            ratio >= 2.5 -> 2.00
            ratio >= 2.0 -> 1.60
            else -> 1.20
        }
        return minOf(table, equation)
    }

    /**
     * حساب مقاومة الشد لكل مسمار (كيلونيوتن)
     * حسب AISC 360-J3.5 و ECP 205-5.4
     *
     * الصيغة (LRFD):
     *   φRn = φ × Ft × Ab
     *
     * حيث:
     *   φ = 0.75
     *   Ft = إجهاد الشد الاسمي للمسمار (MPa)
     *   Ab = مساحة المقطع المسماري (مم²)
     *
     * @param boltGrade درجة المسمار
     * @param boltDiameter قطر المسمار (مم)
     * @return مقاومة الشد لكل مسمار (كيلونيوتن)
     */
    fun calculateBoltTensionCapacity(
        boltGrade: BoltGrade,
        boltDiameter: Double
    ): Double {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.notNull("boltGrade", boltGrade)
        InputGuard.positive("boltDiameter", boltDiameter)

        // C-72: J3-1 — Fnt applies to the NOMINAL body area
        val ab = getBoltArea(boltDiameter)

        // إجهاد الشد الاسمي Ft
        val ft = getBoltTensionStress(boltGrade)

        // حساب مقاومة الشد - AISC J3.5 / ECP 205-5.4
        // φRn = φ × Ft × Ab
        val rn = PHI_BEARING_CONNECTION * ft * ab

        // التحويل من N إلى kN
        return rn / 1000.0
    }

    /**
     * فحص القص المشترك مع الشد (Combined Shear and Tension)
     * حسب AISC 360-J3.7 و ECP 205-5.6
     *
     * معادلة التفاعل:
     *   (Vu / φVn)² + (Tu / φTn)² ≤ 1.0
     *
     * حيث:
     *   Vu = القص المطبق
     *   φVn = مقاومة القص التصميمية
     *   Tu = الشد المطبق
     *   φTn = مقاومة الشد التصميمية
     *
     * @param appliedShear قوة القص المطبقة (كيلونيوتن)
     * @param appliedTension قوة الشد المطبقة (كيلونيوتن)
     * @param shearCapacity مقاومة القص التصميمية لكل مسمار (كيلونيوتن)
     * @param tensionCapacity مقاومة الشد التصميمية لكل مسمار (كيلونيوتن)
     * @return زوج: (هل يحقق الأمان؟، نسبة معادلة التفاعل)
     */
    fun checkCombinedShearTension(
        appliedShear: Double,
        appliedTension: Double,
        shearCapacity: Double,
        tensionCapacity: Double
    ): Pair<Boolean, Double> {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.positive("shearCapacity", shearCapacity)
        InputGuard.positive("tensionCapacity", tensionCapacity)
        // حساب معادلة التفاعل - AISC J3.7
        // (Vu / φVn)² + (Tu / φTn)² ≤ 1.0
        val ratioV = if (shearCapacity > 0) appliedShear / shearCapacity else 0.0
        val ratioT = if (tensionCapacity > 0) appliedTension / tensionCapacity else 0.0
        val interactionRatio = ratioV * ratioV + ratioT * ratioT

        return Pair(interactionRatio <= 1.0, interactionRatio)
    }

    /**
     * حساب مقاومة الوصلة الانزلاقية (Slip-Critical Connection)
     * حسب AISC 360-J3.8 و ECP 205-5.7
     *
     * الصيغة:
     *   φRn = φ × μ × Du × Ns × Tb
     *
     * حيث:
     *   φ = 1.0 (لأحمال الخدمة) أو 0.85 (لأحمال.factor)
     *   μ = معامل الاحتكاك (0.35 للسطح A، 0.50 للسطح B، 0.40 للسطح C)
     *   Du = 1.13 (معامل ثبات قوة الشد المسبق)
     *   Ns = عدد أسطح القص (1 للقص البسيط، 2 للقص المزدوج)
     *   Tb = قوة الشد المسبق لكل مسمار (kN)
     *
     * @param boltGrade درجة المسمار
     * @param boltDiameter قطر المسمار (مم)
     * @param frictionClass فئة سطح الاحتكاك ("CLASS_A" أو "CLASS_B" أو "CLASS_C")
     * @param numberOfShearPlanes عدد أسطح القص (1 أو 2)
     * @return مقاومة الوصلة الانزلاقية لكل مسمار (كيلونيوتن)
     */
    fun calculateSlipCriticalCapacity(
        boltGrade: BoltGrade,
        boltDiameter: Double,
        frictionClass: String = "CLASS_A",
        numberOfShearPlanes: Int = 1
    ): Double {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.notNull("boltGrade", boltGrade)
        InputGuard.positive("boltDiameter", boltDiameter)

        // معامل الاحتكاك من الجدول - AISC Table J3.8
        val mu = FRICTION_COEFFICIENTS[frictionClass] ?: 0.35

        // قوة الشد المسبق Tb
        val tb = getBoltPretension(boltGrade, boltDiameter)

        // حساب مقاومة الوصلة الانزلاقية - AISC J3.8
        // φRn = φ × μ × Du × Ns × Tb
        val rn = PHI_SLIP_CRITICAL * mu * DU_SLIP_FACTOR * numberOfShearPlanes * tb

        return rn
    }

    /**
     * فحص القص الكتلي (Block Shear Strength)
     * حسب AISC 360-J4.3 و ECP 205-5.8
     *
     * الصيغة (LRFD):
     *   φRn = φ × [0.6 × Fu × Anv + Ubs × Fu × Ant]
     *   أو
     *   φRn = φ × [0.6 × Fy × Agv + Ubs × Fu × Ant]
     *
     * وتُؤخذ القيمة الأكبر
     *
     * حيث:
     *   φ = 0.75
     *   Fu = مقاومة الشد القصوى (MPa)
     *   Fy = إجهاد الخضوع (MPa)
     *   Anv = المساحة الصافية للقص (مم²)
     *   Ant = المساحة الصافية للشد (مم²)
     *   Agv = المساحة الإجمالية للقص (مم²)
     *   Ubs = معامل القص الكتلي (1.0 للتوتير الموحد، 0.5 للتوتير غير الموحد)
     *
     * @param shearAreaGross المساحة الإجمالية لمنطقة القص (مم²)
     * @param shearAreaNet المساحة الصافية لمنطقة القص (مم²) = المساحة الإجمالية - مساحة الثقوب
     * @param tensionAreaNet المساحة الصافية لمنطقة الشد (مم²)
     * @param fy إجهاد الخضوع للقطاع (MPa)
     * @param fu مقاومة الشد القصوى للقطاع (MPa)
     * @param ubs معامل القص الكتلي (الافتراضي: 1.0 للتوتير الموحد)
     * @return كائن BlockShearResult يحتوي على النتائج
     */
    fun checkBlockShear(
        shearAreaGross: Double,
        shearAreaNet: Double,
        tensionAreaNet: Double,
        fy: Double,
        fu: Double,
        ubs: Double = 1.0
    ): BlockShearResult {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.positive("fy", fy)
        InputGuard.positive("fu", fu)

        // الحالة الأولى: التمزق في القص والشد - AISC J4.3(a)
        // Rn = 0.6 × Fu × Anv + Ubs × Fu × Ant
        val ruptureStrength = 0.6 * fu * shearAreaNet + ubs * fu * tensionAreaNet

        // الحالة الثانية: الخضوع في القص والتمزق في الشد - AISC J4.3(b)
        // Rn = 0.6 × Fy × Agv + Ubs × Fu × Ant
        val yieldStrength = 0.6 * fy * shearAreaGross + ubs * fu * tensionAreaNet

        // المقاومة التصميمية = φ × min(Case1, Case2)
        val capacity = PHI_BLOCK_SHEAR * min(ruptureStrength, yieldStrength)

        // حساب نسبة الاستخدام (يحتاج القوة المطبقة من خارج الدالة)
        // هنا نُرجع المقاومة فقط - نسبة الاستخدام تُحسب عند الاستخدام
        return BlockShearResult(
            ruptureStrength = ruptureStrength / 1000.0,  // كيلونيوتن
            yieldStrength = yieldStrength / 1000.0,       // كيلونيوتن
            capacity = capacity / 1000.0,                 // كيلونيوتن
            isSafe = true,  // يُحدد لاحقاً عند مقارنة مع القوة المطبقة
            utilizationRatio = 0.0   // يُحدد لاحقاً
        )
    }

    // ===================== وظيفة التصميم الشاملة للوصلة المساميرية =====================

    /**
     * تصميم وصلة مساميرية شاملة
     * يجمع كل فحوصات الوصلة المساميرية في نتيجة واحدة
     *
     * [مرجع: ECP 205 الفصل الثامن / AISC 360 الفصل J3]
     *
     * @param boltDiameter قطر المسمار (مم)
     * @param boltGrade درجة المسمار
     * @param numberOfBolts عدد المسامير
     * @param boltPattern نمط توزيع المسامير
     * @param boltConnectionType نوع الوصلة (تحمل / انزلاقية / شد / مشترك)
     * @param appliedShear قوة القص المطبقة (كيلونيوتن) - الافتراضي: 0
     * @param appliedTension قوة الشد المطبقة (كيلونيوتن) - الافتراضي: 0
     * @param plateThickness سماكة الجزء المتصل (مم) - للتحقق من التحمل
     * @param fuPlate مقاومة الشد القصوى للوحة المتصلة (MPa)
     * @param isDoubleShear هل القص مزدوج؟ - الافتراضي: لا
     * @param edgeDistance المسافة من الحافة (مم) - الافتراضي: الحد الأدنى
     * @param spacing المسافة بين المسامير (مم) - الافتراضي: الحد الأدنى
     * @param gaugeDistance المسافة العرضية بين صفوف المسامير (مم) - الافتراضي: 0
     * @param frictionClass فئة الاحتكاك للوصلات الانزلاقية - الافتراضي: CLASS_A
     * @param checkBlockShear هل يتم فحص القص الكتلي؟ - الافتراضي: نعم
     * @param shearAreaGross المساحة الإجمالية للقص (مم²) - للقص الكتلي
     * @param shearAreaNet المساحة الصافية للقص (مم²) - للقص الكتلي
     * @param tensionAreaNet المساحة الصافية للشد (مم²) - للقص الكتلي
     * @param fyPlate إجهاد الخضوع للوحة (MPa) - للقص الكتلي
     * @return كائن BoltDesignResult يحتوي على كل النتائج
     */
    fun designBoltedConnection(
        boltDiameter: Double,
        boltGrade: BoltGrade,
        numberOfBolts: Int,
        boltPattern: BoltPattern,
        boltConnectionType: BoltConnectionType,
        appliedShear: Double = 0.0,
        appliedTension: Double = 0.0,
        plateThickness: Double = 10.0,
        fuPlate: Double = 400.0,
        isDoubleShear: Boolean = false,
        edgeDistance: Double? = null,
        spacing: Double? = null,
        gaugeDistance: Double = 0.0,
        frictionClass: String = "CLASS_A",
        checkBlockShear: Boolean = true,
        shearAreaGross: Double = 0.0,
        shearAreaNet: Double = 0.0,
        tensionAreaNet: Double = 0.0,
        fyPlate: Double = 250.0,
        /** True where the card is the ECP one: the bolt shear then follows ECP 205 8.5.2, not AISC J3. */
        ecpBasis: Boolean = false
    ): BoltDesignResult {
        // قائمة التحذيرات وملاحظات الكود
        val warnings = mutableListOf<String>()
        val warningsEn = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        val codeNotesEn = mutableListOf<String>()

        // ===================== التحقق من المسافات =====================

        // حساب المسافات الدنيا
        val minEdgeDist = getMinEdgeDistance(boltDiameter)
        val minSpacing = getMinBoltSpacing(boltDiameter)

        // استخدام المسافات المُدخلة أو القيم الدنيا
        val finalEdgeDistance = edgeDistance ?: max(minEdgeDist, 1.5 * boltDiameter)
        val finalSpacing = spacing ?: minSpacing

        // التحقق من المسافة من الحافة - AISC J3.4 / ECP 205 جدول (5.1)
        if (finalEdgeDistance < minEdgeDist) {
            warnings.add("⚠️ المسافة من الحافة (${finalEdgeDistance.toInt()} مم) أقل من الحد الأدنى (${minEdgeDist.toInt()} مم) حسب AISC J3.4")
            warningsEn.add("⚠️ Edge distance (${finalEdgeDistance.toInt()} mm) is below the minimum (${minEdgeDist.toInt()} mm) per AISC J3.4")
        }

        // التحقق من المسافة بين المسامير - AISC J3.3 / ECP 205-5.2
        if (finalSpacing < minSpacing) {
            warnings.add("⚠️ المسافة بين المسامير (${finalSpacing.toInt()} مم) أقل من الحد الأدنى (3×Ø = ${minSpacing.toInt()} مم) حسب AISC J3.3")
            warningsEn.add("⚠️ Bolt spacing (${finalSpacing.toInt()} mm) is below the minimum (3×Ø = ${minSpacing.toInt()} mm) per AISC J3.3")
        }

        // المسافة العظمى بين المسامير = 24 × سمك أرفع جزء متصل أو 305 مم
        val maxSpacing = min(24.0 * plateThickness, 305.0)
        if (finalSpacing > maxSpacing) {
            warnings.add("⚠️ المسافة بين المسامير (${finalSpacing.toInt()} مم) تتجاوز الحد الأقصى (${maxSpacing.toInt()} مم) حسب AISC J3.5")
            warningsEn.add("⚠️ Bolt spacing (${finalSpacing.toInt()} mm) exceeds the maximum (${maxSpacing.toInt()} mm) per AISC J3.5")
        }

        codeNotes.add("📌 AISC 360-J3.4: المسافة الدنيا من الحافة = ${minEdgeDist.toInt()} مم")
        codeNotesEn.add("📌 AISC 360-J3.4: minimum edge distance = ${minEdgeDist.toInt()} mm")
        codeNotes.add("📌 AISC 360-J3.3: المسافة الدنيا بين المسامير = 3×Ø = ${minSpacing.toInt()} مم")
        codeNotesEn.add("📌 AISC 360-J3.3: minimum bolt spacing = 3×Ø = ${minSpacing.toInt()} mm")
        codeNotes.add("📌 AISC 360-J3.5: المسافة القصوى = min(24t, 305) = ${maxSpacing.toInt()} مم")
        codeNotesEn.add("📌 AISC 360-J3.5: maximum spacing = min(24t, 305) = ${maxSpacing.toInt()} mm")

        // ===================== حساب مقاومة القص =====================

        // مقاومة القص لكل مسمار - AISC J3.6 / ECP 205-5.3
        var shearCapacity = calculateBoltShearCapacity(
            boltGrade = boltGrade,
            boltDiameter = boltDiameter,
            isDoubleShear = isDoubleShear,
            ecpBasis = ecpBasis
        )
        if (ecpBasis && isEcpBoltGrade(boltGrade)) {
            val eq = ecpShearEquation(boltGrade)
            codeNotes.add("📌 ECP 205 8.5.2 Eq $eq: مقاومة القص = 0.6 × Fnv × As = 0.6 × ${"%.0f".format(getBoltShearStress(boltGrade))} × ${"%.0f".format(getBoltThreadArea(boltDiameter))} = ${(shearCapacity * 1000).toInt()} N${if (isDoubleShear) " × 2 (قص مزدوج)" else ""}")
            codeNotesEn.add("📌 ECP 205 8.5.2 Eq $eq: shear capacity = 0.6 × Fnv × As = 0.6 × ${"%.0f".format(getBoltShearStress(boltGrade))} × ${"%.0f".format(getBoltThreadArea(boltDiameter))} = ${(shearCapacity * 1000).toInt()} N${if (isDoubleShear) " × 2 (double shear)" else ""}")
            codeNotesEn.add("📌 ECP 205 8.5.2 e not applied: the 15 per cent reduction for M12 and M14 in 2 mm clearance holes needs a hole-clearance input this page does not have")
        } else {
            codeNotes.add("📌 AISC 360-16 Table J3.2: مقاومة القص = φ × Fnv × Ab = 0.75 × ${getBoltShearStress(boltGrade).toInt()} × ${getBoltArea(boltDiameter).toInt()} = ${(shearCapacity * 1000).toInt()} N${if (isDoubleShear) " × 2 (قص مزدوج)" else ""}")
            codeNotesEn.add("📌 AISC 360-16 Table J3.2: shear capacity = φ × Fnv × Ab = 0.75 × ${getBoltShearStress(boltGrade).toInt()} × ${getBoltArea(boltDiameter).toInt()} = ${(shearCapacity * 1000).toInt()} N${if (isDoubleShear) " × 2 (double shear)" else ""}")
        }

        // ===================== حساب مقاومة التحمل =====================

        // مقاومة التحمل لكل مسمار - AISC J3.10 / ECP 205-5.5
        val bearingCapacity = calculateBearingCapacity(
            boltDiameter = boltDiameter,
            plateThickness = plateThickness,
            fuPlate = fuPlate,
            edgeDistance = finalEdgeDistance,
            spacing = finalSpacing,
            ecpBasis = ecpBasis
        )
        if (ecpBasis) {
            // The ECP card states the ECP rule and the alpha it took, and says what the page cannot tell it: the hole
            // type (8.5.3 c- reduces Table 8.2 by 20 per cent for long-slotted holes perpendicular to the force) and
            // the number of bolts in the line of force. Neither is silently assumed.
            val alpha = ecpBearingAlpha(finalEdgeDistance, boltDiameter, finalSpacing)
            codeNotes.add("📌 ECP 205 8.5.3 Eq 8.4: مقاومة التحمل = φ_br × d × (min Σt) × (α Fu) = 0.70 × ${"%.0f".format(boltDiameter)} × ${"%.0f".format(plateThickness)} × (${"%.2f".format(alpha)} × ${"%.0f".format(fuPlate)}) = ${(bearingCapacity * 1000).toInt()} N")
            codeNotes.add("ECP 205 8.5.3: α = ${"%.2f".format(alpha)} من e1/d = ${"%.2f".format(finalEdgeDistance / boltDiameter)} والتباعد ${"%.0f".format(finalSpacing)} مم. التخفيض 20٪ في 8.5.3 c- خاص بالثقوب المستطيلة الطويلة العمودية على اتجاه انتقال القوة ومش مطبَّق هنا: الصفحة مش بتسأل عن نوع الثقب. وعدد المسامير في خط القوة كمان مش مُدخل، فشروط جدول 8.2 بتتطبق كل ما المسافة من الحافة والتباعد يسمحوا، وهو أقل المعاملين.")
            codeNotesEn.add("📌 ECP 205 8.5.3 Eq 8.4: bearing capacity = φ_br × d × (min Σt) × (α Fu) = 0.70 × ${"%.0f".format(boltDiameter)} × ${"%.0f".format(plateThickness)} × (${"%.2f".format(alpha)} × ${"%.0f".format(fuPlate)}) = ${(bearingCapacity * 1000).toInt()} N")
            codeNotesEn.add("ECP 205 8.5.3: α = ${"%.2f".format(alpha)} from e1/d = ${"%.2f".format(finalEdgeDistance / boltDiameter)} and spacing ${"%.0f".format(finalSpacing)} mm. 8.5.3 c-'s 20 per cent reduction applies to long-slotted holes perpendicular to the force and is not applied here: this page does not ask for the hole type. The number of bolts in the line of force is not an input either, so Table 8.2's conditions are applied whenever the end distance and the spacing allow them, which is the lower of the two coefficients.")
        } else {
            codeNotes.add("📌 AISC 360-J3.10: مقاومة التحمل = φ × min(1.2×Lc×t×Fu, 2.4×d×t×Fu) = ${(bearingCapacity * 1000).toInt()} N")
            codeNotesEn.add("📌 AISC 360-J3.10: bearing capacity = φ × min(1.2×Lc×t×Fu, 2.4×d×t×Fu) = ${(bearingCapacity * 1000).toInt()} N")
        }

        // ===================== حساب مقاومة الشد =====================

        // مقاومة الشد لكل مسمار - AISC J3.5 / ECP 205-5.4
        var tensionCapacity = calculateBoltTensionCapacity(
            boltGrade = boltGrade,
            boltDiameter = boltDiameter
        )
        codeNotes.add("📌 AISC 360-16 Table J3.2 (adopted basis): مقاومة الشد = φ × Fnt × Ab = 0.75 × ${getBoltTensionStress(boltGrade).toInt()} × ${getBoltArea(boltDiameter).toInt()} = ${(tensionCapacity * 1000).toInt()} N")
        codeNotesEn.add("📌 AISC 360-16 Table J3.2 (adopted basis): tension capacity = φ × Fnt × Ab = 0.75 × ${getBoltTensionStress(boltGrade).toInt()} × ${getBoltArea(boltDiameter).toInt()} = ${(tensionCapacity * 1000).toInt()} N")

        // ===================== فحص حسب نوع الوصلة =====================

        var controllingCapacity = shearCapacity
        var isSafe = true
        var utilizationRatio = 0.0

        when (boltConnectionType) {
            BoltConnectionType.BEARING -> {
                // وصلة تحمل - المقاومة الحاكمة = أقل من (القص، التحمل)
                controllingCapacity = min(shearCapacity, bearingCapacity)
                if (appliedShear > 0) {
                    utilizationRatio = appliedShear / (controllingCapacity * numberOfBolts)
                    isSafe = utilizationRatio <= 1.0
                }
                codeNotes.add("📌 AISC 360-J3: وصلة تحمل - المقاومة الحاكمة = min(القص، التحمل) = ${controllingCapacity * 1000} N/مسمار")
                codeNotesEn.add("📌 AISC 360-J3: bearing connection - governing capacity = min(shear, bearing) = ${controllingCapacity * 1000} N/bolt")
            }

            BoltConnectionType.SLIP_CRITICAL -> {
                // وصلة انزلاقية - AISC J3.8 / ECP 205-5.7
                val slipCapacity = calculateSlipCriticalCapacity(
                    boltGrade = boltGrade,
                    boltDiameter = boltDiameter,
                    frictionClass = frictionClass,
                    numberOfShearPlanes = if (isDoubleShear) 2 else 1
                )
                controllingCapacity = slipCapacity
                if (appliedShear > 0) {
                    utilizationRatio = appliedShear / (slipCapacity * numberOfBolts)
                    isSafe = utilizationRatio <= 1.0
                }
                codeNotes.add("📌 AISC 360-J3.8: وصلة انزلاقية - مقاومة الانزلاق = φ × μ × Du × Ns × Tb = ${slipCapacity * 1000} N/مسمار")
                codeNotesEn.add("📌 AISC 360-J3.8: slip-critical connection - slip resistance = φ × μ × Du × Ns × Tb = ${slipCapacity * 1000} N/bolt")
            }

            BoltConnectionType.TENSION -> {
                // وصلة شد فقط
                controllingCapacity = tensionCapacity
                if (appliedTension > 0) {
                    utilizationRatio = appliedTension / (tensionCapacity * numberOfBolts)
                    isSafe = utilizationRatio <= 1.0
                }
                codeNotes.add("📌 AISC 360-J3.5: وصلة شد - المقاومة = ${tensionCapacity * 1000} N/مسمار")
                codeNotesEn.add("📌 AISC 360-J3.5: tension connection - capacity = ${tensionCapacity * 1000} N/bolt")
            }

            BoltConnectionType.COMBINED -> {
                // وصلة مشتركة (قص + شد) - AISC J3.7 / ECP 205-5.6
                val (combinedSafe, interactionRatio) = checkCombinedShearTension(
                    appliedShear = appliedShear / numberOfBolts,
                    appliedTension = appliedTension / numberOfBolts,
                    shearCapacity = shearCapacity,
                    tensionCapacity = tensionCapacity
                )
                isSafe = combinedSafe
                utilizationRatio = interactionRatio
                controllingCapacity = minOf(shearCapacity, tensionCapacity, bearingCapacity)
                codeNotes.add("📌 AISC 360-J3.7: معادلة التفاعل = (Vu/φVn)² + (Tu/φTn)² = $interactionRatio ≤ 1.0")
                codeNotesEn.add("📌 AISC 360-J3.7: interaction equation = (Vu/φVn)² + (Tu/φTn)² = $interactionRatio ≤ 1.0")

                // تعديل مقاومة الشد عند وجود قص مشترك - AISC J3.7
                if (appliedShear > 0 && shearCapacity > 0) {
                    val shearRatio = (appliedShear / numberOfBolts) / shearCapacity
                    if (shearRatio > 0.0) {
                        // Ft' = Ft × (1 - fv/Fn) - تعديل مقاومة الشد
                        val fn = getBoltShearStress(boltGrade)
                        val fv = shearRatio * fn
                        val ftModified = getBoltTensionStress(boltGrade) * (1.0 - fv / fn)
                        tensionCapacity = PHI_BEARING_CONNECTION * ftModified * getBoltArea(boltDiameter) / 1000.0
                        codeNotes.add("📌 AISC 360-J3.7: مقاومة الشد المعدلة = Ft' = Ft × (1 - fv/Fn) = ${ftModified.toInt()} MPa")
                        codeNotesEn.add("📌 AISC 360-J3.7: modified tension capacity = Ft' = Ft × (1 - fv/Fn) = ${ftModified.toInt()} MPa")
                    }
                }
            }
        }

        // ===================== فحص القص الكتلي =====================

        var blockShearResult: BlockShearResult? = null
        if (checkBlockShear && shearAreaGross > 0) {
            blockShearResult = checkBlockShear(
                shearAreaGross = shearAreaGross,
                shearAreaNet = shearAreaNet,
                tensionAreaNet = tensionAreaNet,
                fy = fyPlate,
                fu = fuPlate,
                ubs = 1.0  // افتراض: توتير موحد
            )

            // حساب نسبة الاستخدام للقص الكتلي
            val totalApplied = if (appliedTension > appliedShear) appliedTension else appliedShear
            if (totalApplied > 0) {
                val blockShearUtilization = totalApplied / blockShearResult.capacity
                val bsResult = blockShearResult.copy(
                    isSafe = blockShearUtilization <= 1.0,
                    utilizationRatio = blockShearUtilization
                )
                blockShearResult = bsResult

                if (!bsResult.isSafe) {
                    warnings.add("⚠️ فحص القص الكتلي غير مُطابق - نسبة الاستخدام = ${"%.2f".format(blockShearUtilization)} > 1.0 (AISC J4.3)")
                    warningsEn.add("⚠️ Block shear check does not pass - utilization ratio = ${"%.2f".format(blockShearUtilization)} > 1.0 (AISC J4.3)")
                }
            }

            // The label follows the arithmetic: the two cases above are AISC J4.3(a) and J4.3(b), and the
            // capacity line printed under them says J4.3. ECP 205's own block-shear provision has not been
            // read, so citing it here asserted a clause the engine does not implement. The AISC strings sit
            // under CodeReference.ACI, as they do in the AISC engine; the ECP constant stays in CodeReference
            // for the row that reads that clause and writes its arithmetic.
            codeNotes.add(CodeReference.ACI.STEEL_BLOCK_SHEAR)
            codeNotesEn.add(CodeReference.ACI.STEEL_BLOCK_SHEAR)
            codeNotes.add("📌 AISC 360-J4.3: مقاومة القص الكتلي = φ × [0.6×Fu×Anv + Ubs×Fu×Ant] = ${(blockShearResult.capacity * 1000).toInt()} N")
            codeNotesEn.add("📌 AISC 360-J4.3: block shear capacity = φ × [0.6×Fu×Anv + Ubs×Fu×Ant] = ${(blockShearResult.capacity * 1000).toInt()} N")
        }

        // ===================== التحقق من عدد المسامير =====================

        if (numberOfBolts < 1) {
            warnings.add("⚠️ عدد المسامير يجب أن يكون 1 على الأقل")
            warningsEn.add("⚠️ Bolt count must be at least 1")
        }

        // التحقق من المسافة العرضية للأنماط متعددة الصفوف
        if (boltPattern == BoltPattern.DOUBLE_ROW || boltPattern == BoltPattern.GRID) {
            if (gaugeDistance < minSpacing) {
                warnings.add("⚠️ المسافة العرضية (${gaugeDistance.toInt()} مم) أقل من الحد الأدنى (${minSpacing.toInt()} مم)")
                warningsEn.add("⚠️ Gauge distance (${gaugeDistance.toInt()} mm) is below the minimum (${minSpacing.toInt()} mm)")
            }
        }

        // ===================== تحذيرات نهائية =====================

        if (!isSafe) {
            warnings.add("⚠️ الوصلة المساميرية غير آمنة - نسبة الاستخدام = ${"%.2f".format(utilizationRatio)} > 1.0")
            warningsEn.add("⚠️ Bolted connection is unsafe - utilization ratio = ${"%.2f".format(utilizationRatio)} > 1.0")
        }

        if (utilizationRatio > 0.9 && utilizationRatio <= 1.0) {
            warnings.add("⚡ نسبة الاستخدام عالية (${"%.2f".format(utilizationRatio)}) - يُنصح بزيادة عدد المسامير أو قطرها")
            warningsEn.add("⚡ Utilization ratio is high (${"%.2f".format(utilizationRatio)}) - more bolts or a larger diameter are recommended")
        }

        return BoltDesignResult(
            boltDiameter = boltDiameter,
            boltGrade = boltGrade,
            numberOfBolts = numberOfBolts,
            boltPattern = boltPattern,
            shearCapacity = shearCapacity,
            bearingCapacity = bearingCapacity,
            tensionCapacity = tensionCapacity,
            controllingCapacity = controllingCapacity,
            isSafe = isSafe,
            utilizationRatio = utilizationRatio,
            edgeDistance = finalEdgeDistance,
            boltSpacing = finalSpacing,
            gaugeDistance = gaugeDistance,
            blockShearCheck = blockShearResult,
            warnings = warnings,
            warningsEn = warningsEn,
            codeNotes = codeNotes,
            codeNotesEn = codeNotesEn
        )
    }

    // ===================== حسابات الوصلات الملحومة =====================

    /**
     * حساب مقاومة اللحام التفريغي (كيلونيوتن)
     * حسب AISC 360-J2.4
     *
     * الصيغة (LRFD):
     *   φRn = φ × Fw × Aw
     *
     * حيث:
     *   φ = 0.75 (معامل المقاومة لللحام)
     *   Fw = 0.60 × FEXX (إجهاد اللحام = 0.6 × مقاومة الشد للقطب)
     *   Aw = المساحة الفعالة = الحلق (0.707 × حجم اللحام) × الطول الفعال
     *
     * @param weldSize حجم اللحام التفريغي (مم) - طول الضلع
     * @param weldLength الطول الفعال لللحام (مم)
     * @param electrodeType نوع القطب الملحوم
     * @param isLongWeld هل اللحام طويل (> 300 مم)؟ - يُطبق معامل تخفيض
     * @return مقاومة اللحام (كيلونيوتن)
     */
    fun calculateFilletWeldCapacity(
        weldSize: Double,
        weldLength: Double,
        electrodeType: ElectrodeType,
        isLongWeld: Boolean = false
    ): Double {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.positive("weldSize", weldSize)
        InputGuard.positive("weldLength", weldLength)
        InputGuard.notNull("electrodeType", electrodeType)

        // حساب سماكة الحلق الفعالة - AISC J2.2a
        // throat = 0.707 × leg size (للحام بزاوية 90 درجة)
        val throat = 0.707 * weldSize

        // معامل تخفيض اللحام الطويل - AISC J2.2b
        // لللحامات الطويلة (> 300 مم) يُطبق معامل تخفيض
        val lengthReductionFactor = if (isLongWeld && weldLength > 300.0) {
            1.0 - 0.002 * (weldLength - 300.0) / weldLength
        } else {
            1.0
        }

        // الطول الفعال مع معامل التخفيض
        val effectiveLength = weldLength * lengthReductionFactor

        // إجهاد اللحام الفعال - AISC J2.4
        // Fw = 0.60 × FEXX
        val fw = 0.60 * electrodeType.tensileStrength

        // المساحة الفعالة لللحام
        val aw = throat * effectiveLength

        // حساب مقاومة اللحام - AISC J2.4
        // φRn = φ × Fw × Aw
        val rn = PHI_WELD * fw * aw

        // التحويل من N إلى kN
        return rn / 1000.0
    }

    /**
     * حساب مساحة الحلق الفعالة لللحام (مم²)
     *
     * @param weldSize حجم اللحام (مم) - طول الضلع
     * @param weldLength الطول الفعال (مم)
     * @return مساحة الحلق الفعالة (مم²)
     */
    fun calculateThroatArea(
        weldSize: Double,
        weldLength: Double
    ): Double {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.positive("weldSize", weldSize)
        InputGuard.positive("weldLength", weldLength)
        // الحلق = 0.707 × حجم اللحام (للحام بزاوية 90°) - AISC J2.2a
        val throat = 0.707 * weldSize
        return throat * weldLength
    }

    /**
     * تصميم وصلة ملحومة شاملة
     * يجمع كل فحوصات اللحام في نتيجة واحدة
     *
     * [مرجع: AISC 360 الفصل J2 / ECP 205 الفصل التاسع]
     *
     * @param weldType نوع اللحام
     * @param weldSize حجم اللحام (مم) - طول الضلع للتفريغي
     * @param weldLength الطول الكلي لللحام (مم)
     * @param electrodeType نوع القطب الملحوم
     * @param appliedForce القوة المطبقة (كيلونيوتن)
     * @param plateThickness سماكة الجزء الأرفق (مم) - للتحقق من الحجم الأدنى والأقصى
     * @param isEdgeWeld هل اللحام على حافة؟
     * @return كائن WeldDesignResult يحتوي على النتائج
     */
    fun designWeldedConnection(
        weldType: WeldType,
        weldSize: Double,
        weldLength: Double,
        electrodeType: ElectrodeType,
        appliedForce: Double = 0.0,
        plateThickness: Double = 10.0,
        isEdgeWeld: Boolean = false
    ): WeldDesignResult {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.notNull("weldType", weldType)
        InputGuard.positive("weldSize", weldSize)
        InputGuard.positive("weldLength", weldLength)
        InputGuard.notNull("electrodeType", electrodeType)

        // قائمة التحذيرات وملاحظات الكود — both languages composed here, one entry each, so the page can show
        // the language it is in and the sheet can print English. The two lists stay index-parallel.
        val warnings = mutableListOf<String>()
        val warningsEn = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        val codeNotesEn = mutableListOf<String>()

        if (weldType != WeldType.FILLET) {
            warnings.add("⚠️ هذا الفحص مُصمم للحام التفريغي (Fillet Weld) فقط - لحامات أخرى تتطلب فحوصات مختلفة")
            warningsEn.add("⚠️ This check is written for a fillet weld only - other weld types need different checks")
        }

        // ===================== التحقق من حجم اللحام =====================

        // الحجم الأدنى لللحام التفريغي - AISC Table J2.4 / ECP 205 جدول (6.2)
        val minWeldSize = getMinFilletWeldSize(plateThickness)
        if (weldSize < minWeldSize) {
            warnings.add("⚠️ حجم اللحام (${weldSize.toInt()} مم) أقل من الحد الأدنى (${minWeldSize.toInt()} مم) حسب AISC Table J2.4")
            warningsEn.add("⚠️ Weld size (${weldSize.toInt()} mm) is below the minimum (${minWeldSize.toInt()} mm) per AISC Table J2.4")
        }

        // الحجم الأقصى لللحام التفريغي - AISC J2.2b
        val maxWeldSize = getMaxFilletWeldSize(plateThickness, isEdgeWeld)
        if (weldSize > maxWeldSize) {
            warnings.add("⚠️ حجم اللحام (${weldSize.toInt()} مم) يتجاوز الحد الأقصى (${maxWeldSize.toInt()} مم) حسب AISC J2.2b")
            warningsEn.add("⚠️ Weld size (${weldSize.toInt()} mm) exceeds the maximum (${maxWeldSize.toInt()} mm) per AISC J2.2b")
        }

        codeNotes.add("📌 AISC 360-Table J2.4: الحجم الأدنى لللحام = ${minWeldSize.toInt()} مم (لسماكة ${plateThickness.toInt()} مم)")
        codeNotesEn.add("📌 AISC 360-Table J2.4: minimum weld size = ${minWeldSize.toInt()} mm (for a thickness of ${plateThickness.toInt()} mm)")
        codeNotes.add("📌 AISC 360-J2.2b: الحجم الأقصى لللحام = ${maxWeldSize.toInt()} مم")
        codeNotesEn.add("📌 AISC 360-J2.2b: maximum weld size = ${maxWeldSize.toInt()} mm")

        // ===================== حساب مقاومة اللحام =====================

        // التحقق من اللحام الطويل
        val isLongWeld = weldLength > 300.0
        val lengthReductionFactor = if (isLongWeld) {
            1.0 - 0.002 * (weldLength - 300.0) / weldLength
        } else {
            1.0
        }

        if (isLongWeld) {
            codeNotes.add("📌 AISC 360-J2.2b: معامل تخفيض اللحام الطويل = ${"%.3f".format(lengthReductionFactor)}")
            codeNotesEn.add("📌 AISC 360-J2.2b: long-weld reduction factor = ${"%.3f".format(lengthReductionFactor)}")
        }

        // حساب المقاومة - AISC J2.4
        val capacity = calculateFilletWeldCapacity(
            weldSize = weldSize,
            weldLength = weldLength,
            electrodeType = electrodeType,
            isLongWeld = isLongWeld
        )

        // حساب مساحة الحلق الفعالة
        val throatArea = calculateThroatArea(weldSize, weldLength)

        // ===================== إجهاد اللحام =====================

        val fw = 0.60 * electrodeType.tensileStrength
        val throat = 0.707 * weldSize
        codeNotes.add("📌 AISC 360-J2.4: إجهاد اللحام Fw = 0.60 × FEXX = 0.60 × ${electrodeType.tensileStrength.toInt()} = ${fw.toInt()} MPa")
        codeNotesEn.add("📌 AISC 360-J2.4: weld stress Fw = 0.60 × FEXX = 0.60 × ${electrodeType.tensileStrength.toInt()} = ${fw.toInt()} MPa")
        codeNotes.add("📌 AISC 360-J2.2a: الحلق الفعال = 0.707 × ${weldSize.toInt()} = ${"%.2f".format(throat)} مم")
        codeNotesEn.add("📌 AISC 360-J2.2a: effective throat = 0.707 × ${weldSize.toInt()} = ${"%.2f".format(throat)} mm")
        codeNotes.add("📌 AISC 360-J2.4: مقاومة اللحام = φ × Fw × Aw = 0.75 × ${fw.toInt()} × ${throatArea.toInt()} = ${(capacity * 1000).toInt()} N")
        codeNotesEn.add("📌 AISC 360-J2.4: weld capacity = φ × Fw × Aw = 0.75 × ${fw.toInt()} × ${throatArea.toInt()} = ${(capacity * 1000).toInt()} N")

        // ===================== فحص الأمان =====================

        var isSafe = true
        var utilizationRatio = 0.0

        if (appliedForce > 0) {
            utilizationRatio = appliedForce / capacity
            isSafe = utilizationRatio <= 1.0
        }

        if (!isSafe) {
            warnings.add("⚠️ اللحام غير آمن - نسبة الاستخدام = ${"%.2f".format(utilizationRatio)} > 1.0")
            warningsEn.add("⚠️ Weld is unsafe - utilization ratio = ${"%.2f".format(utilizationRatio)} > 1.0")
        }

        if (utilizationRatio > 0.9 && utilizationRatio <= 1.0) {
            warnings.add("⚡ نسبة الاستخدام عالية (${"%.2f".format(utilizationRatio)}) - يُنصح بزيادة حجم اللحام أو طوله")
            warningsEn.add("⚡ Utilization ratio is high (${"%.2f".format(utilizationRatio)}) - a larger weld size or a longer weld is recommended")
        }

        // ===================== التحقق من الطول الأدنى =====================

        // الطول الأدنى لللحام التفريغي = 4 أضعاف حجم اللحام - AISC J2.2b
        val minWeldLength = 4.0 * weldSize
        if (weldLength < minWeldLength) {
            warnings.add("⚠️ طول اللحام (${weldLength.toInt()} مم) أقل من الحد الأدنى (4×w = ${minWeldLength.toInt()} مم) حسب AISC J2.2b")
            warningsEn.add("⚠️ Weld length (${weldLength.toInt()} mm) is below the minimum (4×w = ${minWeldLength.toInt()} mm) per AISC J2.2b")
        }

        return WeldDesignResult(
            weldType = weldType,
            weldSize = weldSize,
            weldLength = weldLength,
            electrodeType = electrodeType,
            capacity = capacity,
            throatArea = throatArea,
            isSafe = isSafe,
            utilizationRatio = utilizationRatio,
            warnings = warnings,
            warningsEn = warningsEn,
            codeNotes = codeNotes,
            codeNotesEn = codeNotesEn
        )
    }

    /**
     * Fillet weld under ECP 205 LRFD, chapter 9: Eq 9.7, effective length 9.6.4.2, beta Eq 9.6, Table 9.6, 9.6.3,
     * and the matching filler metal of 9.6.4.1 with Table 9.2.
     * Used when the selected code is ECP. ACI and SBC keep [designWeldedConnection].
     * [baseMetalFuMpa] is the ultimate strength of the base metal and must come from the user's own entry; where the
     * two connected elements differ, 9.6.4.2 takes the smaller of the two.
     * [thinnerPartMm] and [thickerPartMm] are the two connected parts: Table 9.6 reads the minimum size on the thicker
     * part and 9.6.3 c reads the maximum size on the thinner one.
     * [joint] decides whether the 70 s length limit and Eq 9.6 apply (9.6.3 f, g).
     * [weldLength] is the overall length.
     */
    fun designEcpWeldedConnection(
        weldType: WeldType,
        weldSize: Double,
        weldLength: Double,
        electrodeType: ElectrodeType,
        baseMetalFuMpa: Double,
        appliedForce: Double = 0.0,
        thinnerPartMm: Double = 10.0,
        thickerPartMm: Double = thinnerPartMm,
        joint: EcpWeldJoint = EcpWeldJoint.LAP
    ): WeldDesignResult {
        InputGuard.notNull("weldType", weldType)
        InputGuard.notNull("joint", joint)
        InputGuard.positive("weldSize", weldSize)
        InputGuard.positive("weldLength", weldLength)
        InputGuard.positive("baseMetalFuMpa", baseMetalFuMpa)
        InputGuard.positive("thinnerPartMm", thinnerPartMm)
        InputGuard.positive("thickerPartMm", thickerPartMm)
        // Both languages composed here, one entry each, as designWeldedConnection does: the page shows the one it
        // is in, the sheet prints English, and the two lists stay index-parallel.
        val warnings = mutableListOf<String>()
        val warningsEn = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        val codeNotesEn = mutableListOf<String>()
        if (weldType != WeldType.FILLET) {
            warnings.add("⚠️ هذا الفحص مُصمم للحام التفريغي (Fillet Weld) فقط - لحامات أخرى تتطلب فحوصات مختلفة")
            warningsEn.add("⚠️ This check is written for a fillet weld only - other weld types need different checks")
        }
        val thin = min(thinnerPartMm, thickerPartMm)
        val thick = max(thinnerPartMm, thickerPartMm)
        val effective = EcpFilletWeld.effectiveLengthMm(weldLength, weldSize)
        if (effective <= 0.0) {
            warnings.add("⚠️ طول اللحام (${weldLength.toInt()} مم) لا يزيد على ضعف حجم اللحام، فلا يوجد طول فعال (ECP 205 LRFD 9.6.4.2)")
            warningsEn.add("⚠️ Weld length (${weldLength.toInt()} mm) is not more than twice the weld size, so there is no effective length (ECP 205 LRFD 9.6.4.2)")
            // Named, because the twin lists must be carried out of this branch too: a positional call would drop them
            // and the page would fall back to Arabic for the one refusal a user is most likely to meet.
            return WeldDesignResult(
                weldType = weldType, weldSize = weldSize, weldLength = 0.0, electrodeType = electrodeType,
                capacity = 0.0, throatArea = 0.0, isSafe = false, utilizationRatio = Double.POSITIVE_INFINITY,
                warnings = warnings, warningsEn = warningsEn, codeNotes = codeNotes, codeNotesEn = codeNotesEn
            )
        }
        val minSize = EcpFilletWeld.minSizeMm(thick)
        val sizeRefused = EcpFilletWeld.refusedMinimumSize(weldSize, thick)
        val maxSize = EcpFilletWeld.maxSizeMm(thin)
        val minLength = EcpFilletWeld.minEffectiveLengthMm(weldSize)
        if (weldSize < minSize) {
            warnings.add("⚠️ حجم اللحام (${weldSize.toInt()} مم) أقل من الحد الأدنى (${minSize.toInt()} مم) حسب ECP 205 LRFD Table 9.6 لسماكة الجزء الأسمك (${thick.toInt()} مم)")
            warningsEn.add("⚠️ Weld size (${weldSize.toInt()} mm) is below the minimum (${minSize.toInt()} mm) per ECP 205 LRFD Table 9.6 for the thicker part (${thick.toInt()} mm)")
        }
        if (weldSize > maxSize) {
            warnings.add("⚠️ حجم اللحام (${weldSize.toInt()} مم) يتجاوز الحد الأقصى (${"%.1f".format(maxSize)} مم) حسب ECP 205 LRFD 9.6.3 c لسماكة الجزء الأرق (${thin.toInt()} مم)")
            warningsEn.add("⚠️ Weld size (${weldSize.toInt()} mm) exceeds the maximum (${"%.1f".format(maxSize)} mm) per ECP 205 LRFD 9.6.3 c for the thinner part (${thin.toInt()} mm)")
        }
        if (effective < minLength) {
            warnings.add("⚠️ الطول الفعال (${effective.toInt()} مم) أقل من الحد الأدنى (${minLength.toInt()} مم) حسب ECP 205 LRFD 9.6.3 d")
            warningsEn.add("⚠️ Effective length (${effective.toInt()} mm) is below the minimum (${minLength.toInt()} mm) per ECP 205 LRFD 9.6.3 d")
        }
        val matchingMpa = EcpFilletWeld.matchingDepositTensileMpa(baseMetalFuMpa)
        val matchingOk = EcpFilletWeld.fillerMetalMatches(electrodeType, baseMetalFuMpa)
        if (!matchingOk) {
            warnings.add("⚠️ معدن اللحام ${electrodeType.displayName} (${electrodeType.tensileStrength.toInt()} MPa) أقل من معدن اللحام المطابق (${"%.1f".format(matchingMpa)} MPa) حسب ECP 205 LRFD 9.6.4.1 وTable 9.2")
            warningsEn.add("⚠️ Filler metal ${electrodeType.displayName} (${electrodeType.tensileStrength.toInt()} MPa) is below the matching filler metal (${"%.1f".format(matchingMpa)} MPa) per ECP 205 LRFD 9.6.4.1 and Table 9.2")
        }
        val (strengthLength, beta) = EcpFilletWeld.lengthForStrength(joint, weldLength, weldSize)
        val capacity = EcpFilletWeld.strengthNPerMm(weldSize, baseMetalFuMpa) * strengthLength * beta / 1000.0
        val perMm = EcpFilletWeld.strengthNPerMm(weldSize, baseMetalFuMpa)
        codeNotes.add("ECP 205 LRFD, Chapter 9 (Structural Welding), 9.6.4.2 Eq 9.7")
        // No language in it: mirrored unchanged so the two lists stay index-parallel.
        codeNotesEn.add("ECP 205 LRFD, Chapter 9 (Structural Welding), 9.6.4.2 Eq 9.7")
        codeNotes.add("📌 ECP 205 LRFD Eq 9.7: مقاومة التصميم لوحدة الطول = 0.7 s (0.4 Fu) = 0.7 × ${weldSize.toInt()} × (0.4 × ${"%.0f".format(baseMetalFuMpa)}) = ${"%.1f".format(perMm)} N/mm، Fu للمعدن الأساسي")
        codeNotesEn.add("📌 ECP 205 LRFD Eq 9.7: design strength per unit length = 0.7 s (0.4 Fu) = 0.7 × ${weldSize.toInt()} × (0.4 × ${"%.0f".format(baseMetalFuMpa)}) = ${"%.1f".format(perMm)} N/mm, Fu of the base metal")
        codeNotes.add("📌 ECP 205 LRFD 9.6.4.2: الطول الفعال = ${weldLength.toInt()} − 2 × ${weldSize.toInt()} = ${effective.toInt()} مم")
        codeNotesEn.add("📌 ECP 205 LRFD 9.6.4.2: effective length = ${weldLength.toInt()} − 2 × ${weldSize.toInt()} = ${effective.toInt()} mm")
        codeNotes.add("📌 ECP 205 LRFD 9.6.4.2: Fu هي أصغر مقاومة شد للمعدنين المتصلين، فأدخل الأصغر عند اختلافهما")
        codeNotesEn.add("📌 ECP 205 LRFD 9.6.4.2: Fu is the smaller tensile strength of the two connected metals, so enter the smaller one where they differ")
        if (strengthLength < effective) {
            codeNotes.add("📌 ECP 205 LRFD 9.6.3 f: الطول الفعال المستخدم في المقاومة محدود بـ 70 s = ${"%.0f".format(70.0 * weldSize)} مم")
            codeNotesEn.add("📌 ECP 205 LRFD 9.6.3 f: the effective length used for strength is limited to 70 s = ${"%.0f".format(70.0 * weldSize)} mm")
        }
        if (joint.lengthLimited) {
            // Two branches, each one Arabic line and its twin under it, so a reader and the pair checker both see
            // which English sentence belongs to which Arabic one.
            if (beta < 1.0) {
                codeNotes.add("📌 ECP 205 LRFD 9.6.3 f وEq 9.6: وصلة تراكب أطول من 70 s = ${"%.0f".format(70.0 * weldSize)} مم، β = 1.2 − 0.2 L / (70 s) = ${"%.3f".format(beta)}")
                codeNotesEn.add("📌 ECP 205 LRFD 9.6.3 f and Eq 9.6: lap joint longer than 70 s = ${"%.0f".format(70.0 * weldSize)} mm, β = 1.2 − 0.2 L / (70 s) = ${"%.3f".format(beta)}")
            } else {
                codeNotes.add("📌 ECP 205 LRFD 9.6.3 f: وصلة تراكب طولها ${weldLength.toInt()} مم لا يزيد على 70 s = ${"%.0f".format(70.0 * weldSize)} مم، β = 1.000")
                codeNotesEn.add("📌 ECP 205 LRFD 9.6.3 f: lap joint of length ${weldLength.toInt()} mm not more than 70 s = ${"%.0f".format(70.0 * weldSize)} mm, β = 1.000")
            }
        } else {
            codeNotes.add("📌 ECP 205 LRFD 9.6.3 g: لا حد لطول اللحام في وصلة ${joint.displayName}، β = 1.000")
            codeNotesEn.add("📌 ECP 205 LRFD 9.6.3 g: no weld-length limit in a ${joint.displayName} joint, β = 1.000")
        }
        codeNotes.add("📌 ECP 205 LRFD Table 9.6: الحد الأدنى للحجم = ${minSize.toInt()} مم من سماكة الجزء الأسمك (${thick.toInt()} مم)")
        codeNotesEn.add("📌 ECP 205 LRFD Table 9.6: minimum size = ${minSize.toInt()} mm from the thickness of the thicker part (${thick.toInt()} mm)")
        codeNotes.add("📌 ECP 205 LRFD 9.6.3 c: الحد الأقصى للحجم = ${"%.1f".format(maxSize)} مم من سماكة الجزء الأرق (${thin.toInt()} مم)")
        codeNotesEn.add("📌 ECP 205 LRFD 9.6.3 c: maximum size = ${"%.1f".format(maxSize)} mm from the thickness of the thinner part (${thin.toInt()} mm)")
        codeNotes.add("📌 ECP 205 LRFD 9.6.4.1 وTable 9.2: معدن اللحام المطابق لمعدن أساس Fu = ${"%.1f".format(baseMetalFuMpa)} MPa لا يقل عن ${"%.1f".format(matchingMpa)} MPa؛ ${electrodeType.displayName} = ${electrodeType.tensileStrength.toInt()} MPa${if (matchingOk) "" else " (أقل من المطابق)"}")
        codeNotesEn.add("📌 ECP 205 LRFD 9.6.4.1 and Table 9.2: matching filler metal for a base metal Fu = ${"%.1f".format(baseMetalFuMpa)} MPa is not less than ${"%.1f".format(matchingMpa)} MPa; ${electrodeType.displayName} = ${electrodeType.tensileStrength.toInt()} MPa${if (matchingOk) "" else " (below the matching one)"}")
        val limitsOk = weldSize >= minSize && weldSize <= maxSize && effective >= minLength
        var isSafe = limitsOk && matchingOk
        var utilization = 0.0
        if (appliedForce > 0) {
            utilization = appliedForce / capacity
            isSafe = isSafe && utilization <= 1.0
        }
        if (utilization > 1.0) {
            warnings.add("⚠️ اللحام غير آمن - نسبة الاستخدام = ${"%.2f".format(utilization)} > 1.0")
            warningsEn.add("⚠️ Weld is unsafe - utilization ratio = ${"%.2f".format(utilization)} > 1.0")
        }
        if (utilization > 0.9 && utilization <= 1.0) {
            warnings.add("⚡ نسبة الاستخدام عالية (${"%.2f".format(utilization)}) - يُنصح بزيادة حجم اللحام أو طوله")
            warningsEn.add("⚡ Utilization ratio is high (${"%.2f".format(utilization)}) - a larger weld size or a longer weld is recommended")
        }
        return WeldDesignResult(
            weldType = weldType, weldSize = weldSize, weldLength = effective, electrodeType = electrodeType,
            capacity = capacity, throatArea = 0.7 * weldSize * effective, isSafe = isSafe,
            utilizationRatio = utilization, warnings = warnings, warningsEn = warningsEn,
            codeNotes = codeNotes, codeNotesEn = codeNotesEn,
            sizeBelowMinimum = sizeRefused != null, requiredMinSizeMm = minSize
        )
    }

    private fun weldByRules(
        ecpRules: Boolean, weldType: WeldType, weldSize: Double, weldLength: Double,
        electrodeType: ElectrodeType, baseMetalFuMpa: Double, appliedForce: Double, plateThickness: Double,
        joint: EcpWeldJoint
    ): WeldDesignResult =
        if (ecpRules) designEcpWeldedConnection(
            weldType = weldType, weldSize = weldSize, weldLength = weldLength, electrodeType = electrodeType,
            baseMetalFuMpa = baseMetalFuMpa, appliedForce = appliedForce,
            thinnerPartMm = plateThickness, thickerPartMm = plateThickness, joint = joint
        )
        else designWeldedConnection(weldType, weldSize, weldLength, electrodeType, appliedForce, plateThickness)

    // ===================== واجهة تصميم الوصلة الموحدة (P1-6) =====================

    /**
     * تقييم [connectionType] ضد [appliedForce] وإرجاع النتيجة كـ [ConnectionDesignResult]
     * النطاقية التي تتغذى منها رسم/تقرير العضو المعدني (AUDIT 9.20 — P1-6).
     *
     * اللحام: عند [ecpWeldRules] = true يُصمَّم بقواعد ECP 205 LRFD الفصل 9 ([designEcpWeldedConnection])،
     * ولا يُعدّ مكافئاً لصيغة AISC 360 J2؛ وعند false (استدعاء محرك AISC) تبقى صيغة J2.
     * المسامير: فحوص J3 المنفذة أعلاه. J4.3 (القص الكتلي) لا يُنفّذ من هذه النقطة: يحتاج مساحات القص والشد لمجموعة البراغي، وهذه النقطة لا تُمرّر أياً منها، فيُبلّغ عنه كفحص لم يتم.
     * Fu وFy للمعدن الأساسي: عند [ecpWeldRules] = true من الجدول 1.1 في ECP 205 LRFD حسب سُمك اللوح (الدرجات St 37 و44 و52)،
     * وعند false تبقى قيم الدرجة في الكيان كما هي (ACI وSBC لا تتغير).
     * نوع الوصلة: [ecpJoint]، والافتراضي تراكب لأن مسار العضو لا يسأل عن نوع الوصلة، وهو الجانب الآمن (Eq 9.6).
     * نقطة الدخول الموحدة الأكواد الثلاثة: ECP هنا، SBC في SBCSteelDesignEngine.designConnection،
     * وACI يفوّض إليها (انظر AISCSteelDesignEngine.designConnection).
     */
    fun designConnection(
        connectionType: ConnectionType,
        appliedForce: Double,
        plateThickness: Double,
        grade: SteelGrade,
        isSeismic: Boolean = false,
        ecpWeldRules: Boolean = true,
        ecpJoint: EcpWeldJoint = EcpWeldJoint.LAP
    ): ConnectionDesignResult {
        // ── InputGuard (ADR-010) ──
        InputGuard.notNull("connectionType", connectionType)
        InputGuard.notNull("grade", grade)
        InputGuard.positive("plateThickness", plateThickness)

        val warnings = mutableListOf<String>()
        val warningsEn = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        val calculations = StringBuilder()
        // Checks this result does not include, each with the reason it could not run. A capacity alone is not
        // a verdict, so the card and the report print these beside it.
        val unchecked = mutableListOf<String>()
        val uncheckedEn = mutableListOf<String>()

        // Strength of the plate: ECP reads Table 1.1 by the plate thickness; the AISC call keeps the entity grade's values.
        if (ecpWeldRules) {
            EcpGradeBridge.refusal(grade, plateThickness)?.let { (ar, en) ->
                return ConnectionDesignResult(
                    connectionType = connectionType, capacity = 0.0, appliedForce = appliedForce, utilizationRatio = 0.0,
                    isSafe = false, detailedCalculations = ar, warnings = listOf(ar), codeNotes = listOf(en),
                    warningsEn = listOf(en),
                    endPlateThickness = plateThickness
                )
            }
        }
        val plateStrength = if (ecpWeldRules) EcpGradeBridge.strength(grade, plateThickness) else null
        val fuPlateUsed = plateStrength?.fuMpa ?: grade.fu
        val fyPlateUsed = plateStrength?.fyMpa ?: grade.fy

        var capacity = 0.0
        var isSafe = false
        // Table 9.6 minimum size refused by the weld design, carried out so every surface withholds the capacity.
        var weldSizeRefusedMin: Double? = null

        when (connectionType) {
            is ConnectionType.Bolted -> {
                val r = designBoltedConnection(
                    boltDiameter = connectionType.boltDiameter,
                    boltGrade = connectionType.boltGrade,
                    numberOfBolts = connectionType.numberOfBolts,
                    boltPattern = connectionType.boltPattern,
                    boltConnectionType = connectionType.connectionType,
                    ecpBasis = true,
                    appliedShear = appliedForce,
                    plateThickness = plateThickness,
                    fuPlate = fuPlateUsed,
                    fyPlate = fyPlateUsed
                )
                // controllingCapacity is per bolt (BEARING/SLIP) → total = × n
                capacity = r.controllingCapacity * connectionType.numberOfBolts
                isSafe = r.isSafe
                calculations.append("=== وصلة براغي (ECP 205-5 / AISC 360-J3) ===\n")
                calculations.append(
                    "Ø${connectionType.boltDiameter.toInt()} × ${connectionType.numberOfBolts} — ${connectionType.boltGrade.displayName}\n"
                )
                calculations.append(
                    "مقاومة/مسمار = ${"%.1f".format(r.controllingCapacity)} kN → الإجمالية = ${"%.1f".format(capacity)} kN\n"
                )
                calculations.append(
                    "المطلوب = ${"%.1f".format(appliedForce)} kN، نسبة الاستخدام = ${"%.2f".format(if (capacity > 0) appliedForce / capacity else 0.0)}\n"
                )
                warnings.addAll(r.warnings)
                warningsEn.addAll(r.warningsEn)
                codeNotes.addAll(r.codeNotes)
            }

            is ConnectionType.Welded -> {
                val r = weldByRules(
                    ecpWeldRules, connectionType.weldType, connectionType.weldSize, connectionType.weldLength,
                    connectionType.electrodeType, fuPlateUsed, appliedForce, plateThickness, ecpJoint
                )
                capacity = r.capacity
                isSafe = r.isSafe
                if (r.sizeBelowMinimum) weldSizeRefusedMin = r.requiredMinSizeMm
                calculations.append(if (ecpWeldRules) "=== وصلة لحام تفريغي (ECP 205 LRFD الفصل 9) ===\n" else "=== وصلة لحام تفريغي (AISC 360-J2) ===\n")
                calculations.append(
                    "حجم ${connectionType.weldSize.toInt()} مم × طول ${connectionType.weldLength.toInt()} مم — ${connectionType.electrodeType.displayName}\n"
                )
                if (r.sizeBelowMinimum) {
                    calculations.append("ECP 205 LRFD Table 9.6: minimum weld size = ${r.requiredMinSizeMm} mm. Entered size is below the minimum; capacity withheld.\n")
                } else {
                    calculations.append(
                        "مقاومة اللحام = ${"%.1f".format(capacity)} kN، المطلوب = ${"%.1f".format(appliedForce)} kN\n"
                    )
                }
                warnings.addAll(r.warnings)
                warningsEn.addAll(r.warningsEn)
                codeNotes.addAll(r.codeNotes)
            }

            is ConnectionType.Pressed -> {
                capacity = connectionType.pressForce
                isSafe = capacity >= appliedForce
                calculations.append(
                    "=== وصلة ضغط (AISC 360-J7) ===\nالقدرة = ${"%.1f".format(capacity)} kN، المطلوب = ${"%.1f".format(appliedForce)} kN\n"
                )
                if (!isSafe) {
                    warnings.add("قوة الوصلة (${ "%.1f".format(capacity) } kN) أقل من الحمل المطلوب")
                    warningsEn.add("Connection strength (${ "%.1f".format(capacity) } kN) is below the required load")
                }
                codeNotes.add("AISC 360-J7: وصلة ضغط (Pressed)")
            }

            is ConnectionType.Hybrid -> {
                val bolted = designBoltedConnection(
                    boltDiameter = connectionType.bolted.boltDiameter,
                    boltGrade = connectionType.bolted.boltGrade,
                    numberOfBolts = connectionType.bolted.numberOfBolts,
                    boltPattern = connectionType.bolted.boltPattern,
                    boltConnectionType = connectionType.bolted.connectionType,
                    ecpBasis = true,
                    appliedShear = appliedForce * 0.6,
                    plateThickness = plateThickness,
                    fuPlate = fuPlateUsed,
                    fyPlate = fyPlateUsed
                )
                val welded = weldByRules(
                    ecpWeldRules, connectionType.welded.weldType, connectionType.welded.weldSize, connectionType.welded.weldLength,
                    connectionType.welded.electrodeType, fuPlateUsed, appliedForce * 0.4, plateThickness, ecpJoint
                )
                val boltTotal = bolted.controllingCapacity * connectionType.bolted.numberOfBolts
                capacity = boltTotal + welded.capacity
                isSafe = bolted.isSafe && welded.isSafe && capacity >= appliedForce
                if (welded.sizeBelowMinimum) weldSizeRefusedMin = welded.requiredMinSizeMm
                calculations.append("=== وصلة هجينة (براغي + لحام) — AISC 360-J1.7 ===\n")
                calculations.append("  الجزء البراغي: ${"%.1f".format(boltTotal)} kN (من 60% من الحمل)\n")
                if (welded.sizeBelowMinimum) {
                    calculations.append("ECP 205 LRFD Table 9.6: minimum weld size = ${welded.requiredMinSizeMm} mm. Entered size is below the minimum; weld and total capacities withheld.\n")
                } else {
                    calculations.append("  الجزء اللحامي: ${"%.1f".format(welded.capacity)} kN (من 40% من الحمل)\n")
                    calculations.append("  الإجمالي = ${"%.1f".format(capacity)} kN، المطلوب = ${"%.1f".format(appliedForce)} kN\n")
                }
                warnings.addAll(bolted.warnings)
                warningsEn.addAll(bolted.warningsEn)
                warnings.addAll(welded.warnings)
                warningsEn.addAll(welded.warningsEn)
                codeNotes.addAll(bolted.codeNotes)
                codeNotes.addAll(welded.codeNotes)
                codeNotes.add("📌 AISC 360-J1.7 / ECP 205: وصلة مركبة (براغي + لحام)")
            }
        }

        // A bolted connection leaves AISC J4.3 out of this result: designBoltedConnection takes the shear and
        // tension areas as optional arguments and this path passes none, so the check is skipped there and
        // nothing on the page used to say so.
        if (connectionType is ConnectionType.Bolted || connectionType is ConnectionType.Hybrid) {
            unchecked.add(BLOCK_SHEAR_NOT_CHECKED)
            uncheckedEn.add(BLOCK_SHEAR_NOT_CHECKED_EN)
        }

        if (isSeismic) {
            codeNotes.add("ECP 205: لا يُنص على فصل زلزالي مستقل لوصلات الإنشاء المعدني - تُطبَّق مقاومات LRFD المعتادة")
        }

        val utilizationRatio = if (capacity > 0) appliedForce / capacity else 0.0

        return ConnectionDesignResult(
            connectionType = connectionType,
            capacity = capacity,
            appliedForce = appliedForce,
            utilizationRatio = utilizationRatio,
            isSafe = isSafe,
            detailedCalculations = calculations.toString(),
            warnings = warnings,
            codeNotes = codeNotes,
            warningsEn = warningsEn,
            endPlateThickness = plateThickness,
            requiredMinWeldSizeMm = weldSizeRefusedMin ?: 0.0,
            weldSizeBelowMinimum = weldSizeRefusedMin != null,
            uncheckedChecks = unchecked,
            uncheckedChecksEn = uncheckedEn
        )
    }

    // ===================== تحليل اللحامات المركبة (للوصلات اللامركزية) =====================

    /**
     * تحليل اللحامات المركبة تحت أحمال لامركزية
     * يستخدم التحليل الشعاعي (Vector Analysis) - AISC 360-J2.4
     *
     * عند وجود لحامات متعددة تحت حمل لامركزي:
     *   - يتم تقسيم الحمل إلى مركزي وعزم دوران
     *   - يُحسب الإجهاد الناتج عن كل مكون
     *   - يتم جمع الإجهادات شعاعياً
     *
     * @param appliedForce القوة المطبقة (كيلونيوتن)
     * @param eccentricity اللامركزية (مم) - المسافة بين خط عمل القوة ومركز اللحام
     * @param weldSize حجم اللحام التفريغي (مم)
     * @param weldLength الطول الفعال الكلي لللحام (مم)
     * @param electrodeType نوع القطب
     * @return زوج: (هل آمن؟، الإجهاد المركب الفعلي MPa)
     */
    fun analyzeEccentricWeld(
        appliedForce: Double,
        eccentricity: Double,
        weldSize: Double,
        weldLength: Double,
        electrodeType: ElectrodeType
    ): Pair<Boolean, Double> {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.positive("weldSize", weldSize)
        InputGuard.positive("weldLength", weldLength)
        InputGuard.notNull("electrodeType", electrodeType)

        // إجهاد اللحام المسموح - AISC J2.4
        val fw = PHI_WELD * 0.60 * electrodeType.tensileStrength

        // الحلق الفعال
        val throat = 0.707 * weldSize

        // المساحة الفعالة
        val effectiveArea = throat * weldLength

        // عزم القصور لللحام حول المحور المطلوب
        // لوحظ أن اللحام يعامل كخط (لحام تفريغي)
        val momentOfInertia = weldLength * weldLength * weldLength / 12.0 // I = L³/12

        // تحويل القوة إلى نيوتن
        val forceN = appliedForce * 1000.0

        // الإجهاد المباشر (قص مباشر)
        val directStress = forceN / effectiveArea

        // العزم الدوراني
        val moment = forceN * eccentricity

        // الإجهاد الناتج عن العزم (أقصى إجهاد عند الأطراف)
        // σ = M × c / I حيث c = L/2
        val bendingStress = moment * (weldLength / 2.0) / (throat * momentOfInertia)

        // الإجهاد المركب (جمع شعاعي)
        // هنا نبسط: الإجهاد الكلي ≈ الجذر التربيعي لمجموع المربعات
        val combinedStress = sqrt(directStress * directStress + bendingStress * bendingStress)

        // مقارنة مع الإجهاد المسموح
        return Pair(combinedStress <= fw, combinedStress)
    }

    // ===================== حساب العدد المطلوب من المسامير =====================

    /**
     * حساب الحد الأدنى لعدد المسامير المطلوب
     *
     * @param appliedForce القوة المطبقة (كيلونيوتن)
     * @param capacityPerBolt مقاومة المسمار الواحد (كيلونيوتن)
     * @return العدد الأدنى للمسامير (مُقرب لأعلى)
     */
    fun calculateRequiredBolts(appliedForce: Double, capacityPerBolt: Double): Int {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.positive("capacityPerBolt", capacityPerBolt)
        if (capacityPerBolt <= 0) return Int.MAX_VALUE
        return ceil(appliedForce / capacityPerBolt).toInt()
    }

    // ===================== حساب الطول المطلوب لللحام =====================

    /**
     * حساب الطول الأدنى لللحام التفريغي المطلوب
     *
     * @param appliedForce القوة المطبقة (كيلونيوتن)
     * @param weldSize حجم اللحام (مم)
     * @param electrodeType نوع القطب
     * @return الطول الأدنى لللحام (مم)
     */
    fun calculateRequiredWeldLength(
        appliedForce: Double,
        weldSize: Double,
        electrodeType: ElectrodeType
    ): Double {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.positive("weldSize", weldSize)
        InputGuard.notNull("electrodeType", electrodeType)
        val fw = 0.60 * electrodeType.tensileStrength
        val throat = 0.707 * weldSize

        // φRn = φ × Fw × throat × L
        // L = φRn / (φ × Fw × throat)
        val rn = appliedForce * 1000.0  // التحويل إلى نيوتن
        val requiredLength = rn / (PHI_WELD * fw * throat)

        // يجب ألا يقل الطول عن 4 أضعاف حجم اللحام - AISC J2.2b
        return max(requiredLength, 4.0 * weldSize)
    }

    // ===================== فحص شامل للوصلة (مسامير أو لحام) =====================

    /**
     * فحص شامل لنوع الوصلة (مساميرية أو ملحومة)
     * يُستخدم عند وجود كائن ConnectionType من الكيانات
     *
     * [مرجع: المسامير ECP 205 / AISC 360 الفصل J؛ اللحام ECP 205 LRFD الفصل 9]
     *
     * @param connectionType كائن نوع الوصلة
     * @param appliedShear قوة القص المطبقة (كيلونيوتن)
     * @param appliedTension قوة الشد المطبقة (كيلونيوتن)
     * @param plateThickness سماكة الجزء المتصل (مم)
     * @param fuPlate مقاومة الشد القصوى للوحة (MPa)
     * @param fyPlate إجهاد الخضوع للوحة (MPa)
     * @return خريطة تحتوي على نتائج الفحص
     */
    fun checkConnection(
        connectionType: ConnectionType,
        appliedShear: Double = 0.0,
        appliedTension: Double = 0.0,
        plateThickness: Double = 10.0,
        fuPlate: Double = 400.0,
        fyPlate: Double = 250.0
    ): Map<String, Any> {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.notNull("connectionType", connectionType)
        InputGuard.positive("fuPlate", fuPlate)
        InputGuard.positive("fyPlate", fyPlate)
        val results = mutableMapOf<String, Any>()

        when (connectionType) {
            is ConnectionType.Welded -> {
                // فحص اللحام
                val weldResult = designEcpWeldedConnection(
                    weldType = connectionType.weldType,
                    weldSize = connectionType.weldSize,
                    weldLength = connectionType.weldLength,
                    electrodeType = connectionType.electrodeType,
                    baseMetalFuMpa = fuPlate,
                    appliedForce = max(appliedShear, appliedTension),
                    thinnerPartMm = plateThickness,
                    thickerPartMm = plateThickness
                )
                results["weldResult"] = weldResult
                results["isSafe"] = weldResult.isSafe
            }

            is ConnectionType.Bolted -> {
                // فحص المسامير
                val isDoubleShear = plateThickness > connectionType.boltDiameter * 2
                val boltResult = designBoltedConnection(
                    boltDiameter = connectionType.boltDiameter,
                    boltGrade = connectionType.boltGrade,
                    numberOfBolts = connectionType.numberOfBolts,
                    boltPattern = connectionType.boltPattern,
                    boltConnectionType = connectionType.connectionType,
                    ecpBasis = true,
                    appliedShear = appliedShear,
                    appliedTension = appliedTension,
                    plateThickness = plateThickness,
                    fuPlate = fuPlate,
                    isDoubleShear = isDoubleShear,
                    fyPlate = fyPlate
                )
                results["boltResult"] = boltResult
                results["isSafe"] = boltResult.isSafe
            }

            is ConnectionType.Hybrid -> {
                // فحص وصلة مركبة (لحام + مسامير)
                // فحص اللحام
                val weldResult = designEcpWeldedConnection(
                    weldType = connectionType.welded.weldType,
                    weldSize = connectionType.welded.weldSize,
                    weldLength = connectionType.welded.weldLength,
                    electrodeType = connectionType.welded.electrodeType,
                    baseMetalFuMpa = fuPlate,
                    appliedForce = max(appliedShear, appliedTension) * 0.5,
                    thinnerPartMm = plateThickness,
                    thickerPartMm = plateThickness
                )
                results["weldResult"] = weldResult

                // فحص المسامير
                val boltResult = designBoltedConnection(
                    boltDiameter = connectionType.bolted.boltDiameter,
                    boltGrade = connectionType.bolted.boltGrade,
                    numberOfBolts = connectionType.bolted.numberOfBolts,
                    boltPattern = connectionType.bolted.boltPattern,
                    boltConnectionType = connectionType.bolted.connectionType,
                    ecpBasis = true,
                    appliedShear = appliedShear * 0.5,
                    appliedTension = appliedTension * 0.5,
                    plateThickness = plateThickness,
                    fuPlate = fuPlate,
                    fyPlate = fyPlate
                )
                results["boltResult"] = boltResult

                // الأمان الكلي: كلا الجزأين يجب أن يكونا آمنين
                results["isSafe"] = weldResult.isSafe && boltResult.isSafe
            }

            is ConnectionType.Pressed -> {
                // وصلة بالضغط - فحص بسيط
                val bearingStress = connectionType.pressForce * 1000.0 / connectionType.contactArea
                val isSafe = bearingStress <= fyPlate
                results["isSafe"] = isSafe
                results["bearingStress"] = bearingStress
                results["message"] = if (isSafe) {
                    "✅ وصلة الضغط آمنة - إجهاد التحمل = ${"%.1f".format(bearingStress)} MPa ≤ Fy = $fyPlate MPa"
                } else {
                    "❌ وصلة الضغط غير آمنة - إجهاد التحمل = ${"%.1f".format(bearingStress)} MPa > Fy = $fyPlate MPa"
                }
            }
        }

        return results
    }

    // ===================== جدول سريع: اختيار المسمار المناسب =====================

    /**
     * اختيار المسمار الأنسب بناءً على القوة المطلوبة
     * يُرجع قائمة بالمسامير المُرتبة حسب الكفاءة (السعر/المقاومة)
     *
     * @param requiredCapacity المقاومة المطلوبة (كيلونيوتن)
     * @param isDoubleShear هل القص مزدوج؟
     * @param preferredGrades الدرجات المفضلة (الافتراضي: كل الدرجات)
     * @return قائمة بالخيارات المتاحة مرتبة حسب الكفاءة
     */
    fun selectOptimalBolt(
        requiredCapacity: Double,
        isDoubleShear: Boolean = false,
        preferredGrades: List<BoltGrade> = BoltGrade.entries
    ): List<BoltOption> {
        val options = mutableListOf<BoltOption>()

        // الأقطار القياسية المتاحة
        val standardDiameters = listOf(16.0, 20.0, 22.0, 24.0, 27.0, 30.0)

        for (grade in preferredGrades) {
            for (diameter in standardDiameters) {
                val shearCap = calculateBoltShearCapacity(grade, diameter, isDoubleShear)
                val bearingCap = shearCap * 1.2 // تقريب
                val capacity = min(shearCap, bearingCap)
                val requiredBolts = calculateRequiredBolts(requiredCapacity, capacity)

                options.add(
                    BoltOption(
                        diameter = diameter,
                        grade = grade,
                        capacityPerBolt = capacity,
                        requiredBolts = requiredBolts,
                        totalCapacity = capacity * requiredBolts,
                        efficiency = capacity / getBoltArea(diameter) // مقاومة لكل وحدة مساحة
                    )
                )
            }
        }

        // ترتيب حسب الكفاءة (الأقل عدد مسامير أولاً، ثم الأعلى كفاءة)
        return options.sortedWith(
            compareBy({ it.requiredBolts }, { -it.efficiency })
        )
    }

    /**
     * خيار مسمار واحد للاستخدام في جدول الاختيار
     */
    data class BoltOption(
        val diameter: Double,           // قطر المسمار (مم)
        val grade: BoltGrade,           // درجة المسمار
        val capacityPerBolt: Double,    // مقاومة المسمار الواحد (كيلونيوتن)
        val requiredBolts: Int,         // عدد المسامير المطلوب
        val totalCapacity: Double,      // المقاومة الكلية (كيلونيوتن)
        val efficiency: Double          // الكفاءة (مقاومة / مساحة)
    )
}