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
        col2Depth: Double = 400.0,     // mm (col2) — FIX: support different col2 size
        /** Soil modulus Esoil, MPa, from the page. Blank = not entered; feeds only the ECP 203-2025 6-7-3-2 rigidity check. */
        esoilMpa: Double? = null,
        /** Subgrade modulus K, kN/m^3, from the page. Blank = not entered; feeds only the Eq 6-60b spacing alternative. */
        subgradeKnM3: Double? = null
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
    val code: DesignCode,
    /** ECP 203-2025 6-7-3-2: Kr per direction and the 0.5 limit, when the clause was run. Empty = not run on this lane. */
    val rigidityKr: List<Double?> = emptyList(),
    val rigidityLimit: Double = 0.5,
    /** The clause's own note: which condition settled it with its numbers, or why it was not computed. */
    val rigidityNote: String = ""
)

enum class FootingDirection { SHORT, LONG }
