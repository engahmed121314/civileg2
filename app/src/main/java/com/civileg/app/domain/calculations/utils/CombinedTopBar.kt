// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

/**
 * Length of the top (hogging) longitudinal bars of a combined footing.
 *
 * Rule (no cut-off is computed anywhere, so no bar is shortened):
 *  - Bars run the full footing length from cover to cover, one hook at ONE end, hooks alternating from bar to bar:
 *    (figure of As top over the full length) (Arabic note on a single hook,
 *    alternating sides) and (combined footing example, top 7 phi 16 /m' drawn cover to cover with one hook).
 *  - Hook = 90 degree bend with a tail of 12 phi: ECP 203 Table 4-7, shape 3 "L" (the scan prints the tail label as "12D",
 *    read here as 12 phi, the same 12 db as SBC 304-CR Table 25.3.1). The hook leg runs down the section, so it must fit in t - 2 cover.
 *  Not included: the bend (arc) allowance. The books give no formula for it.
 */
object CombinedTopBar {
    const val HOOK_TAIL_FACTOR = 12.0
    const val SOURCE = "Cover to cover, one 90 deg hook per bar (12 phi tail): the design reference; ECP 203 Table 4-7 (hook), cut length excludes the bend arc"
    /** Plain statement printed next to every top-bar length. No source in the references held gives a bend allowance (Table 4-7 gives only the bend diameter D). */
    const val BEND_NOTE = "Cut length excludes the bend arc: not a fabrication length"
    const val SHORT = "the design reference, ECP 203 Table 4-7"
    const val SOURCE_NO_HOOK = "Cover to cover, straight length (hook does not fit in t - 2 cover): the design reference; hook not included"

    /** Straight length, cover to cover, mm. */
    fun straightMm(footingLengthMm: Double, coverMm: Double): Double = (footingLengthMm - 2.0 * coverMm).coerceAtLeast(0.0)

    /** Tail of the single hook, mm; 0 when it does not fit between the cover layers of the section. */
    fun hookMm(barDiaMm: Double, thicknessMm: Double, coverMm: Double): Double {
        val tail = HOOK_TAIL_FACTOR * barDiaMm
        return if (tail <= thicknessMm - 2.0 * coverMm) tail else 0.0
    }

    /** Cutting length per bar, mm: straight + one hook tail. */
    fun barLengthMm(footingLengthMm: Double, thicknessMm: Double, coverMm: Double, barDiaMm: Double): Double =
        straightMm(footingLengthMm, coverMm) + hookMm(barDiaMm, thicknessMm, coverMm)

    fun source(barDiaMm: Double, thicknessMm: Double, coverMm: Double): String =
        if (hookMm(barDiaMm, thicknessMm, coverMm) > 0.0) SOURCE else SOURCE_NO_HOOK

    /** ECP 203 Table 4-7: the coefficient a hook/bend end shape puts on Eq [4-66]. */
    const val HOOK_ALPHA = 0.75

    data class Anchorage(
        val availableMm: Double,
        val requiredMm: Double,
        val formulaMm: Double,
        val minimumMm: Double,
        val satisfied: Boolean
    ) {
        /** Which of the two the required length is: the formula at the hook coefficient, or the ECP minimum. */
        val governing: String
            get() = if (minimumMm >= formulaMm) "the ECP minimum" else "Eq 4-66 at the hook coefficient 0.75"

        /** One line for a sheet or a report: the basis, the two numbers and the verdict. */
        fun line(): String =
            "Top mat anchorage ${if (satisfied) "OK" else "SHORT"}: $availableMm mm available against " +
                "$requiredMm mm required ($governing); ECP 203 Table 4-7 hook coefficient 0.75 on Eq 4-66, " +
                "measured from the column face to the bar end"
    }

    /**
     * Whether the top mat's anchorage at a column is satisfied, and which side governs.
     *
     * The bar's end is at the cover line beyond the column, so the length it anchors over is the projection from the
     * column face to that end - the drawing's own geometry, not a new input. What it needs is ECP 203's tension
     * development length at the hook coefficient: Eq [4-66] with alpha 0.75 for a hook/bend end shape (Table 4-7),
     * which is how ECP credits a hook - by shortening the required length, not by a separate hooked-bar formula. The
     * ECP minimum for a ribbed bar still applies and is not reduced by the hook.
     *
     * ACI 25.4.3 is deliberately not used here: an ACI number beside an ECP tail is two codes on one line. The ACI
     * hooked length belongs where the design code is ACI or SBC.
     */
    fun anchorage(
        availableMm: Double, fcuMpa: Double, fyMpa: Double, barDiaMm: Double,
        topBarWithMoreThan300mmBelow: Boolean = true
    ): Anchorage {
        val required = com.civileg.app.domain.calculations.beam.RcDevelopmentLength.ecpTension(
            fcuMpa = fcuMpa, fyMpa = fyMpa, dbMm = barDiaMm,
            topBarWithMoreThan300mmBelow = topBarWithMoreThan300mmBelow,
            endShapeAlpha = HOOK_ALPHA
        )
        return Anchorage(
            availableMm = availableMm,
            requiredMm = required.length,
            formulaMm = required.formulaLength,
            minimumMm = required.minimum,
            satisfied = availableMm >= required.length
        )
    }
}
