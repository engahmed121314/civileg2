package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.ReinforcementResult
import com.civileg.app.domain.entities.ShearCheckResult

/**
 * واجهة موحدة لتصميم القواعد حسب أي كود إنشائي
 * تغطي: القواعد المنفصلة، التحقق من قص الاختراق، وحساب التسليح
 */
interface FootingDesign {
    
    /**
     * تصميم قاعدة منفصلة تحت عمود مع مراعاة حدود الجار
     */
    fun designIsolatedFooting(
        fcu: Double,
        fy: Double,
        columnWidth: Double,      // mm
        columnDepth: Double,      // mm
        axialLoad: Double,        // kN
        momentX: Double,          // kN.m
        momentY: Double,          // kN.m
        soilBearingCapacity: Double, // kPa
        footingDepth: Double,     // mm
        loadCombination: LoadCombination,
        constraints: BoundaryConstraints = BoundaryConstraints(),
        /**
         * Unfactored (service) column load in kN. It is not derived from [axialLoad] by dividing by a load factor: the
         * averaged factor assumes dead equals live, and a footing sized on it is off by a few per cent either way (see
         * [com.civileg.app.domain.entities.FootingLoadInput]). The caller passes the entered dead and live loads through the
         * resolver and hands both numbers here.
         */
        serviceAxialLoad: Double? = null
    ): FootingDesignResult

    /**
     * التحقق من قص الاختراق (Punching Shear)
     */
    fun checkPunchingShear(
        fcu: Double,
        columnWidth: Double,
        columnDepth: Double,
        effectiveDepth: Double,
        punchingShearForce: Double,  // kN
        loadCombination: LoadCombination
    ): ShearCheckResult

    /**
     * حساب تسليح القاعدة
     */
    fun calculateFootingReinforcement(
        fcu: Double,
        fy: Double,
        footingWidth: Double,
        footingLength: Double,
        effectiveDepth: Double,
        designMoment: Double,  // kN.m/m
        direction: FootingDirection
    ): ReinforcementResult

    /**
     * تصميم قاعدة مشتركة لعمودين
     */
    fun designCombinedFooting(
        fcu: Double,
        fy: Double,
        axialLoad1: Double,
        axialLoad2: Double,
        distanceBetweenColumns: Double, // mm
        soilBearingCapacity: Double,
        footingDepth: Double,
        loadCombination: LoadCombination,
        columnWidth: Double = 400.0,   // mm (col1)
        columnDepth: Double = 400.0,   // mm (col1)
        col2Width: Double = 400.0,     // mm (col2) — FIX: support different col2 size
        col2Depth: Double = 400.0      // mm (col2) — FIX: support different col2 size
    ): FootingDesignResult

    /**
     * تصميم لبشة (Raft Foundation)
     */
    fun designRaftFoundation(
        fcu: Double,
        fy: Double,
        totalLoads: Double,
        totalArea: Double,
        moments: Pair<Double, Double>,
        soilBearingCapacity: Double,
        raftThickness: Double
    ): FootingDesignResult


    // حدود الكود
    fun getMinFootingThickness(): Double

    /**
     * Clear cover the caller asked for, mm. Set from the user's input; null means the engine uses the
     * one per-code default in [FootingCover]. Every footing kind and the bar schedule read cover through
     * [getMinCover], so a design and its schedule cannot disagree.
     */
    var coverMm: Double?
    fun getMinCover(): Double
    fun getPunchingShearCapacity(fcu: Double, perimeter: Double, effectiveDepth: Double): Double
}

data class BoundaryConstraints(
    val maxLeft: Double? = null,   // mm (Distance from column center to left edge)
    val maxRight: Double? = null,  // mm
    val maxTop: Double? = null,    // mm
    val maxBottom: Double? = null, // mm
    val isCornerColumn: Boolean = false,
    val isEdgeColumn: Boolean = false
)

