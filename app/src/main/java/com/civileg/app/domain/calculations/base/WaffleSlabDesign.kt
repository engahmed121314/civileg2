package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.RebarResult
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
     * Design solid head (column head)
     */
    fun designSolidHead(
        fcu: Double,
        fy: Double,
        solidHeadSize: Double,
        ribWidth: Double,
        columnSize: Double,
        axialLoad: Double,
        moment: Double,
        totalDepth: Double = 0.0
    ): SolidHeadDesignResult

    /**
     * Punching shear check at solid head
     */
    fun checkPunchingShear(
        fcu: Double,
        fy: Double,
        solidHeadSize: Double,
        columnSize: Double,
        axialLoad: Double,
        shear: Double,
        totalDepth: Double = 0.0
    ): PunchingShearCheck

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
        val utilizationRatio: Double,
        val warnings: List<String> = emptyList(),
        val codeNotes: List<String> = emptyList(),
        val safetyChecks: List<SafetyCheckItem> = emptyList(),
        val ribDesign: RibDesignResult? = null,
        /** Ribs spanning ly, under the explicitly scoped analysis load. */
        val ribDesignY: RibDesignResult? = null,
        val solidHeadDesign: SolidHeadDesignResult? = null,
        val punchingShearCheck: PunchingShearCheck? = null,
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
        val utilizationIsFailureMarker: Boolean = false,
        /** Set when the page refuses the case because the missing piece would make the number invalid. */
        val refusalReason: String? = null,
        /** The same sentence in Arabic, written by the engine that refused, at the point it refused. */
        val refusalReasonAr: String? = null
    ) {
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
        val verdictAr: String? get() = refusalReasonAr?.let { "لم تُصمَّم الحالة: $it" }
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
        val columnDepth: Double = 400.0,     // mm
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
        val supportCase: SupportCase = SupportCase.UNSPECIFIED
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
        fun refused(reason: String, reasonAr: String = reason): WaffleSlabResult =
            WaffleSlabResult(isSafe = false, utilizationRatio = 0.0, warnings = listOf("Not designed: $reason"), assessed = false, utilizationIsFailureMarker = true, refusalReason = reason, refusalReasonAr = reasonAr)

        /**
         * The input guards the two waffle pages share, as a sentence instead of a throw.
         *
         * Both pages used to run InputGuard and require() on the same nine fields and let the exception out. The
         * page then had no reason to print and no result to hold one, so a refusal reached the screen as a crash or
         * as nothing. The check is the same; what it produces is the reason, in both languages, or null when the
         * input passes.
         */
        fun refusalFor(input: WaffleSlabInput): Pair<String, String>? {
            fun positive(value: Double) = value.isFinite() && value > 0.0
            fun bad(field: String, arabic: String) =
                "$field must be a finite positive number; the case was not designed." to
                    "$arabic يجب أن يكون رقماً منتهياً موجباً؛ لم تُصمَّم الحالة."
            if (!positive(input.fcu)) return bad("fcu", "المقاومة fcu")
            if (!positive(input.fy)) return bad("fy", "إجهاد الخضوع fy")
            if (!positive(input.lx)) return bad("Short span lx", "البحر القصير lx")
            if (!positive(input.ly)) return bad("Long span ly", "البحر الطويل ly")
            if (!positive(input.ribHeight)) return bad("Rib height", "ارتفاع العصب")
            if (!positive(input.ribWidth)) return bad("Rib width", "عرض العصب")
            if (!positive(input.ribSpacing)) return bad("Rib spacing c/c", "تباعد الأعصاب")
            if (!positive(input.clearCover)) return bad("Clear cover", "الغطاء الخالص")
            if (!(input.clearCover < input.ribHeight)) {
                return "Clear cover must be less than the rib height; the case was not designed." to
                    "الغطاء الخالص يجب أن يقل عن ارتفاع العصب؛ لم تُصمَّم الحالة."
            }
            if (!(input.ribSpacing > input.ribWidth)) {
                return "Rib spacing c/c must exceed the rib width; the case was not designed." to
                    "تباعد الأعصاب يجب أن يزيد على عرض العصب؛ لم تُصمَّم الحالة."
            }
            if (!(input.supportWidthMm < input.lx)) {
                return "Support width must be smaller than the span it supports; the case was not designed." to
                    "عرض الارتكاز يجب أن يقل عن البحر الذي يستند إليه؛ لم تُصمَّم الحالة."
            }
            return null
        }
    }
}
