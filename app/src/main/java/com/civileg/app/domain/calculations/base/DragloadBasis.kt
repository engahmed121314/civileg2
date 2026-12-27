// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.PileInput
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

/**
 * PILE-NSF-5: the depth the dragload acts over. It is entered on the page and never assumed. The page used
 * to take it from the pile head (ECP) or from the water-table depth (ACI, SBC), which charged a pile fully
 * embedded in its bearing stratum and printed nothing to say where the depth came from.
 *
 * @return the depth in m, or null when no depth has been entered (0 = empty field, not a depth of zero) or
 *   when the pile has no shaft above the tip for settling soil to act on.
 */
fun dragloadDepthM(input: PileInput): Double? {
    val entered = input.settlingLayerDepth ?: return null   // not entered: a prompt, not a zero
    if (entered <= 0.0) return 0.0                          // no compressible layer, a decision
    val shaftAboveTip = input.pileLength - input.embedmentDepth
    if (shaftAboveTip <= 0.0) return 0.0                    // nothing for settling soil to act on
    return minOf(entered, shaftAboveTip)
}

/**
 * PILE-NSF-6: the sentence a zero dragload needs when the zero was decided rather than computed. A sheet or
 * a page that shows nothing where a dragload would go cannot be told apart from one that forgot to compute
 * it, so the decision is printed. Returns null when the dragload is computed, when no depth was entered (a
 * prompt covers that) and for a rock socket, which has no dragload for a different reason.
 */
fun settlingLayerDecisionNote(input: PileInput): String? {
    if (input.soilType == com.civileg.app.domain.SoilType.ROCK) return null
    val entered = input.settlingLayerDepth ?: return null
    if (entered <= 0.0) {
        return "Dragload zero by the entry on this page: no compressible layer above the shaft, so the " +
            "design load carries no negative skin friction (0 entered for the settling-layer depth, not a " +
            "missing input)"
    }
    val shaftAboveTip = input.pileLength - input.embedmentDepth
    if (shaftAboveTip <= 0.0) {
        return String.format(
            Locale.US,
            "Dragload zero: the pile has no shaft above the tip (pile length %.1f m, embedment %.1f m), so no settling soil acts on it and the entered settling-layer depth of %.2f m cannot apply",
            input.pileLength, input.embedmentDepth, entered
        )
    }
    return null
}

/** The sentence that says which depth the dragload used, and whether the entered depth was limited. */
fun dragloadDepthBasis(input: PileInput, depthM: Double): String {
    // Called only when the dragload is computed, so a depth was entered; the fallback keeps the type honest.
    val entered = input.settlingLayerDepth ?: depthM
    val shaftAboveTip = input.pileLength - input.embedmentDepth
    return if (entered <= shaftAboveTip + 1e-9) {
        String.format(Locale.US, "the settling-layer depth entered, %.2f m from the pile head", depthM)
    } else {
        String.format(
            Locale.US,
            "the settling-layer depth entered, %.2f m, limited to the shaft above the tip, pile length %.1f m less embedment %.1f m = %.2f m, because the bearing layer does not settle",
            entered, input.pileLength, input.embedmentDepth, shaftAboveTip
        )
    }
}

/**
 * Effective vertical stress at mid-depth of the settling layer, kPa: total unit weight above the water
 * table, submerged below it. The submerged unit weight keeps the app's 5 kN/m3 floor.
 */
fun dragloadMidDepthEffectiveStress(input: PileInput, depthM: Double): Double {
    val mid = depthM / 2.0
    val gammaSub = (input.gammaSoil - 9.81).coerceAtLeast(5.0)
    return if (mid <= input.waterTableDepth) {
        input.gammaSoil * mid
    } else {
        input.gammaSoil * input.waterTableDepth + gammaSub * (mid - input.waterTableDepth)
    }
}

/** The sentence that says what the sand unit friction is, and what the water table did to it. */
fun sandDragloadUnitFrictionBasis(input: PileInput, depthM: Double, sigmaKPa: Double): String {
    val base = String.format(
        Locale.US,
        "the sand expression 0.3 x K_HC x sigma' = 0.3 x %.2f x %.2f kPa, sigma' the effective vertical stress at mid-depth of the settling layer, total unit weight above the water table and submerged below it (the design reference)",
        input.pileType.kHc, sigmaKPa
    )
    val waterTable = when {
        input.waterTableDepth <= 0.0 ->
            "; the water table is at the pile head, so the whole settling layer is submerged"
        input.waterTableDepth >= depthM ->
            String.format(
                Locale.US,
                "; the water table at %.1f m is at or below the settling layer, so the whole layer is above it and sigma' is total vertical stress",
                input.waterTableDepth
            )
        else -> ""
    }
    return base + waterTable
}
