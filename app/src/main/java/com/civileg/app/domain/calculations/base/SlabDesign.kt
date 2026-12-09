package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.*

/**
 * واجهة موحدة لتصميم البلاطات حسب أي كود إنشائي
 * تغطي: البلاطات ذات الاتجاه الواحد والاتجاهين، والتحقق من السمك
 */
interface SlabDesign {
    
    /**
     * تصميم البلاطة ذات الاتجاه الواحد
     */
    fun designOneWaySlab(
        fcu: Double,
        fy: Double,
        slabThickness: Double,      // mm
        clearSpan: Double,          // mm
        designMoment: Double,       // kN.m/m
        designShear: Double,        // kN/m
        loadCombination: LoadCombination
    ): SlabDesignResult

    /**
     * تصميم البلاطة ذات الاتجاهين (باستخدام معاملات العزم)
     */
    fun designTwoWaySlab(
        fcu: Double,
        fy: Double,
        slabThickness: Double,
        shortSpan: Double,          // mm
        longSpan: Double,           // mm
        supportConditions: SlabSupportConditions,
        totalLoad: Double,          // kN/m²
        loadCombination: LoadCombination
    ): TwoWaySlabResult

    /**
     * التحقق من سمك البلاطة للانحراف والقص
     */
    fun checkSlabThickness(
        span: Double,               // mm, the clear span for a strip and the longer clear span for a two-way panel
        supportCondition: SupportCondition,
        fy: Double,
        isTwoWay: Boolean,
        providedThickness: Double   // mm, the thickness the user entered; required, because a check that compares
                                    // the minimum with itself reports a pass by construction
    ): ThicknessCheckResult

    // حدود الكود
    fun getMinSlabThickness(span: Double, supportCondition: SupportCondition): Double
    fun getMinReinforcementRatio(): Double
    fun getMaxBarSpacing(): Double
    fun getMinCover(): Double
}

// نتيجة البلاطة ذات الاتجاهين
data class TwoWaySlabResult(
    val shortDirection: SlabDesignResult,
    val longDirection: SlabDesignResult,
    val momentCoefficients: MomentCoefficients,
    val isSafe: Boolean,
    /** Top steel for the negative support moments (ECP 203-2025 Eqs 6-7b/c give
     * ±M at continuous edges); null when the direction has no
     * continuous edge. */
    val shortDirectionTop: SlabDesignResult? = null,
    val longDirectionTop: SlabDesignResult? = null
)

data class MomentCoefficients(
    val negativeShort: Double,   // عزم سالب في الاتجاه القصير
    val positiveShort: Double,   // عزم موجب في الاتجاه القصير
    val negativeLong: Double,
    val positiveLong: Double
)

data class ThicknessCheckResult(
    val requiredThickness: Double,
    val providedThickness: Double,
    val isSafe: Boolean,
    /** actual / allowable deflection. NULL unless a deflection was actually computed, which no engine does here:
     *  it used to carry 0.8, a number with no derivation. Absent, not a placeholder. */
    val deflectionRatio: Double? = null,
    /** The table row and basis the required thickness came from, plus both numbers, so the row is never anonymous. */
    val recommendation: String
)

/**
 * The slab steel quantity this app issues. A solid or hordi panel is priced on the provided area per metre x the
 * panel area at the designed spacing, which is a take-off from the designed bars but not the bar schedule total:
 * the panel figure deducts no cover and carries no laps or trims, and the schedule on this page cuts the bars to
 * the panel less the cover. A waffle result carries no steel weight at all, so it is priced on nothing and the row
 * says so.
 */
object SlabSteelBasis {
    /** Solid and hordi panels. */
    val NOTE: String = "designed bars x panel area at the designed spacing, not the bar schedule total " +
        "(no cover deduction, laps or trims)"
    /** Waffle: the engine computes no steel weight, so no number is printed. */
    val NOTE_NONE: String = "no steel quantity is issued (the waffle engine computes no steel weight)"
}
