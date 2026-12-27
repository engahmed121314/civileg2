// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

/**
 * Formwork area of a waffle slab: the concrete in contact with formwork.
 *
 * On a waffle that is the void soffit plus the two faces of every rib in both directions. Per square metre of plan it
 * comes to 1 + 4 x ribDepth / ribSpacing: one square metre of soffit, plus two rib faces per metre in each of the two
 * directions, each face ribDepth high and one rib per ribSpacing. Rib depth and spacing are entered in millimetres, so
 * the ratio is dimensionless and the result is m2 of formwork per m2 of plan.
 *
 * Waffle pans and edge forms are not in it. They are hired and measured separately, and folding them in would put a
 * hire cost inside a concrete-contact area where nobody could see it.
 *
 * This arithmetic lives here once and is called by the ECP advanced slab page, the ACI advanced slab page and the SBC
 * waffle review, so the three cannot drift apart the way a soffit-only figure and a bare 1.5 multiplier did.
 */
object WaffleFormwork {

    /** m2 of formwork per m2 of plan. Zero when the rib geometry is incomplete, which [note] says out loud. */
    fun perM2(ribDepthMm: Double, ribSpacingMm: Double): Double =
        if (ribDepthMm > 0.0 && ribSpacingMm > 0.0) 1.0 + 4.0 * ribDepthMm / ribSpacingMm else 0.0

    /**
     * Formwork over a panel entered in metres: soffit plus rib sides. Zero when the rib geometry is incomplete, so a
     * caller that treats zero as "no area formed" stays right, and [note] carries the reason.
     */
    fun areaM2(shortSpanM: Double, longSpanM: Double, ribDepthMm: Double, ribSpacingMm: Double): Double =
        shortSpanM * longSpanM * perM2(ribDepthMm, ribSpacingMm)

    /**
     * The sentence the engineer reads: what the number includes, the formula with the entered numbers, the working, and
     * what stays out. The numbers are visible so the figure can be checked by hand.
     */
    fun note(shortSpanM: Double, longSpanM: Double, ribDepthMm: Double, ribSpacingMm: Double): String {
        if (ribDepthMm <= 0.0 || ribSpacingMm <= 0.0) {
            return "Formwork: the rib geometry is incomplete (rib depth %.0f mm, ribs %.0f mm c/c), so no area is formed. " +
                "Waffle pans and edge forms are not included.".format(ribDepthMm, ribSpacingMm)
        }
        val planM2 = shortSpanM * longSpanM
        val perM2 = perM2(ribDepthMm, ribSpacingMm)
        return ("Formwork: soffit plus the two faces of every rib in both directions, 1 + 4 x %.0f/%.0f = %.2f m2 per " +
            "m2 of plan, over %.2f x %.2f = %.2f m2 of plan, so %.2f m2. Waffle pans and edge forms are not included.")
            .format(ribDepthMm, ribSpacingMm, perM2, shortSpanM, longSpanM, planM2, planM2 * perM2)
    }
}
