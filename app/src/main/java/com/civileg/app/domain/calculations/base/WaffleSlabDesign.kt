package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.RebarResult
import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.SafetyCheckItem
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.ShearReinforcementResult
import com.civileg.app.domain.entities.UtilizationBearing

/**
 * Interface for Waffle Slab design per any design code.
 *
 * Waffle slabs are two-way ribbed slabs with ribs in two directions.
 * Design includes:
 *  - Rib design (flexure, shear)
 *  - Solid head design (column heads)
 *  - Topping/slab design
 *  - Punching shear at column heads
 *  - Deflection check
 */
interface WaffleSlabDesign {

    /**
     * Full waffle slab design — main entry point.
     */
    fun design(input: WaffleSlabInput): WaffleSlabResult

    /**
     * Design rib reinforcement (flexure + shear)
     */
    fun designRib(
        fcu: Double,
        fy: Double,
        ribWidth: Double,
        ribHeight: Double,
        ribSpacing: Double,
        clearSpan: Double,
        totalLoad: Double,
        loadCombination: LoadCombination,
        /** Clear cover to longitudinal steel. Legacy direct callers used 20 cover + 8 nominal link allowance. */
        clearCover: Double = 28.0,
        /** Topping thickness, mm. Feeds the concrete-only shear eligibility of the code's rib clauses; 0 = not supplied. */
        toppingThickness: Double = 0.0
    ): RibDesignResult

    /**
     * Deflection check for waffle slab
     */
    fun checkDeflection(
        span: Double,
        totalDepth: Double,
        ribWidth: Double,
        ribHeight: Double,
        fcu: Double,
        fy: Double,
        providedAs: Double,
        loadCombination: LoadCombination
    ): FlatSlabDesign.DeflectionResult

    // ═══════════════════════════════════════════════════════════════════════════════════
    // RESULT DATA CLASSES
    // ════════════════════════════════════════════════════════════════════════════════════

    data class WaffleSlabResult(
        val isSafe: Boolean,
        override val utilizationRatio: Double,
        val warnings: List<String> = emptyList(),
        val codeNotes: List<String> = emptyList(),
        val safetyChecks: List<SafetyCheckItem> = emptyList(),
        val ribDesign: RibDesignResult? = null,
        /** Ribs spanning ly, under the explicitly scoped analysis load. */
        val ribDesignY: RibDesignResult? = null,
        val solidHeadDesign: SolidHeadDesignResult? = null,
        val punchingShearCheck: PunchingShearCheck? = null,
        /**
         * The head punching check with the transferred moment kept apart from the vertical load: the vertical stress,
         * the transferred stress, their sum and the resistance, ECP 203-2025 6-2-5-7-1. Null when the case is not a
         * column head or when the check could not be formed.
         */
        val headPunching: WaffleHeadCalc.HeadPunching? = null,
        val deflectionCheck: FlatSlabDesign.DeflectionResult? = null,
        val concreteVolume: Double = 0.0,
        val steelWeight: Double = 0.0,
        val cost: Double = 0.0,
        /** Full engineering assessment, false for every currently supported scoped result. Known check failures still take priority in [verdict]. */
        val assessed: Boolean = false,
        /** Voids (domes) per direction and the void size e = S - bw, solid part X at each beam: the design reference layout. 0 = no layout computed. */
        val voidsAlongX: Int = 0,
        val voidsAlongY: Int = 0,
        val voidSizeMm: Double = 0.0,
        val solidPartXMm: Double = 0.0,
        val solidPartYMm: Double = 0.0,
        /** True when [utilizationRatio] is not a real demand over resistance (a not-assessed 0.0 or a non-finite value): a display must not print it as a percentage. The ratio value itself is unchanged. */
        override val utilizationIsFailureMarker: Boolean = false,
        /** Set when the page refuses the case because the missing piece would make the number invalid. */
        val refusalReason: String? = null,
        /** Why no rib design was produced, on a code whose waffle page does not compute one. Null when the ribs were designed, and null on a refusal, which carries [refusalReason] instead. */
        val ribDesignNotComputedReason: String? = null,
        /** With the marker: the real ratio when the engine could still form one (a genuine overload keeps its
         *  percentage), else null. The waffle engines form none today, so this is null on every scoped result. */
        override val utilizationMeasuredRatio: Double? = null,
        /**
         * With the marker: what stopped, by name. A refusal names its reason, and a code whose waffle page designs no
         * ribs names why, so the n/a a surface prints is never anonymous. A result that is not a marker names nothing.
         */
        override val utilizationMarkerCheck: String? = refusalReason ?: ribDesignNotComputedReason,
        /** The solid head plan size this design ran with, mm, stamped by the engine. A drawing reads this instead of
         *  taking a literal, so a page cannot draw a member other than the one that was designed. 0.0 on a refusal. */
        val solidHeadSizeMm: Double = 0.0,
        /** The column width this design ran with, mm, stamped by the engine for the same reason. 0.0 on a refusal. */
        val columnWidthMm: Double = 0.0
    ) : UtilizationBearing {
        val hasFailedChecks: Boolean get() = safetyChecks.any { !it.passed && !it.informational }
        /** Persisted by DesignRepository.saveWaffleSlabDesign inputData.assessment. */
        val assessment: String get() = when {
            hasFailedChecks -> "FAIL"
            !assessed -> "INCOMPLETE"
            isSafe -> "COMPLETE"
            else -> "FAIL"
        }
        val verdict: String get() = when {
            hasFailedChecks -> "FAIL: a calculated check failed; full design remains incomplete"
            refusalReason != null -> "Not designed: $refusalReason"
            !assessed -> "Nothing on this page's own checks failed. The page does not produce the full design; the warnings say what it leaves out."
            isSafe -> "PASS"
            else -> "FAIL"
        }
    }

