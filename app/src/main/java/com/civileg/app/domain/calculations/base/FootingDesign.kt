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
     * تصميم قاعدة منفصلة تحت عمود مع مراعاة حدود الجار.
     *
     * Loads are the two service loads the page collects, dead and live, in kN. The service load the plan and the
     * bearing check use is their sum, D.L. + L.L., and the factored load the strength checks use is built forward
     * from them by the selected code's combination ([LoadCombination.factored]). Neither is derived from the other
     * and neither is recovered by dividing a factored load: there is no factored load on this interface.
     *
     * A call without a dead load refuses ([ServiceLoads] guard); a call that leaves either half out is refused by
     * the page's own input contract before it reaches here.
     */
    fun designIsolatedFooting(
        fcu: Double,
        fy: Double,
        columnWidth: Double,      // mm
        columnDepth: Double,      // mm
        deadLoad: Double,         // kN, D.L. service load entered on the page
        liveLoad: Double,         // kN, L.L. service load entered on the page
        /** kN.m. Still a factored-level moment: no page collects moments, so a service moment has no input yet and
         *  the engines reach it as moment / combination factor. That division is not grounded and is named in the
         *  change report; it needs service moment inputs before an isolated-footing-under-moment page ships. */
        momentX: Double,
        momentY: Double,
        soilBearingCapacity: Double, // kPa
        footingDepth: Double,     // mm
        loadCombination: LoadCombination,
        constraints: BoundaryConstraints = BoundaryConstraints()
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
     * تصميم قاعدة مشتركة لعمودين.
     *
     * Each column carries its own D.L. and L.L. in kN: four numbers, because the two columns do not share a load
     * split. The service loads that place the resultant and size the plan are D.L. + L.L. per column; the factored
     * loads the strength checks use come forward from the same four numbers by the selected code's combination.
     */
    fun designCombinedFooting(
        fcu: Double,
        fy: Double,
        deadLoad1: Double,             // kN, D.L. on column 1
        liveLoad1: Double,             // kN, L.L. on column 1
        deadLoad2: Double,             // kN, D.L. on column 2
        liveLoad2: Double,             // kN, L.L. on column 2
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

    /**
     * تصميم Pile Cap
     */
    fun designPileCap(
        fcu: Double,
        fy: Double,
        pileLoad: Double,
        numberOfPiles: Int,
        pileDiameter: Double,
        columnLoads: Double
    ): FootingDesignResult

    // حدود الكود
    fun getMinFootingThickness(): Double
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
    val code: DesignCode
)

enum class FootingDirection { SHORT, LONG }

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
