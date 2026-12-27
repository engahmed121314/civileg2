// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

/**
 * The formwork area of one member, measured from the member's own dimensions.
 *
 * Two outcomes and no third: a measured area, or a statement that there is nothing to measure.
 * There is deliberately no factor here that turns a stored concrete volume into an area. Until
 * 15 December 2026 the project BOQ row did exactly that, with one constant per member type, and the
 * arithmetic is in the history rather than in this file: a 300 x 300 mm column over 3000 mm, whose
 * four faces are 3.6 m2, printed 1671 m2; a slab with no panel dimensions printed 6.67 m2 whatever
 * its size; a tank multiplied its stored volume by 500. The rate the user enters is per square
 * metre, so that figure was money, and a row of it read as a take-off.
 *
 * The four measurements below are the arithmetic the BOQ already used whenever a saved design did
 * carry dimensions, with one correction: the column path divided the height by 1000 and then the
 * product by 1e6, so it printed a thousandth of the four faces (0.0036 m2 for the column in the
 * test, which is 3.6 m2). Both errors are gone, and the invented fallback with them.
 */
object FormworkTakeoff {

    sealed class Quantity {
        /** Square metres measured from the member's dimensions. */
        data class Measured(val areaM2: Double) : Quantity()

        /** No dimensions on the saved design: the row says so and prints no area. */
        data class NotAvailable(val reason: String) : Quantity()
    }

    /** The sentence a row prints in place of an area when the saved design carries no dimensions. */
    const val NO_DIMENSIONS: String =
        "no formwork quantity is issued (the saved design carries no dimensions to measure it from)"

    /** Slab soffit: the panel it covers. Both spans in metres. */
    fun slabSoffit(lxM: Double, lyM: Double): Quantity =
        if (lxM > 0.0 && lyM > 0.0 && lxM.isFinite() && lyM.isFinite()) Quantity.Measured(lxM * lyM)
        else Quantity.NotAvailable(NO_DIMENSIONS)

    /** Column, four faces: 2 (b + d) h. The section and the height in millimetres. */
    fun columnFaces(widthMm: Double, depthMm: Double, heightMm: Double): Quantity =
        if (widthMm > 0.0 && depthMm > 0.0 && heightMm > 0.0)
            Quantity.Measured(2.0 * (widthMm + depthMm) * heightMm / 1_000_000.0)
        else Quantity.NotAvailable(NO_DIMENSIONS)

    /**
     * The member length a column's own stored volume and section imply: V / (b d), in millimetres.
     *
     * The engine's column volume IS b d L, with L the member length it used (CalculatorEngine's grossArea x memberLengthMm
     * over 1e9), so dividing the stored volume by the section it stored beside it recovers that same length. This is an
     * inversion of the engine's own identity, not a factor turning a volume into an area: the area below is still measured
     * from the section and the length, and a design whose volume or section is missing answers 0 and gets no area.
     *
     * Why it is needed: a saved column carries no height of its own, so before this the four faces of every saved column
     * were NOT AVAILABLE. An inclined column's L is the length along its axis, which is what the volume was built from, so
     * the inversion recovers the axis length rather than the vertical clear height, and that is the length the formwork
     * follows.
     */
    fun columnLengthFromItsOwnVolume(volumeM3: Double, widthMm: Double, depthMm: Double): Double =
        if (volumeM3 > 0.0 && widthMm > 0.0 && depthMm > 0.0)
            volumeM3 * 1_000_000_000.0 / (widthMm * depthMm)
        else 0.0

    /** Beam, two sides and the soffit: (2 h + b) L. The section in millimetres, the span in metres. */
    fun beamSidesAndSoffit(widthMm: Double, depthMm: Double, spanM: Double): Quantity =
        if (widthMm > 0.0 && depthMm > 0.0 && spanM > 0.0)
            Quantity.Measured((2.0 * depthMm + widthMm) / 1000.0 * spanM)
        else Quantity.NotAvailable(NO_DIMENSIONS)

    /** Footing, four sides and the bottom: 2 (l + w) t + l w. All three in millimetres. */
    fun footingSidesAndBottom(lengthMm: Double, widthMm: Double, thicknessMm: Double): Quantity =
        if (lengthMm > 0.0 && widthMm > 0.0 && thicknessMm > 0.0)
            Quantity.Measured((2.0 * (lengthMm + widthMm) * thicknessMm + lengthMm * widthMm) / 1_000_000.0)
        else Quantity.NotAvailable(NO_DIMENSIONS)
}
