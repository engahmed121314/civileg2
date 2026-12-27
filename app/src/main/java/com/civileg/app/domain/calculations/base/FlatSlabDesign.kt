// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.FlatSlabResult
import com.civileg.app.domain.PanelType
import com.civileg.app.domain.SafetyCheckItem
import com.civileg.app.domain.entities.UtilizationBearing

/**
 * Interface for flat slab design per any design code.
 *
 * Covers:
 *  - Direct Design Method (DDM): Mo = wu * l2 * ln^2 / 8
 *  - Moment distribution to column strip (60-75%) and middle strip (25-40%)
 *  - Positive/negative moment split
 *  - Punching shear: Vu at d/2, Vc with code-specific formulas
 *  - Shear stud / stirrup design if Vc insufficient
 *  - Deflection check (immediate + long-term)
 *  - Drop panel requirements
 *  - Reinforcement design per strip
 */
interface FlatSlabDesign {

    /**
     * Full flat slab design — main entry point.
     * @param input all design parameters
     * @return complete design result
     */
    fun design(input: FlatSlabInput): FlatSlabResult

    /**
     * Calculate total static moment Mo for one span (DDM).
     * Mo = wu * l2 * ln^2 / 8
     */
    fun calculateStaticMoment(
        wu: Double,   // factored load kN/m2
        ln: Double,   // clear span in design direction (m)
        l2: Double    // transverse span (m)
    ): Double       // kN.m

    /**
     * Get moment distribution coefficients for column/middle strip.
     * Returns: (colStripNegFraction, colStripPosFraction, midStripNegFraction, midStripPosFraction)
     */
    fun getMomentCoefficients(
        panelType: PanelType,
        hasBeams: Boolean = false
    ): MomentCoefficients

    data class MomentCoefficients(
        val colNegExterior: Double,  // fraction of -M_ext to column strip
        val colPositive: Double,     // fraction of +M to column strip
        val colNegInterior: Double,  // fraction of -M_int to column strip
        val midNegExterior: Double,
        val midPositive: Double,
        val midNegInterior: Double
    )

    /**
     * Column strip width per code.
     */
    fun getColumnStripWidth(
        l2: Double,        // transverse span (mm)
        columnSize: Double, // column dimension perpendicular to span (mm)
        panelType: PanelType
    ): Double  // mm

    /**
     * Punching shear check at column-slab connection.
     * Critical section at d/2 from column face.
     */
    fun checkPunchingShear(
        vu: Double,           // factored shear force (kN)
        fcu: Double,
        fy: Double,
        slabThickness: Double, // mm
        dropThickness: Double,// mm (0 if no drop)
        columnWidth: Double,   // mm
        columnDepth: Double,   // mm
        cover: Double = 25.0
    ): PunchingShearResult

    data class PunchingShearResult(
        val vu: Double,         // kN
        val vc: Double,         // kN (concrete capacity)
        val bo: Double,         // mm (critical perimeter)
        val d: Double,          // mm (effective depth)
        val isSafe: Boolean,
        /** Demand over the concrete capacity: vu / vc (ECP 203-2025 Eq 4-46, SBC 304 22.6.5), or in the 318 lane the
         *  peak stress over phi vc. It stays this ratio when studs are designed, because the studs do not change the
         *  demand; the capacity they add travels separately, in [vsProvided] and in the flat slab result's own
         *  headline. A page that prints a with-studs utilisation is not printing this field. */
        override val utilizationRatio: Double,
        val needsReinforcement: Boolean,
        val studDia: Double = 0.0,
        val studSpacing: Double = 0.0,
        val studRows: Int = 0,
        val vsProvided: Double = 0.0,
        /** Outer section d/2 beyond the reinforced zone (4-2-2-3 item 3-b, Fig 4-14): its perimeter in mm and the
         *  concrete capacity on it in kN. Null when no studs were designed, so there is no outer section to check. */
        val outerBo: Double? = null,
        val outerVc: Double? = null,
        /** TRUE when [utilizationRatio] is a placeholder because the concrete capacity could not be formed
         *  (vc = 0 for this section), not a measured demand over capacity. */
        override val utilizationIsFailureMarker: Boolean = false,
        /** With the marker: the real ratio when one could still be formed, else null. */
        override val utilizationMeasuredRatio: Double? = null,
        /** With the marker: the check that could not be formed, with its clause. */
        override val utilizationMarkerCheck: String? = null,
        /** Set when the case where punching stirrups participate (Eq 4-47) was not opened because a condition of the
         *  clause failed, naming the quantity compared and its clause. Bilingual, for the page. */
        val studsNotOpened: String? = null
    ) : UtilizationBearing

