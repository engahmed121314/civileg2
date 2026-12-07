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
    /**
     * The limit on the additional deflection after the non-structural elements are installed, in mm.
     *
     * [finishesDeflectionSensitiveElements] is the project's answer to whether those elements are affected by
     * deflection. Codes that print one limit for this item ignore it; ECP prints two, and a null there means the
     * project has not said which, so the implementation refuses instead of choosing a branch. It is a parameter
     * and not a property of the engine: an engine whose answer depends on what was set on it earlier is state
     * that the page has to remember to set, and the refusal is cheaper to notice than a stale branch.
     */
    fun getDeflectionLimit(span: Double, finishesDeflectionSensitiveElements: Boolean? = null): Double  // mm
}
