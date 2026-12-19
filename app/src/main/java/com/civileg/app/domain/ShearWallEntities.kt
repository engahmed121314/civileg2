package com.civileg.app.domain

import com.civileg.app.domain.entities.CheckDirection

// ══════════════════════════════════════════════════════════════
// ENUMS
// ══════════════════════════════════════════════════════════════

enum class WallType(val displayName: String) {
    ORDINARY("Ordinary Shear Wall"),
    SPECIAL("Special Shear Wall"),
    COUPLED("Coupled Shear Wall")
}

/** One verdict per wall: a failed check outranks any unassessed item. */
enum class ShearWallVerdict { FAIL, INCOMPLETE, PASS }

enum class BoundaryElementType(val displayName: String) {
    NONE("No Boundary Element Required"),
    STANDARD("Standard Boundary Element"),
    SPECIAL("Special Confined Boundary Element")
}

// ══════════════════════════════════════════════════════════════
// INPUT
// ══════════════════════════════════════════════════════════════

data class ShearWallInput(
    val wallType: WallType = WallType.ORDINARY,
    val wallLength: Double = 4000.0,       // mm (total length)
    val wallThickness: Double = 300.0,    // mm
    val wallHeight: Double = 3000.0,      // mm (story height)
    val numberOfStories: Int = 10,
    val axialLoad: Double = 5000.0,       // kN (at base)
    val shearForce: Double = 800.0,       // kN (at base)
    val bendingMoment: Double = 3000.0,   // kN.m (at base)
    val fcu: Double = 30.0,               // MPa
    val fy: Double = 400.0,               // MPa
    val fyv: Double = 250.0,              // MPa (for horizontal bars/stirrups)
    val clearCover: Double = 25.0,        // mm
    val flangeWidth: Double = 0.0,        // mm (for L/T walls, 0 = rectangular)
    val flangeThickness: Double = 0.0,    // mm
    val endZoneLength: Double = 0.0,      // mm (0 = auto)
    val couplingBeamLength: Double = 0.0, // mm (for coupled walls)
    val couplingBeamHeight: Double = 0.0, // mm
    val couplingBeamClearSpan: Double = 0.0, // mm
    /** Clear storey height hu (mm), ECP 203-2025 6-8-3-2. null = not entered (check not assessed). */
    val clearHeight: Double? = null,
    /** Coupling-beam design shear (kN). null = not entered (coupling beam not assessed). */
    val couplingBeamShear: Double? = null,
    /** Effective depth d of the coupling beam (mm), for Eq 6-66's qu = 2 Asd fy sin(alpha) / (b d gamma_s). */
    val couplingBeamEffectiveDepth: Double? = null,
    /** Bars in one diagonal group of a coupling beam, and their diameter (mm). 6-8-3-7 (د) requires at least 4. */
    val couplingDiagonalBarCount: Int? = null,
    val couplingDiagonalBarDiameter: Double? = null,
    /** Inclination of the diagonal bars to the beam axis, degrees (alpha of Eq 6-66). */
    val couplingDiagonalAngleDeg: Double? = null,
    /** Effective depth d (mm) of the wall section for the shear stress qu = Q/(bw d), ECP 203-2025 Eq 4-24
     *. The code gives no wall-specific d, so the user enters it. null = wall shear not assessed. */
    val shearDepth: Double? = null,
    /** ECP ductile walls: bars in the concentrated steel at EACH end, and their diameter (mm). null = not entered, so the
     *  flexure of a ductile wall does not run. The zone length they are spread over is [endZoneLength] (0 = not entered). */
    val endBarCount: Int? = null,
    val endBarDiameter: Double? = null,
    /**
     * ECP 203 6-8-3-3-3 (d) sends the concentrated end bars to the column tie rule, whose s0 takes 24 x the
     * tie diameter. That term needs a diameter, and this page collects it: when one is entered the term is applied and
     * the spacing printed is the clause's four-term minimum. Blank (never entered) leaves the term out and the sheet
     * says the spacing is an upper bound on s0. null = not entered.
     */
    val tieDiameter: Double? = null,
    /**
     * true when the tie diameter field was emptied on purpose. The clause's 24 x tie diameter term cannot be computed
     * without a diameter, and a spacing that silently drops one of the clause's four terms is a number nobody's rule
     * produced, so the spacing is refused rather than printed as an upper bound. Refused, not bounded, because the
     * spacing is drawn and scheduled from here.
     */
    val tieDiameterCleared: Boolean = false
)

// ══════════════════════════════════════════════════════════════
// COUPLING BEAM RESULT
// ══════════════════════════════════════════════════════════════

data class CouplingBeamResult(
    val diagonalBars: Int,
    val diagonalBarDiameter: Int,
    val transverseBarsDiameter: Int,
    val transverseBarsSpacing: Int,
    val isSafe: Boolean,
    val utilizationRatio: Double
)

// ══════════════════════════════════════════════════════════════
// COMPLETE SHEAR WALL RESULT
// ══════════════════════════════════════════════════════════════

/**
 * What an engine designed at a wall end, and the zone it sized.
 *
 * [lengthMm] is the boundary element length the engine took from its own rule, measured from the extreme
 * compression face: the number the page and the drawing print. NaN means the engine reports no length for this
 * wall, and a caller must say nothing rather than fall back to a fraction of the wall.
 *
 * [refusal] is why no zone was sized when the model has none for this demand (an axial load past what the
 * compression block carries inside the wall, or a zone that would run past the wall). It is stated, never
 * clamped: a silent cap and a silent refusal are the same fault.
 */
