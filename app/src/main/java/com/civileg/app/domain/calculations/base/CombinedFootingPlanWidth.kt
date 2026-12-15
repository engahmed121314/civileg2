package com.civileg.app.domain.calculations.base

import kotlin.math.ceil
import kotlin.math.max

/**
 * The plan width of a combined footing answers to two separate requirements, and only the first one is a bearing check.
 *
 *  1. The bearing area, A = P / q_allow, spread over the footing length.
 *  2. The column and its punching critical section. The transverse strip cantilevers (B - c) / 2 each side of the
 *     column face, and the critical section for punching lies d / 2 from that face (ACI 318M-14 22.6.4.1 takes it
 *     there, as ECP 203-2025 4-46 and SBC 304-CR-2018 22.6.4.1 do for their own engines). A width below c + d puts
 *     that section outside the footing, where both side edges clip it.
 *
 * **Column plus effective depth is an engineering choice, not a code requirement.** No clause of ACI 318, ECP 203 or
 * SBC 304 sets a minimum footing width. What the floor does is keep the critical section the engine already checks
 * inside the concrete, so that the perimeter it uses is the perimeter the footing has. It is applied as a sizing with
 * a stated reason, the way ECP 203-2025 6-7-1 item 5 raises the thickness, and the result says so in the note it adds.
 *
 * Where this is applied, and where it deliberately is not:
 *
 *  - `ACIFooting.designCombinedFooting` - applied. Its `checkPunchingShear` takes no edge distances (fcu, column
 *    width, column depth, effective depth, force, load combination) and hardcodes alpha_s = 40, the interior case, so
 *    it cannot see this geometry and cannot refuse it. Sizing the width is the only way the check it runs describes
 *    the footing it designed.
 *  - `ECPCombinedFooting` - **not applied.** That engine already returns `assessed = false` with a refusal when the
 *    side margin is below d / 2, naming column + d as the width the section needs and saying the design stops rather
 *    than issuing a footing whose punching was not checked. A refusal is the established behaviour on that path and
 *    widening the footing underneath it would replace a stated stop with a silent resize.
 *  - `SBCFooting` - **not applied**, pending a test. Its `checkPunchingShear` carries an equivalent refusal ("cut by
 *    more than one footing edge"), but with the same six-parameter signature as the other two, so whether the combined
 *    path actually reaches that refusal is a question for a test rather than for a reading of the signature.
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
                "${columnPlusDepthMm.toInt()} mm against ${bearingWidthMm.toInt()} mm from the bearing area. " +
                "Column plus effective depth is an engineering choice that keeps the critical section at d/2 from " +
                "the column face inside the footing, not a code requirement: no clause sets a minimum footing width."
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
