package com.civileg.app.domain.plan2d

import com.civileg.app.domain.calculations.utils.CalculatorEngine

/**
 * The flags the plan puts on an element: a check that is close to its limit, steel that is heavy for the
 * concrete it sits in, or a load that is large for the section carrying it.
 *
 * Every flag is a comparison of two numbers the design already produced, with its threshold stated here and
 * printed beside the mark on the page. Nothing is inferred from a model the page does not have: there is no
 * settlement flag, because settlement needs a soil model and the plan holds an allowable bearing pressure,
 * which is not one. A page that implied settlement from a bearing pressure would be inventing a judgement.
 */
object PlanElementReport {

    enum class Risk { LOW_SAFETY, HIGH_STEEL, HIGH_LOAD }

    /** A check at or above this share of its capacity is marked: the margin is thin, not the design wrong. */
    const val SAFETY_ALERT_RATIO: Double = 0.90

    /** Steel above this per cubic metre of concrete is marked: it is where a section gets hard to build. */
    const val STEEL_ALERT_KG_PER_M3: Double = 150.0

    /** A factored load above this share of fcu on the gross section is marked: the section is working hard. */
    const val LOAD_ALERT_SHARE_OF_FCU: Double = 0.30

    /**
     * The highest of the ratios a column design reported: axial against axial capacity, and each moment against its
     * capacity. Null when none of them could be formed - a ratio that was never formed is not zero.
     *
     * A column result carries no ratio of its own, so every page that draws a column would have to form one. It lives
     * here so they form the same one: a page with its own copy prints the axial term alone on one sheet and the max of
     * three on the other, and the same column then shows two numbers.
     */
    fun columnUtilization(r: CalculatorEngine.ColumnResult): Double? {
        val ratios = ArrayList<Double>(3)
        if (r.axialCapacity > 0.0) ratios += r.appliedAxial / r.axialCapacity
        if (r.mxCapacity > 0.0) ratios += r.mx / r.mxCapacity
        if (r.myCapacity > 0.0) ratios += r.my / r.myCapacity
        return ratios.maxOrNull()
    }

    /** Steel per cubic metre, or null when there is no concrete to divide by. */
    fun steelPerM3(steelKg: Double, concreteM3: Double): Double? =
        if (concreteM3 > 0.0) steelKg / concreteM3 else null

    /** The factored load as a share of fcu over the gross section, or null when the section is not known. */
    fun loadShareOfFcu(puKn: Double, widthMm: Double, depthMm: Double, fcuMpa: Double): Double? {
        val areaMm2 = widthMm * depthMm
        if (areaMm2 <= 0.0 || fcuMpa <= 0.0) return null
        return puKn * 1000.0 / (areaMm2 * fcuMpa)
    }

    /**
     * The flags for one element, each only when its number exists: a null ratio or a null share produces no
     * flag rather than a flag computed from zero.
     */
    fun risks(utilization: Double?, steelKgPerM3: Double?, loadShareOfFcu: Double?): List<Risk> {
        val out = ArrayList<Risk>(3)
        if (utilization != null && utilization >= SAFETY_ALERT_RATIO) out += Risk.LOW_SAFETY
        if (steelKgPerM3 != null && steelKgPerM3 >= STEEL_ALERT_KG_PER_M3) out += Risk.HIGH_STEEL
        if (loadShareOfFcu != null && loadShareOfFcu >= LOAD_ALERT_SHARE_OF_FCU) out += Risk.HIGH_LOAD
        return out
    }
}