    /**
     * Design reinforcement for a strip given moment.
     * Returns: (As required mm2, As provided mm2, bar dia mm, bar spacing mm)
     */
    fun designReinforcement(
        moment: Double,          // kN.m
        fcu: Double,
        fy: Double,
        effectiveDepth: Double,  // mm
        stripWidth: Double,      // mm
        cover: Double = 25.0
    ): ReinforcementDesign

    data class ReinforcementDesign(
        val asRequired: Double,     // mm2
        val asProvided: Double,     // mm2
        val barDia: Double,         // mm
        val barSpacing: Double,     // mm
        val barsCount: Int,
        val isMinSteel: Boolean
    )

    /**
     * Deflection check.
     */
    /**
     * A stand-alone deflection check. Nothing in the app calls this: the flat-slab page's deflection row is
     * built inside FlatSlab318Core.design (the "Live deflection (estimate, Table 24.2.2)" row and the notes
     * beside it), so an implementation here feeds no page today. A caller that does arrive must read
     * [DeflectionResult.note] and [DeflectionResult.notAssessed] before treating the numbers as a verdict.
     */
    fun checkDeflection(
        span: Double,            // mm (clear span)
        slabThickness: Double,   // mm
        fcu: Double,
        fy: Double,
        serviceMoment: Double,   // kN.m
        effectiveDepth: Double,  // mm
        providedAs: Double       // mm2
    ): DeflectionResult

    data class DeflectionResult(
        val immediate: Double,     // mm
        val longTerm: Double,      // mm
        val allowable: Double,     // mm
        val isSafe: Boolean,
        val ratio: Double,
        /** The sentence the row prints. Empty where the result carries no note. */
        val note: String = "",
        /** True when the check did not run; [note] then says so and [isSafe] means nothing. */
        val notAssessed: Boolean = false
    )

    /**
     * Minimum slab thickness per code.
     */
    fun getMinimumThickness(
        clearSpan: Double,     // mm
        transverseSpan: Double, // mm
        hasDropPanel: Boolean,
        fcu: Double,
        fy: Double
    ): Double  // mm

    /**
     * Code-specific limits.
     */
    fun getMinCover(): Double
    fun getMaxBarSpacing(): Double
    fun getMinReinforcementRatio(fy: Double): Double
    fun getCodeName(): String
    fun getFactoredLoad(deadLoad: Double, liveLoad: Double): Double
}

/**
 * The flat slab steel quantity this app issues: the bar schedule total, and nothing else. The engine value
 * steelWeightPerPanel is an upper bound and is never printed as a quantity - the BOQ, the card and the report all
 * read the schedule, and when no schedule can be issued for the code or the input they print that instead.
 */
object FlatSlabSteelBasis {
    /** A schedule was issued: this is what its total is and what it leaves out. */
    val SCHEDULE_NOTE: String = "bar and stud schedule total (ECP 203 Figure 7-4-b lengths; bars over 12 m " +
        "stock spliced with lap = 1.3 lb; no hooks or edge anchorage; stud length and its exclusions in the " +
        "schedule note)"
    /** No schedule for this code or input: no quantity is printed. */
    val NONE_NOTE: String = "no bar schedule for this code or input; no steel quantity is issued (the engine upper " +
        "bound is not used)"
    /** The sentence that matches the figure: the schedule total, or the fact that there is none. */
    fun note(scheduleSteelKg: Double?): String = if (scheduleSteelKg != null) SCHEDULE_NOTE else NONE_NOTE
}
