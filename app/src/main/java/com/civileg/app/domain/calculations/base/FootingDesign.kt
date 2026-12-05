package com.civileg.app.domain.calculations.base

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
        /** Explicit unfactored (service) column load in kN. When null the legacy conversion axialLoad / combination factor is used. */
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
    /** ECP 203-2025 6-7-3-2 rigid-method check, when the engine makes one. Null = no such criterion is read for this code here. */
    val rigidity: FootingRigidity? = null
)

/**
 * ECP 203-2025 6-7-3-2: the rigid method (linear soil pressure) is allowed only when one of its two conditions is met.
 *  (a) Kr = Ec I_B / (Esoil b^3) >= 0.5 (Eq 6-60a), I_B the inertia of the footing per unit length of the strip,
 *  (b) the mean column spacing is below 1.75 / beta, beta = (K b / (4 Ec I))^(1/4) (Eq 6-60b), K the modulus of subgrade reaction.
 * [status] is MET when either condition holds, FAILED when both computed conditions fail, and PENDING when the entered inputs do
 * not settle it (a condition that failed and the other one without its soil value). A footing that is not rigid needs the
 * elastic-foundation analysis of 6-7-3-3. [note] carries the numbers and the clause in plain words.
 */
data class FootingRigidity(
    val status: FootingRigidityStatus,
    val kr: Double?, val krOk: Boolean?,
    val beta: Double?, val meanSpacingMm: Double?, val spacingLimitMm: Double?, val spacingOk: Boolean?,
    val note: String
)

enum class FootingRigidityStatus { MET, FAILED, PENDING }

enum class FootingDirection { SHORT, LONG }