data class FootingDesignResult(
    val requiredWidth: Double,          // mm
    val requiredLength: Double,         // mm
    val requiredThickness: Double,      // mm
    val soilPressure: Double,           // kPa
    val maxSoilPressure: Double,        // kPa (مع العزم)
    val reinforcement: ReinforcementResult,
    /**
     * The other direction's bottom row, when the engine designed both directions separately.
     *
     * An isolated pad is two-way: the short direction and the long direction carry their own moment, their own
     * required area and therefore their own bar size, spacing and count. Every engine here computes both and then
     * returned only the governing one, which is how one mesh came to be drawn twice and priced twice as if the design
     * had said the second direction carried the same bars. Null means the engine designed no second direction, and
     * then nothing is drawn or priced for it.
     */
    val secondaryReinforcement: ReinforcementResult? = null,
    /** The minimum steel this result was sized against: the number when the engine that computed the design exposes it, or the
     *  statement that it does not. The governing requirement is max(flexure, this), and the minimum is taken on the strip width
     *  the engine chose internally, so a call site cannot reproduce it and must not try. A null here would be a fact about the
     *  code; the sheet needs a fact about the design, which is why this is a typed value and not a nullable number. */
    val minimumSteel: MinimumSteel = MinimumSteel.NotExposed("the engine that sized this footing exposes no minimum steel"),
    val punchingShearCheck: ShearCheckResult,
    /** One-way shear at d/2 from the column face, when the engine computes it (ECP combined today). Null = the engine does not expose it,
     *  and the screen must not invent a row for it. */
    val oneWayShearCheck: ShearCheckResult? = null,
    val isSafe: Boolean,
    val warnings: List<String> = emptyList(),
    val codeNotes: List<String> = emptyList(),
    // Combined footings: hogging (top) steel at columns and per-column transverse strips
    val topReinforcement: ReinforcementResult? = null,
    val transverseReinforcement: List<ReinforcementResult> = emptyList(),
    /** Required checks that could not be computed (no verified method). Non-empty = preliminary result: isSafe covers only the
     *  computed checks, a computed failure still gives isSafe = false and outranks this list. */
    val assessmentIncomplete: List<String> = emptyList(),
    /** The design code this result was computed under, set by the engine that computed it and never by a
     *  screen selection: a drawing or a report reads this field instead of being told the code by its caller. */
    val code: DesignCode,
    /**
     * The refusal, in the shape the cover and waffle refusals use: null unless the engine declined to design at all.
     *
     * A refused design is not a failed design and not a warning: the engine could not produce an answer it stands
     * behind, so nothing downstream may draw it, schedule it, price it or save it. The adapter that turns this into a
     * CalculatorEngine.FootingResult copies both sentences across, which is how the screen's own guards see them.
     */
    val refusalEn: String? = null,
    val refusalAr: String? = null
)

enum class FootingDirection { SHORT, LONG }

/** The minimum steel a footing was sized against, as the engine that sized it reports it. */
sealed interface MinimumSteel {
    /** The minimum the engine computed and compared the design with, mm2/m. */
    data class Known(val mm2PerMetre: Double) : MinimumSteel
    /** The engine that produced this design exposes no minimum, and why. No row may substitute a number for it. */
    data class NotExposed(val reason: String) : MinimumSteel
}

/**
 * The isolated footing steel quantity this app issues: the designed bars x the plan length, so the cover is not
 * deducted and no hook, bend or lap is added. It is a take-off from the designed bars but not the bar schedule
 * total: no footing bar schedule is issued (the page prints the net bar lengths as a comparison only).
 */
/**
 * The combined footing steel quantity this app issues: the designed bars cover to cover (the footing length or width
 * less two 75 mm covers), plus one 12 phi hook on each top bar where it fits between the cover layers, with no laps
 * and no anchorage beyond that hook. It is a take-off from the designed bars, but it is not a bar schedule total: the
 * schedule on this member is issued separately and its cutting lengths exclude the bend arc.
 */
object CombinedFootingSteelBasis {
    /** The sentence the BOQ row and the report print beside the number, so the basis travels with it. */
    val NOTE: String = "designed bars cover to cover (length or width less 2 x 75 mm cover) plus one 12 phi hook on " +
        "each top bar, no laps or anchorage, not the bar schedule total (the schedule excludes the bend arc)"
}

object FootingSteelBasis {
    /** The sentence the page, the BOQ row and the report print beside the number, so the basis travels with it. */
    val NOTE: String = "designed bars x plan length (cover not deducted, no hooks, bends or laps), not a bar " +
        "schedule total (this page prints net straight bar lengths beside it as a comparison only)"
}
