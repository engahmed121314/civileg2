// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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
