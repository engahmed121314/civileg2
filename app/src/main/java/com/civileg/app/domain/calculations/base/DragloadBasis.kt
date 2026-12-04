package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.PileType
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

/**
 * The sentence that says what the clay unit friction is. A driven pile takes the design reference printed
 * table 4-4 (maximum adhesion Ca against cohesion c, interpolated); every other pile type takes alpha x cu
 * with the same cap. This is the same function the positive shaft resistance uses, so the text cannot
 * describe a value the engine does not use.
 */
fun clayDragloadUnitFrictionBasis(pileType: PileType, cu: Double): String =
    if (pileType == PileType.DRIVEN) {
        String.format(
            Locale.US,
            "the design reference table 4-4 maximum adhesion Ca against cohesion c, interpolated at c = %.1f kPa, the same adhesion the positive shaft resistance uses in this engine",
            cu
        )
    } else {
        String.format(
            Locale.US,
            "the clay adhesion alpha x cu = %.2f x %.1f kPa, the same adhesion factor and the same cap as the positive shaft resistance in this engine (the design reference)",
            pileType.alpha, cu
        )
    }
