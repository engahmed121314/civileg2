package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.*

/**
 * واجهة موحدة لتصميم الكمرات حسب أي كود إنشائي
 * تغطي: الانحناء، القص، الالتواء، والانحراف
 */
interface BeamDesign {
    
    /**
     * حساب التسليح المطلوب للانحناء
     * @return نتيجة التسليح مع حالة الأمان
     */
    fun calculateFlexureReinforcement(
        fcu: Double,              // MPa - مقاومة الخرسانة
        fy: Double,               // MPa - إجهاد خضوع الحديد
        width: Double,            // mm - عرض الكمرة
        effectiveDepth: Double,   // mm - العمق الفعال (d)
        totalDepth: Double,       // mm - العمق الكلي (h)
        designMoment: Double,     // kN.m - عزم التصميم
        loadCombination: LoadCombination
    ): ReinforcementResult

    /**
     * حساب تسليح القص (الكانات)
     */
    fun calculateShearReinforcement(
        fcu: Double,
        fy: Double,
        width: Double,
        effectiveDepth: Double,
        designShear: Double,      // kN - قوة القص للتصميم
        axialLoad: Double,        // kN - الحمل المحوري إن وجد
        loadCombination: LoadCombination
    ): ShearReinforcementResult

    /**
     * التحقق من حد الانحراف المسموح
     * @return نسبة الانحراف الفعلي إلى المسموح
     */
    fun checkDeflection(
        span: Double,             // m - بحر الكمرة
        totalDepth: Double,       // mm - عمق الكمرة
        reinforcementRatio: Double, // نسبة التسليح
        supportCondition: SupportCondition,
        fy: Double = 360.0        // MPa - إجهاد الخضوع الفعلي للصلب (ECP 203 §6-3-1 يستخدمه في معامل التعديل)
    ): DeflectionCheckResult

    /**
     * حساب طول التثبيت (Development Length)
     */
    fun calculateDevelopmentLength(
        barDiameter: Double,      // mm
        fy: Double,               // MPa
        fcu: Double,              // MPa
        barLocation: BarLocation, // موقع السيخ (علوي/سفلي)
        coating: CoatingType      // نوع طلاء الحديد
    ): Double

    // حدود الكود
    fun getMinReinforcementRatio(): Double
    fun getMaxReinforcementRatio(): Double
    fun getMinShearReinforcementRatio(): Double
    fun getMaxShearSpacing(): Double
    fun getMinCover(): Double
    fun getDeflectionLimit(span: Double): Double  // mm
}

/**
 * The beam steel quantity this app issues: the designed bar areas x the span, plus the designed stirrups at one
 * uniform spacing with a flat hook allowance. It is a take-off from the designed bars, but it is not the bar
 * schedule total: no beam bar schedule is issued (cutting lengths have no verified code basis), and the weight
 * carries no anchorage, laps or bends.
 */
object BeamSteelBasis {
    /**
     * The sentence the page, the BOQ row and the report print beside the number, so the basis travels with it.
     *
     * The stirrup hook used to be a flat 100 mm with no clause behind it. The sentence now names the printed rule the
     * hook comes from: two tails per stirrup, each max(6db, 75 mm), SBC 304-CR Table 25.3.2 - the table the stirrup cut
     * in Detailing.stirrupCut reads its extension from.
     */
    val NOTE: String = "designed bars x span plus stirrups at one spacing with two hook tails per stirrup, each " +
        "max(6db, 75 mm) (SBC 304-CR Table 25.3.2), not a take-off from the bar schedule (no beam bar schedule is " +
        "issued; no anchorage, laps or bends; full-span top steel)"
}

/**
 * The 50 mm floor the engine puts under stirrup spacing: this app's own, and kept on purpose.
 *
 * No code this app holds sets a minimum stirrup spacing. The number predates any read of one, and it is kept rather
 * than deleted because a floor on spacing is a ceiling on steel: it puts more stirrups into a member than the demand
 * asks for, never fewer. Deleting it would trade a safety margin for a quantity.
 *
 * What was wrong with it was never the number - it was that nothing said where the number came from, so the floor read
 * as a provision the code had produced. [NOTE] says otherwise on the page, and this comment exists so that a reader
 * who finds a 50 mm floor with no clause does not delete it in a tidy-up: keeping it is a choice.
 */
object StirrupSpacingFloor {
    /** mm. This app's buildability floor, not a code requirement. */
    const val MM: Double = 50.0

    /**
     * The sentence the beam page and the advanced page print beside the spacing: what is not checked, what the floor
     * is, and the check the code does imply but this app cannot perform.
     */
    val NOTE: String = "not checked against a code minimum spacing: no code this app holds sets one. The 50 mm floor " +
        "applied here is this app's own buildability floor, not a code requirement, and the check the code does " +
        "imply - the clear distance between bars (ECP 203-2025 7-3-3-1), which turns on the largest nominal " +
        "aggregate size this app does not ask for - is not performed"

    /**
     * The same statement for a drawing, where the reader is a builder: one line in the notes block, no clause and no
     * aggregate discussion. A paragraph on a sheet is the kind of note that gets skipped whole.
     */
    val SHEET_NOTE: List<String> = listOf(
        "Stirrup spacing: the 50 mm floor is this app's own, not a code minimum; buildability and vibration were not checked"
    )
}
