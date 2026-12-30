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
        span: Double,               // mm
        supportCondition: SupportCondition,
        fy: Double,
        /** The slab thickness the design actually uses, in mm. Without it the check has nothing to compare the
         *  table minimum against, and every implementation used to fill it in with a number of its own. */
        providedThickness: Double,
        isTwoWay: Boolean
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
    val longDirectionTop: SlabDesignResult? = null,
    /** The moment the engine actually designed the bottom (positive) strip for, kN.m/m. Null when the engine does
     *  not report it; a caller that prints a moment must prefer this over recomputing one from the coefficients,
     *  because a recomputed moment is a second calculation that can disagree with the design (ECP scales the
     *  positive coefficient by that direction's span, ACI/SBC by the short span in both directions). */
    val designedMomentShort: Double? = null,
    val designedMomentLong: Double? = null,
    /** Method 1 (SBC Appendix B) reads TABLE B1 for the middle strip and takes the column strip as two-thirds of
     *  it (B.2.5.1), so a direction carries two moments and each has to be printed with the strip it belongs to.
     *  Null where the method does not split the strips. */
    val middleStripMomentShort: Double? = null,
    val columnStripMomentShort: Double? = null,
    val middleStripMomentLong: Double? = null,
    val columnStripMomentLong: Double? = null,
    /** One line per printed row of the method's arithmetic: case, m, coefficients, both strip moments, and what the
     *  page's inputs could not supply. These reach the page through the code notes of the two directions. */
    val momentBasis: List<String> = emptyList()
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
    /** Not computed by the thickness check. The table minimum in the three codes is a thickness rule, not a
     *  deflection calculation, and checkSlabThickness runs none, so this carries NaN instead of a plausible
     *  number. A caller that needs the ratio has to compute the deflection and fill it in. */
    val deflectionRatio: Double,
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
