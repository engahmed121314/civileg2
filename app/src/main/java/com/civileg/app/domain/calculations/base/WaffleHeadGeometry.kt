// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

/**
 * The solid head a waffle drawing draws, from the head the design stamped and, when nothing was stamped, from the rib
 * grid the drawing itself holds.
 *
 * The drawing applied a 400 mm floor to both branches. That is a floor on a fallback, and on a stamped head it is the
 * page overruling the design: the engine's head is the solid edge its void layout leaves (WaffleBeamDesign.Layout.xxMm,
 * whose stated minimum is 250 mm), so a design that stamped 250 was drawn at 400 - a member the engineer never
 * designed, drawn to a minimum no clause states. The floor now applies to the fallback only.
 *
 * The panel bound is a drawing bound, not a design one: a head larger than the panel cannot be drawn on the panel, so
 * it is clamped, and the clamped value is what the drawing shows.
 */
object WaffleHeadGeometry {

    /** The floor on a head the drawing had to derive. It is a layout minimum, not a clause value. */
    const val MIN_DERIVED_HEAD_MM = 400.0

    /** The share of the shorter panel side a drawn head may take before the drawing is clamped. */
    const val MAX_HEAD_SHARE_OF_PANEL = 0.45

    /**
     * @param stampedHeadMm the head the design ran with, mm; 0 or less when the caller has none
     * @param ribSpacingMm centre-to-centre rib spacing, mm
     * @param ribWidthMm rib width, mm
     * @param lxMm,lyMm the panel the head is drawn on, mm
     */
    fun headMm(stampedHeadMm: Double, ribSpacingMm: Double, ribWidthMm: Double, lxMm: Double, lyMm: Double): Double {
        val panelBound = minOf(lxMm, lyMm) * MAX_HEAD_SHARE_OF_PANEL
        if (stampedHeadMm > 0.0) return if (panelBound > 0.0) minOf(stampedHeadMm, panelBound) else stampedHeadMm
        val derived = ribSpacingMm + ribWidthMm
        val floored = maxOf(derived, MIN_DERIVED_HEAD_MM)
        return if (panelBound > 0.0) minOf(floored, panelBound) else floored
    }
}
