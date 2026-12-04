package com.civileg.app.domain.calculations.base

import java.util.Locale

/**
 * PILE-NSF-3: the pile page printed the dragload as one bare number, so a reader could not repeat it and
 * could not tell what it was made of. This carries the three quantities the number is the product of, and
 * the sentence that says where each one comes from, so the page prints the multiplication beside the result.
 *
 * Each engine builds its dragload from this one object and calculateNegativeSkinFriction returns [totalKN],
 * so the number the page prints and the number the design uses cannot drift apart.
 */
data class DragloadBasis(
    /** Unit negative skin friction on the shaft, kPa. */
    val unitFrictionKPa: Double,
    /** Shaft perimeter, m. */
    val perimeterM: Double,
    /** Depth over which the dragload is taken to act, m. */
    val depthM: Double,
    /** What the unit friction is, and where it comes from. */
    val unitFrictionBasis: String,
    /** What the depth is, and why that depth. */
    val depthBasis: String,
    /** What the design code says about negative skin friction, if anything. */
    val methodBasis: String
) {
    /** Negative skin friction of one pile, kN: unit friction x perimeter x depth. */
    val totalKN: Double get() = unitFrictionKPa * perimeterM * depthM

    /**
     * One printable sentence: the product first, then the basis of each factor, so a reader can check the
     * number against the page without the source. The pile screen renders it as a warning under the results
     * card. That warning is the only place the basis reaches a reader today: nothing in the drawing path
     * renders DrawingResultSummary.codeNotes, so the sheet carries the dragload inside its axial row and
     * prints no note about it.
     */
    fun describe(label: String): String = String.format(
        Locale.US,
        "%s %.1f kN per pile = %.2f kPa x %.3f m x %.2f m, added to the design load. Unit friction: %s. Depth: %s. %s",
        label, totalKN, unitFrictionKPa, perimeterM, depthM,
        unitFrictionBasis, depthBasis, methodBasis
    )
}