    data class RibDesignResult(
        val flexureReinforcement: RebarResult,
        val shearReinforcement: ShearReinforcementResult,
        val isSafe: Boolean,
        override val utilizationRatio: Double,
        val warnings: List<String> = emptyList(),
        val codeNotes: List<String> = emptyList(),
        /** Bars per row, bottom row first, as laid out in the rib (the design reference). Empty when no layout was made. */
        val rowsPerRow: List<Int> = emptyList(),
        /** Effective depth to the steel centroid that the capacity and the required area were both evaluated at, mm. */
        val ribEffectiveDepthMm: Double = 0.0,
        /** Shear demand the rib was checked against, kN. NaN when the rib shear gate is closed. */
        val shearDemandKn: Double = Double.NaN,
        /** True when [utilizationRatio] is a stand-in (shear not computed, or a non-finite value), not a real ratio. Value unchanged. */
        override val utilizationIsFailureMarker: Boolean = false,
        /**
         * With the marker: the gate that closed, by name. The engine knows which one it was - the rib shear capacity
         * it could not form, or the reason it refused the section - so an n/a on the page or the sheet says what
         * stopped instead of only that something did.
         */
        override val utilizationMarkerCheck: String? = null,
        /** Flexure alone, demand over capacity. Equal to [utilizationRatio] when shear was computed too. */
        val flexureUtilization: Double = utilizationRatio,
        /** Flexure alone, so a row named for flexure passes or fails on flexure and not on the shear gate. */
        val flexureIsSafe: Boolean = isSafe,
        /** Mu at the designed section, kN.m. NaN when the rib was not designed. */
        val momentKnM: Double = Double.NaN,
        /** Single-reinforcement ceiling of Eq 4-4 at the designed depth, kN.m. NaN when the code gives no ceiling. */
        val momentLimitKnM: Double = Double.NaN
    ) : UtilizationBearing

    data class SolidHeadDesignResult(
        val flexureReinforcement: RebarResult,
        val punchingShear: PunchingShearCheck,
        val isSafe: Boolean
    )

    data class PunchingShearCheck(
        val vu: Double,
        val vc: Double,
        val isSafe: Boolean,
        val utilizationRatio: Double,
        /** True when [utilizationRatio] is the fixed stand-in used for a head that does not enclose the column, or a non-finite value. Value unchanged. */
        val utilizationIsFailureMarker: Boolean = false
    )

    // ══════════════════════════════════════════════════════════════════════════════════════════════════════════════════
    // INPUT DATA CLASS
    // ══════════════════════════════════════════════════════════════════════════════════════════════════════════════════