data class BoundaryElementDesign(
    val type: BoundaryElementType,
    val reinforcement: RebarResult?,
    val lengthMm: Double = Double.NaN,
    val refusal: String? = null,
    /** Statements the design makes about itself, with the clause each comes from, for the page to print. */
    val notes: List<String> = emptyList(),
    /**
     * The tie the concentrated end bars are tied with, and the s0 that tie produces. A null spacing means s0 was
     * refused (the tie diameter field was emptied) rather than computed: the page says why and the drawing draws no
     * ties, because a drawing may not invent the number the design declined to state.
     */
    val tieDiameterMm: Double? = null,
    val tieSpacingMm: Double? = null
)

data class ShearWallResult(
    val isSafe: Boolean,
    val utilizationRatio: Double,
    // Flexure
    val flexuralOk: Boolean,
    val momentCapacity: Double,            // kN.m
    val axialCapacity: Double,             // kN
    val compressionDepth: Double,          // mm (a = 0.8c, NaN if flexure not assessed)
    val neutralAxisDepth: Double = Double.NaN, // mm (c, NaN if flexure not assessed)
    val verticalReinforcement: RebarResult,
    /**
     * true only when the distributed vertical bars were sized from a required area. False means they are the
     * code's minimum ratio with the app choosing the bar and the spacing, which is what the page has to print
     * beside them: the checks run on these bars as they stand, so they are neither indicative nor designed to a
     * demand. null means the engine that produced this result does not state it, and the page says nothing rather
     * than guess; an engine not yet taught to state it is a gap to close, not a licence to assume.
     */
    val verticalBarsSizedFromDemand: Boolean? = null,
    val boundaryElementType: BoundaryElementType?,
    val boundaryElementReinforcement: RebarResult?,
    /** The boundary element length the engine sized, mm from the extreme compression face; NaN when none is sized. */
    val boundaryElementLength: Double = Double.NaN,
    // Shear
    val shearCapacity: Double,             // kN
    val concreteShearCapacity: Double,     // kN
    val steelShearCapacity: Double,        // kN
    val horizontalReinforcement: RebarResult,
    /** true when the horizontal bars were sized from the shear demand, false when the minimum ratio set them,
     *  null when the engine that produced this result does not state it. */
    val horizontalBarsSizedFromDemand: Boolean? = null,
    // Stability
    val slendernessOk: Boolean,
    val slendernessRatio: Double,
    // Coupling beam (if applicable)
    val couplingBeamResult: CouplingBeamResult?,
    // Quantities
    val concreteVolumePerStory: Double,    // m³
    val steelWeightPerStory: Double,       // kg
    // Warnings & notes
    val warnings: List<String> = emptyList(),
    val codeNotes: List<String> = emptyList(),
    val safetyChecks: List<ShearWallSafetyCheck> = emptyList(),
    val calculationSteps: List<com.civileg.app.domain.entities.CalculationStep> = emptyList(),
    /** Required checks that could not be run because an input is missing. Never counted as a pass. */
    val unassessed: List<String> = emptyList(),
    /**
     * How an input was read (for example which strength the entered value is taken as). A basis statement
     * cannot clear, so it is not a gap and does not sit in [unassessed] holding the verdict down.
     */
    val basisNotes: List<String> = emptyList(),
    /**
     * The tie the concentrated end bars are tied with, and the s0 spacing it produces. A null spacing means the spacing
     * was refused (the tie diameter field was emptied) rather than computed: the page says why and draws no ties.
     */
    val boundaryElementTieDiameterMm: Double? = null,
    val boundaryElementTieSpacingMm: Double? = null,
    val verdict: ShearWallVerdict =
        if (safetyChecks.any { !it.isSafe }) ShearWallVerdict.FAIL
        else if (!isSafe || unassessed.isNotEmpty()) ShearWallVerdict.INCOMPLETE
        else ShearWallVerdict.PASS
)

/**
 * The boundary-element tie, in the three states it can be in, in one place: the card's row, the calculation step and the
 * DXF sheet all print this sentence, so a page and a sheet cannot describe the same tie two ways.
 *
 * The third state is not a value: when only the spacing exists the engine's s0 is a bound, not a computed spacing, and
 * the words say so rather than letting a sheet draw a pitch the page reported as an upper bound.
 */
object ShearWallTieText {
    /**
     * The tie as a sentence, or null when there is no computed spacing to print.
     *
     * Without a tie diameter the 24 x tie diameter term of 6-8-2-3-2 cannot be applied, so the engine's s0 is a
     * bound rather than a spacing. A bound printed as a spacing is a number a reader will use as a spacing, and a
     * sentence announcing what the app did without is the app showing him its internals - so there is nothing to
     * print, and every surface skips the row instead of describing its absence.
     */
    fun of(diameterMm: Double?, spacingMm: Double?): String? = when {
        diameterMm != null && spacingMm != null ->
            "\u03a6${"%.0f".format(diameterMm)} @ ${"%.0f".format(spacingMm)} mm"
        else -> null
    }
}

data class ShearWallSafetyCheck(
    val name: String,
    val value: Double,
    val limit: Double,
    val unit: String,
    val isSafe: Boolean,
    /** Which way the row passes against [limit]: MINIMUM when the limit is a floor (a minimum thickness, a provided area). */
    val direction: CheckDirection = CheckDirection.CAPACITY
)
