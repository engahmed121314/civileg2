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
    val edgeOffsetMm: Double? = null
)

// ══════════════════════════════════════════════════════════════════
// COMPLETE FLAT SLAB RESULT
// ══════════════════════════════════════════════════════════════════

/**
 * The flat slab panel's verdict, as one value.
 *
 * [Complete] and [Failed] carry no reason and [NotAssessed] is never a failure, so a result that both fails and
 * carries a reason cannot be built. That matters because the saved status is derived from this value
 * ([com.civileg.app.db.DesignRepository.saveFlatSlabDesign] stores [key]) and a stored INCOMPLETE is the one status
 * a user reads as "the app did not check this": a failure that carried a reason used to be stored INCOMPLETE, and
 * the project list then printed no verdict at all for it.
 *
 * Persistence: [key] is the only part stored (inputData.assessment, read back by
 * com.civileg.app.db.DesignAssessment), so rows already in a user's database keep their meaning. The result itself
 * is Gson-serialized into Design.results and nothing reads a FlatSlabResult back today; a reopen path would need a
 * type adapter for this sealed field, or would read [key] and rebuild through [of].
 */
sealed interface FlatSlabAssessment {
    /** Stored verbatim: COMPLETE / FAIL / INCOMPLETE, the three values DesignAssessment already reads. */
    val key: String

    /** Every required check ran and passed. */
    data object Complete : FlatSlabAssessment {
        override val key: String get() = "COMPLETE"
    }

    /** A computed check failed. Never carries a reason: a failure is not an unassessed panel. */
    data object Failed : FlatSlabAssessment {
        override val key: String get() = "FAIL"
    }

    /**
     * The method does not apply, or a section cannot be formed, and no check failed. Never a failure.
     * [reasonEn] is the English mirror for the English-only PDF report; null when the engine has none, which keeps
     * the ACI/SBC engine's current behaviour (it prints no English reason).
     */
    data class NotAssessed(val reason: String, val reasonEn: String? = null) : FlatSlabAssessment {
        override val key: String get() = "INCOMPLETE"
    }

    companion object {
        /**
         * The one derivation every producer uses: a known failure outranks an unassessed panel, so [reason] is
         * ignored when [knownFail] is true. Failure first is the order the other status writers in the repository
         * already use.
         */
        fun of(knownFail: Boolean, reason: String?, reasonEn: String?): FlatSlabAssessment = when {
            knownFail -> Failed
            reason != null -> NotAssessed(reason, reasonEn)
            else -> Complete
        }
    }
}

data class FlatSlabResult(
    /** The panel's verdict. [isSafe], [notAssessedReason] and [notAssessedReasonEn] are read from it. */
    val assessment: FlatSlabAssessment,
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
    override val utilizationMarkerCheck: String? = null
) : UtilizationBearing {
    /** True only when every required check ran and passed. Derived from [assessment], so it cannot disagree with it. */
    val isSafe: Boolean get() = assessment is FlatSlabAssessment.Complete

    /** Non-null = verdict is NOT ASSESSED (method not applicable and no known failure). Never a failure. */
    val notAssessedReason: String? get() = (assessment as? FlatSlabAssessment.NotAssessed)?.reason

    /** English mirror of [notAssessedReason] for the English-only PDF report; null whenever the reason is null. */
    val notAssessedReasonEn: String? get() = (assessment as? FlatSlabAssessment.NotAssessed)?.reasonEn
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
