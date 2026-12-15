package com.civileg.app.domain.calculations.base

import kotlin.math.ceil
import kotlin.math.max

/**
 * The plan width of a combined footing answers to two separate requirements, and only the first one is a bearing check.
 *
 *  1. The bearing area, A = P / q_allow, spread over the footing length.
 *  2. The column and its punching critical section. The transverse strip cantilevers (B - c) / 2 each side of the
 *     column face, and the critical section for punching lies d / 2 from that face (ECP 203-2025 4-46, ACI 318M-14
 *     22.6.4.1 and SBC 304-CR-2018 22.6.4.1 all take it at d / 2). A width below c + d puts that section outside the
 *     footing, where both side edges clip it.
 *
 * A perimeter clipped by both side edges is not a case any of the three codes tabulates: they give the interior
 * perimeter, and reach one free edge through alpha_s. None of this app's combined engines assesses the two-edge case,
 * and a width below c + d also leaves the transverse cantilever shorter than the cover layer, so the bars that pass the
 * column face have nowhere to sit. The width is therefore the larger of the two requirements, rounded up to the 50 mm
 * step the engines size on, and the result says which requirement set it.
 *
 * No code clause sets a minimum footing width. The second requirement is the geometry of the critical section the
 * engines already check, not an invented allowance, and it is applied as a sizing with a stated reason, the same way
 * ECP 203-2025 6-7-1 item 5 raises the thickness.
 */
object CombinedFootingPlanWidth {

    /** The step the combined engines round their plan dimensions up to, mm. */
    const val STEP_MM: Double = 50.0

    data class Sizing(
        /** The plan width the design uses, mm. */
        val widthMm: Double,
        /** The width the bearing area alone asks for, mm. */
        val bearingWidthMm: Double,
        /** Column width plus effective depth, mm: the floor the punching critical section sets. */
        val columnPlusDepthMm: Double,
        val widestColumnMm: Double,
        val effectiveDepthMm: Double
    ) {
        /** True when the column and its critical section, not the bearing area, set the width. */
        val governedByColumnPlusDepth: Boolean get() = widthMm > bearingWidthMm + 1e-6

        /** The sentence the result carries when the geometry set the width; a reader needs both numbers to see why. */
        fun note(): String =
            "Plan width ${widthMm.toInt()} mm is set by the column, not by the bearing area: the widest column " +
                "${widestColumnMm.toInt()} mm plus the effective depth ${effectiveDepthMm.toInt()} mm is " +
                "${columnPlusDepthMm.toInt()} mm against ${bearingWidthMm.toInt()} mm from the bearing area, so the " +
                "critical section at d/2 from the column face stays inside the footing. A perimeter clipped by both " +
                "side edges is not a case the code tabulates and this engine does not assess it."
    }

    /**
     * @param bearingWidthMm the width from the bearing area, already rounded by the caller
     * @param widestColumnMm the wider of the two columns across the width, mm
     * @param effectiveDepthMm d = h - cover - bar / 2, mm
     */
    fun size(bearingWidthMm: Double, widestColumnMm: Double, effectiveDepthMm: Double): Sizing {
        val columnPlusDepth = widestColumnMm + effectiveDepthMm
        val roundedFloor = ceil(columnPlusDepth / STEP_MM) * STEP_MM
        return Sizing(
            widthMm = max(bearingWidthMm, roundedFloor),
            bearingWidthMm = bearingWidthMm,
            columnPlusDepthMm = columnPlusDepth,
            widestColumnMm = widestColumnMm,
            effectiveDepthMm = effectiveDepthMm
        )
    }
}
