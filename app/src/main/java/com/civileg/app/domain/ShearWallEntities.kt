package com.civileg.app.domain

import com.civileg.app.domain.entities.CheckDirection

// ══════════════════════════════════════════════════════════════
// ENUMS
// ══════════════════════════════════════════════════════════════

/**
 * The wall's class, as ECP 203-2025 6-8-3-1 draws it: the requirements of 6-8-3 apply to ductile structural walls
 * that are part of the structural system resisting the lateral earthquake loads, and 6-5 may not be used outside
 * the limits 6-8-3 states. [displayName] is the app's own label; [sheetBasis] is what a sheet prints, and it says
 * what the print says, with the clause that fixes the class, because a reader has to see which basis produced the
 * numbers.
 */
enum class WallType(val displayName: String, val sheetLabel: String, val sheetBasis: String) {
    ORDINARY(
        "Ordinary Shear Wall",
        "wall outside the lateral earthquake-resisting system",
        "outside the lateral earthquake-resisting system (ECP 203-2025 6-5; 6-8-3-1 limits the use of 6-5 to walls outside that system)"
    ),
    SPECIAL(
        "Special Shear Wall",
        "ductile structural wall, part of the lateral earthquake-resisting system",
        "ductile structural wall, part of the lateral earthquake-resisting system (ECP 203-2025 6-8-3, applied by 6-8-3-1)"
    ),
    COUPLED(
        "Coupled Shear Wall",
        "ductile structural wall coupled by beams, part of the lateral earthquake-resisting system",
        "ductile structural wall, part of the lateral earthquake-resisting system, linked to an adjacent wall by coupling beams (ECP 203-2025 6-8-3 applied by 6-8-3-1; coupling beams 6-8-3-7)"
    )
}

/**
 * The class the two questions on the page give, in the order the print distinguishes them (ECP 203-2025 6-8-3-1):
 * a wall outside the lateral earthquake-resisting system takes 6-5; a wall inside it is a ductile structural wall,
 * and a ductile wall linked to an adjacent wall by coupling beams is a coupled wall (6-8-3-7).
 *
 * null while a question the class needs is unanswered. An unanswered role is not "outside the system" and an
 * unanswered coupling question is not "not coupled": either would be a class the user never chose.
 */
fun wallTypeFor(partOfLateralSystem: Boolean?, coupledByBeams: Boolean?): WallType? = when (partOfLateralSystem) {
    null -> null
    false -> WallType.ORDINARY
    true -> when (coupledByBeams) {
        null -> null
        false -> WallType.SPECIAL
        true -> WallType.COUPLED
    }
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
    /** Required, and chosen by the user: the page derives it from the two questions it asks (see [wallTypeFor]),
     *  and no engine, page or test may reach a check with a class nobody selected. */
    val wallType: WallType,
    val wallLength: Double = 4000.0,       // mm (total length)
    val wallThickness: Double = 300.0,    // mm
    val wallHeight: Double = 3000.0,      // mm (story height)
    /**
     * Required, with no default. The storey count multiplies the quantities the page saves (the whole-wall steel and
     * concrete), so a default here would turn a caller who forgot it into a wall ten times the size rather than a
     * compile error. The page asks for it and refuses to design without it.
     */
    val numberOfStories: Int,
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
    /** Effective depth d (mm) of the wall section for the shear stress qu = Q/(bw d), ECP 203-2025 Eq 4-24
     *. The code gives no wall-specific d, so the user enters it. null = wall shear not assessed. */
    val shearDepth: Double? = null,
    /** ECP ductile walls: bars in the concentrated steel at EACH end, and their diameter (mm). null = not entered, so the
     *  flexure of a ductile wall does not run. The zone length they are spread over is [endZoneLength] (0 = not entered). */
    val endBarCount: Int? = null,
    val endBarDiameter: Double? = null,
    /**
     * The diameter of the ties around the concentrated end bars, in mm, for the 24 x tie-diameter term of s0
     * (6-8-2-3-2 item (ي), which 6-8-3-3-3 item (د) refers the end bars to). null = not entered: that term is then
     * printed as not applied and the spacing the page reports is an upper bound on s0, because leaving a term out of
     * a least-of set can only raise the value. A diameter the user did not enter is never supplied.
     */
    val tieBarDiameter: Double? = null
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
 * The page's basis as values: the code the design follows, the wall type it was designed as, the two partial
 * factors and the two steel grades. Held as a field so the sheet prints them from the result rather than parsing a
 * prose list, and so a basis can be checked, translated and compared across pages.
 */
data class ShearWallBasis(
    val code: String,
    val wallType: WallType,
    val gammaC: Double,
    val gammaS: Double,
    val fy: Double,
    val fyv: Double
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
    /** One storey: the unit the bar layout repeats in. Not a figure a project total may add. */
    val concreteVolumePerStory: Double,    // m³
    /** One storey: see [concreteVolumePerStory]. */
    val steelWeightPerStory: Double,       // kg
    /**
     * The whole wall over every storey (numberOfStories x wallHeight), which is the member the checks in this
     * result are made on. This is the pair a project total adds, beside the whole-member figures of the other
     * pages. Vertical bars are counted over the full height with no laps, and the horizontal layers at the full
     * height, not as the per-storey count times the number of storeys: the per-storey count carries a layer at
     * the top of every storey, so multiplying it would count each floor level twice.
     */
    val concreteVolumeTotal: Double,       // m³
    val steelWeightTotal: Double,          // kg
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
    /** true only for engines whose every rule was checked against a code source. Default false: no PASS. */
    val sourceVerified: Boolean = false,
    val verdict: ShearWallVerdict =
        if (safetyChecks.any { !it.isSafe }) ShearWallVerdict.FAIL
        else if (!isSafe || !sourceVerified || unassessed.isNotEmpty()) ShearWallVerdict.INCOMPLETE
        else ShearWallVerdict.PASS,
    /** The basis the page was designed on, as values; null when the engine that produced this result does not state it. */
    val basis: ShearWallBasis? = null
)

data class ShearWallSafetyCheck(
    val name: String,
    val value: Double,
    val limit: Double,
    val unit: String,
    val isSafe: Boolean,
    /** Which way the row passes against [limit]: MINIMUM when the limit is a floor (a minimum thickness, a provided area). */
    val direction: CheckDirection = CheckDirection.CAPACITY
)
