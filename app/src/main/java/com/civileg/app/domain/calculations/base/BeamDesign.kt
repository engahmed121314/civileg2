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
        // MPa - إجهاد الخضوع الفعلي للصلب. Required, with no default: a default here is a steel grade nobody entered
        // reaching the span/depth factor (0.4 + fy/700). 360 was the ECP grade and 420 the ACI baseline, so either
        // value fabricated a number for the other codes' beams; the caller must say which grade it is grading.
        fy: Double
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

    /**
     * Side (skin) reinforcement for this section, or the reason none is issued.
     *
     * Each code prints its own depth threshold, its own extent, its own spacing cap and its own area rule, and this
     * answer comes from the clause that code prints, never from another code's clause. A code that asks for bars but
     * needs a printed number the caller has not computed answers [SideReinforcementAnswer.NotIssued] and says which
     * number is missing, rather than spacing bars at a number nobody printed.
     *
     * @param crackSpacingLimitMm the code's own crack-control spacing cap for bonded longitudinal bars, when its side
     *   bar clause defers to it. Null when the caller has not computed it.
     */
    fun sideReinforcement(
        width: Double,
        totalDepth: Double,
        effectiveDepth: Double,
        tensionSteelArea: Double,
        crackSpacingLimitMm: Double?
    ): SideReinforcementAnswer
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
 * Side (skin) reinforcement for a deep beam, as one code prints it.
 *
 * Every number here is either printed by [clause] or is an app decision named in [basisNote]. The page prints
 * [basisNote] beside the bars, so a reader can tell which number came from the code and which the app chose where the
 * code is silent.
 */
data class SideReinforcement(
    /** Bars on ONE side face. The same count goes on the other face. */
    val barsPerFace: Int,
    val diameterMm: Int,
    /** Centre-to-centre spacing along the face. */
    val spacingMm: Double,
    /** The length of side face the bars are spread over, measured from the tension face. */
    val extentMm: Double,
    /** Steel area on one face. */
    val areaPerFaceMm2: Double,
    /** Clause and item this answer comes from. */
    val clause: String,
    /** What the clause fixes, and what the app decided where the clause is silent. */
    val basisNote: String
) {
    val areaBothFacesMm2: Double get() = 2.0 * areaPerFaceMm2
}

/**
 * The answer to [BeamDesign.sideReinforcement]. Four states, because "no bars are required", "bars are required but a
 * printed number is missing" and "nobody asked the code" must not look the same on a page.
 */
sealed class SideReinforcementAnswer {
    /**
     * The code asks for no side reinforcement at this depth. It carries the clause that exempts the beam: a verdict
     * without its clause is one a reader can only trust or doubt.
     */
    data class NoneRequired(val clause: String, val basisNote: String) : SideReinforcementAnswer()

    /** The code asks for side bars and these are they. */
    data class Issued(val bars: SideReinforcement) : SideReinforcementAnswer()

    /** The code asks for side bars, but a printed input is missing, so no number is issued. */
    data class NotIssued(val reason: String) : SideReinforcementAnswer()
}
