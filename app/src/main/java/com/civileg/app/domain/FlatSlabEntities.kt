// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain

import com.civileg.app.domain.entities.CheckDirection
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.UtilizationBearing

// ══════════════════════════════════════════════════════════════════
// ENUMS
// ══════════════════════════════════════════════════════════════════

enum class PanelType(val displayName: String) {
    INTERIOR("Interior Panel"),
    EDGE("Edge Panel"),
    CORNER("Corner Panel")
}

enum class DesignMethod(val displayName: String) {
    DDM("Direct Design Method"),
    EFM("Equivalent Frame Method");

    /**
     * The analysis under the name the governing code itself gives it.
     *
     * ECP 203 has no "Direct Design Method": 6-2-5-4 is the flat slab analysed as continuous frames, and
     * 6-2-5-5 is the assumed (empirical) analysis, which is what the ECP engine computes. The ACI and SBC
     * surfaces keep [displayName] unchanged, character for character. No string here names an edition: the code
     * family is named on every surface already, and the clause number is the part a reader needs.
     */
    fun displayNameFor(code: DesignCode): String = when (code) {
        DesignCode.ECP -> when (this) {
            DDM -> "Assumed (empirical) analysis (6-2-5-5)"
            EFM -> "Equivalent-frame analysis (6-2-5-4; not implemented, empirical 6-2-5-5 computed)"
        }
        else -> displayName
    }

    /** Arabic twin of [displayNameFor], for the bilingual ECP notes. */
    fun displayNameArFor(code: DesignCode): String = when (code) {
        DesignCode.ECP -> when (this) {
            DDM -> "التحليل الفرضي (6-2-5-5)"
            EFM -> "تحليل البلاطات المسطحة كإطارات مستمرة (6-2-5-4)؛ غير مُنفَّذ، والمحسوب هو التحليل الفرضي 6-2-5-5"
        }
        else -> displayName
    }
}

// ══════════════════════════════════════════════════════════════════
// INPUT
// ══════════════════════════════════════════════════════════════════

data class FlatSlabInput(
    val panelType: PanelType = PanelType.INTERIOR,
    val designMethod: DesignMethod = DesignMethod.DDM,
    val lx: Double = 6000.0,           // mm (shorter span)
    val ly: Double = 7500.0,           // mm (longer span)
    val slabThickness: Double = 250.0, // mm
    val dropThickness: Double = 0.0,   // mm (0 = no drop)
    val dropSizeX: Double = 0.0,       // mm
    val dropSizeY: Double = 0.0,       // mm
    val columnWidth: Double = 400.0,   // mm
    val columnDepth: Double = 400.0,   // mm
    val fcu: Double = 30.0,            // MPa
    val fy: Double = 400.0,            // MPa
    val liveLoad: Double = 3.0,        // kN/m2
    val floorFinish: Double = 2.0,     // kN/m2
    val numberOfFloors: Int = 10,
    val clearCover: Double = 25.0,     // mm
    val storyHeight: Double = 3.0,     // m
    /** Clear distance in mm from the column face to the free edge, for the edge and corner outer punching section
     *  (ECP 203-2025 4-2-2-3 item 3-b, Fig 4-14). Null when it was not entered: the outline is then taken on the
     *  column face, the smallest outline and so the most stud rows. Last in the constructor so existing positional
     *  callers keep their meaning. */
    val edgeOffsetMm: Double? = null,
    /** ECP 203-2025 6-2-5-7-2(a): the adjacent span, mm, for the interior-column waiver. The clause prints no base for
     *  its 20%, so the page takes the span - geometry the engineer has - and the evaluator forms the difference on the
     *  shorter of the two. Null means the engineer did not answer, and the waiver then cannot be taken; it is never read
     *  as zero. */
    val adjacentSpanMm: Double? = null,
    /** 6-2-5-7-2(b): the depth of a rigid edge beam, mm, for the exterior-column waiver. Null = not answered. */
    val edgeBeamDepthMm: Double? = null,
    /** 6-2-5-7-2(b): the cantilever slab's projection beyond the column, mm, for the exterior-column waiver.
     *  Null = not answered. */
    val cantileverBeyondColumnMm: Double? = null
)

// ══════════════════════════════════════════════════════════════════
// COMPLETE FLAT SLAB RESULT
// ══════════════════════════════════════════════════════════════════