    data class WaffleSlabInput(
        val lx: Double = 6000.0,           // mm (shorter span)
        val ly: Double = 7500.0,           // mm (longer span)
        val ribSpacing: Double = 600.0,    // mm (center-to-center)
        val ribWidth: Double = 150.0,      // mm
        val ribHeight: Double = 300.0,     // mm
        val toppingThickness: Double = 50.0,  // mm
        val solidHeadSize: Double = 1000.0,   // mm
        val columnWidth: Double = 400.0,     // mm
        val fcu: Double = 30.0,            // MPa
        val fy: Double = 400.0,            // MPa
        val liveLoad: Double = 3.0,        // kN/m2
        val deadLoad: Double = 3.0,        // kN/m2
        val clearCover: Double = 25.0,     // mm
        /** How the entered panel dimension becomes the rib span used in the analysis. */
        val spanBasis: SpanBasis = SpanBasis.CENTRE_TO_CENTRE,
        /** Width of the support at each side, mm. Needed when [spanBasis] is CLEAR, for the effective span of 6-2-1-1-1(a). */
        val supportWidthMm: Double = 0.0,
        val designCode: DesignCode = DesignCode.ECP,
        /** How the slab is carried. Must be chosen by the user: only ON_BEAMS has scoped internal-rib checks. */
        val supportCase: SupportCase = SupportCase.UNSPECIFIED,
        /**
         * Where the column sits, when the slab is carried on columns.
         *
         * No default position, for the reason [ColumnPlacement] gives: a caller that has not asked the engineer where
         * the column sits cannot pass one. Null means the page did not ask, and the engine refuses the case rather
         * than designing an interior head for what may be an edge column.
         */
        val columnPlacement: ColumnPlacement? = null,
        /**
         * The factored load the column being checked delivers to the head, kN. A design input with no default: a
         * tributary area is a modelling decision that depends on the framing and the spans either side, and ECP 203
         * 6-2-5-7 takes the reaction as given rather than deriving it, so a number the app invented for it would be a
         * value the engineer never entered reaching a punching check. Null means it was not entered, and the edge and
         * corner cases are then refused by name rather than checked on a guess. The interior case does not read it: the
         * panel an interior column carries is the panel the page already describes.
         */
        val columnReactionKn: Double? = null
    )

    enum class SupportCase { UNSPECIFIED, ON_BEAMS, ON_COLUMNS }

    /** Centre-to-centre as entered, or a clear span that is turned into the ECP 203-2025 6-2-1-1-1(a) effective span. */
    enum class SpanBasis { CENTRE_TO_CENTRE, CLEAR }

    companion object {
        /**
         * Bars of one rib as a schedule line: count and diameter per rib, with the row arrangement when there is more than one row.
         * A rib is not a bar at a spacing, so the rib spacing is never printed here.
         */
        /**
         * Right-hand text of a check row. A utilization row carries no unit and a limit of 1.0, so it reads as a
         * percentage; a dimensional row keeps its number and its unit. One decimal on a utilization row turned
         * 0.9911 into "1.0 / 1.0" and hid the very value that made the row fail.
         */
        fun checkRowText(calculated: Double, limit: Double, unit: String): String =
            if (unit.isBlank()) String.format("%.1f%% / %.0f%%", calculated * 100.0, limit * 100.0)
            else String.format("%.1f / %.1f %s", calculated, limit, unit)

        fun ribBarText(rib: RibDesignResult): String {
            val bars = rib.flexureReinforcement.bars
            val dia = rib.flexureReinforcement.diameter
            if (bars <= 0 || dia <= 0) return "no bars"
            val split = if (rib.rowsPerRow.size > 1) " (" + rib.rowsPerRow.joinToString(" + ") + ")" else ""
            return "$bars φ$dia per rib$split"
        }

        /** Result for a case the page refuses because the number would not describe a system the reference covers: one reason, no verdict, no reinforcement. */
        fun refused(reason: String): WaffleSlabResult =
            // The check name is not passed: it defaults to the reason, so a refusal cannot name a different one.
            WaffleSlabResult(isSafe = false, utilizationRatio = 0.0, warnings = listOf("Not designed: $reason"), assessed = false, utilizationIsFailureMarker = true, refusalReason = reason)
    }
}
