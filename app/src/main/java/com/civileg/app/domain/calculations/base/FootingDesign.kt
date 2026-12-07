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
    /**
     * The second direction of an isolated footing: its own bar selection, designed on its own moment and effective depth, not a
     * fraction of [reinforcement]. Null = the engine designs one direction only, and no surface may print a second.
     */
    val reinforcementSecondary: ReinforcementResult? = null,
    val punchingShearCheck: ShearCheckResult,
    /** One-way shear at d/2 from the column face, when the engine computes it (ECP combined today). Null = the engine does not expose it,
     *  and the screen must not invent a row for it. */
    val oneWayShearCheck: ShearCheckResult? = null,
    val isSafe: Boolean,
    val warnings: List<String> = emptyList(),
    /**
     * Set when the design is refused because the bar diameter and the effective depth did not settle against each other: the layout
     * and the flexure result would describe two different bars. No sheet, drawing or schedule row is printed from such a result.
     * The wording is not stored here: [FootingRefusal] builds it once, and the record the screens hold carries it.
     */
    val barIterationUnsettled: Boolean = false,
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
     * The engine's own calculation steps, in the order it computed them, when the engine publishes them. Empty = this code's engine
     * does not publish a basis yet, and the caller must not build one from the engine's note strings.
     */
    val calculationSteps: List<com.civileg.app.domain.entities.CalculationStep> = emptyList()
)

enum class FootingDirection { SHORT, LONG }

/**
 * The refusal reasons, worded once. English first and the Arabic after a separator, the shape the waffle refusals use, so a refusal
 * reads the same on the screen, in the report and in the schedule that declines to print it. The bar-iteration refusal names no
 * clause because no clause governs that iteration: the layout convention (the short direction in the lower layer) is this app's, and
 * the reason says so instead of borrowing a number.
 */
object FootingRefusal {
    const val BAR_ITERATION_PASSES = 5

    fun barIterationUnsettled(lastDiameterMm: Double): String {
        val phi = lastDiameterMm.toInt()
        val en = "The bar diameter did not settle against the effective depth in $BAR_ITERATION_PASSES passes: the last pass " +
            "selected phi$phi for an effective depth computed from a different diameter, so the layout and the flexure result " +
            "describe two different bars. Change the footing thickness or the bar diameter input. " +
            "افتراض تطبيقي وليس اشتراطاً من الكود"
        val ar = "قطر التسليح لم يستقر مقابل العمق الفعال بعد $BAR_ITERATION_PASSES محاولات: " +
            "آخر محاولة اختارت φ$phi لعمق فعال محسوب من قطر آخر، فالتوزيع ونتيجة الانحناء يصفان قضيبين مختلفين. " +
            "غيّر سماكة القاعدة أو قطر التسليح المدخل. " +
            "افتراض تطبيقي وليس اشتراطاً من الكود"
        return "$en / $ar"
    }
}