data class FlatSlabResult(
    val isSafe: Boolean,
    override val utilizationRatio: Double,
    val totalDeadLoad: Double,
    val totalFactoredLoad: Double,
    val panelMomentX: Double,
    val panelMomentY: Double,
    val columnStripMomentPos: Double,
    val columnStripMomentNeg: Double,
    val middleStripMomentPos: Double,
    val middleStripMomentNeg: Double,
    val columnStripWidthX: Double,
    val columnStripWidthY: Double,
    val columnStripTopRebar: RebarResult,
    val columnStripBotRebar: RebarResult,
    val middleStripTopRebar: RebarResult,
    val middleStripBotRebar: RebarResult,
    val punchingShearOk: Boolean,
    val punchingShearVu: Double,
    val punchingShearVc: Double,
    val punchingPerimeter: Double,
    val punchingReinforcement: RebarResult?,
    val dropRequired: Boolean,
    val dropThickness: Double,
    /** Whether the design took the entered drop panel. False when no drop was entered and false when one was
     *  entered but failed 6-2-5-2-d, because the drop is then excluded from the flexure and the punching depth -
     *  so a sheet must not draw it as part of the design. */
    val dropTaken: Boolean = false,
    val deflectionOk: Boolean,
    val deflection: Double,
    val allowableDeflection: Double,
    val concreteVolumePerPanel: Double,
    val steelWeightPerPanel: Double,
    val warnings: List<String> = emptyList(),
    /** English twin of [warnings], index-parallel; empty on a result that is not migrated (the export then prints [warnings]). */
    val warningsEn: List<String>? = emptyList(), // null when the row predates the field (a restored design)
    val codeNotes: List<String> = emptyList(),
    val safetyChecks: List<SafetyCheckItem> = emptyList(),
    val calculationSteps: List<com.civileg.app.domain.entities.CalculationStep> = emptyList(),
    /** Y-direction reinforcement (null for engines that design X only). */
    val columnStripTopRebarY: RebarResult? = null,
    val columnStripBotRebarY: RebarResult? = null,
    val middleStripTopRebarY: RebarResult? = null,
    val middleStripBotRebarY: RebarResult? = null,
    /** false = deflection was NOT ASSESSED; deflectionOk/deflection/allowableDeflection are then meaningless. */
    val deflectionAssessed: Boolean = true,
    /** Non-null = verdict is NOT ASSESSED (method not applicable and no known failure). isSafe is false then; show this text instead of PASS/FAIL. */
    val notAssessedReason: String? = null,
    /** English mirror of [notAssessedReason] for the English-only PDF report; null whenever the reason is null. */
    val notAssessedReasonEn: String? = null,
    /**
     * The engine's own phrase for what [utilizationRatio] belongs to: "Governing: <check>" when every check in the
     * design was assessed, "Largest assessed: <check>" when at least one check was not (e.g. "Governing: flexure,
     * Col-strip bottom (X)"). The screen row and the report row print this one string verbatim. Null on engines
     * that do not name a basis.
     */
    val utilizationBasis: String? = null,
    /** TRUE when [utilizationRatio] is the engine's failure placeholder, not a measured ratio.
     *  Declared here, not only on the interface, so a flat slab engine can set the state it reports. */
    override val utilizationIsFailureMarker: Boolean = false,
    /** With the marker: the real ratio when the engine could still form one, else null. */
    override val utilizationMeasuredRatio: Double? = null,
    /** With the marker: the failed or not-formed check by name with its clause, so an n/a is never anonymous. */
    override val utilizationMarkerCheck: String? = null,
    /**
     * ECP 203-2025 6-2-5-5 item هـ: the interior column is designed for 90 per cent of the column-strip negative
     * moment and the exterior column for 50 per cent, per Table 6-5. The clause divides that moment between the upper
     * and lower columns "in proportion to their stiffness" and states no rule for the division, so no split is formed
     * here: this is what the column at that support takes in total, not its share above or below the slab. Null on
     * engines that do not form it.
     */
    val columnMomentInterior: Double? = null,
    /** ECP 203-2025 6-2-5-5 item هـ: 50 per cent of the column-strip negative moment at the exterior support. */
    val columnMomentExterior: Double? = null
) : UtilizationBearing {
    /**
     * The bar label a surface may print for each strip, or null when the result is a refusal and no bar was designed.
     *
     * The four rebar fields are non-null by type, so a refused panel carries a zero bar in each of them, and every
     * surface that printed them printed "0φ0@0 mm". These are the only labels a card, a drawing, a schedule or an
     * export may read, and on a refusal there are none.
     */
    val columnStripTopBarLabel: String? get() = if (notAssessedReason != null) null else columnStripTopRebar.barString
    val columnStripBotBarLabel: String? get() = if (notAssessedReason != null) null else columnStripBotRebar.barString
    val middleStripTopBarLabel: String? get() = if (notAssessedReason != null) null else middleStripTopRebar.barString
    val middleStripBotBarLabel: String? get() = if (notAssessedReason != null) null else middleStripBotRebar.barString
}

data class SafetyCheckItem(
    val name: String,
    val calculated: Double,
    val limit: Double,
    val unit: String,
    val passed: Boolean,
    /** true = informational comparison row, not a code verdict: it must never count as PASS or FAIL
     *  in any banner, tally or status line. Keep passed=false on such rows so nothing reads them as a pass. */
    val informational: Boolean = false,
    /** Which way the row passes against [limit]: MINIMUM when the limit is a floor (a minimum thickness). */
    val direction: CheckDirection = CheckDirection.CAPACITY
)
