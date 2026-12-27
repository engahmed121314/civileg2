package com.civileg.app.domain.calculations.stair

import com.civileg.app.domain.calculations.base.STAIR_CONTINUITY_REFUSAL
import com.civileg.app.domain.calculations.base.STAIR_STEP_SUPPORT_CONTRADICTION
import com.civileg.app.domain.calculations.base.StairAnalysisStatus
import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.calculations.base.StairType

/**
 * The statics a stair is designed by. Which one applies follows the support condition and the
 * geometry of the case; it never follows the design code.
 *
 * ECP 203, ACI 318 and SBC 304 differ in the resistances they give, the safety factors they set, the
 * limits they impose and the detailing they require. None of them states anything different about the
 * statics: a cantilever step is M = wu·W²/2 in all three, and a flight between two simple supports is
 * wL²/8 in all three. Routing the case per code is what left ACI and SBC with no answer for a
 * three-flight, a cantilever or a spiral stair while ECP designed all three from the same mechanics.
 *
 * Six statics would also be six copies of the same moment formula, and the next stair type added would
 * have to be written three times. So the case is routed here, once, and each lane keeps what is
 * actually its own: the resistances, the limits and the detailing.
 */
enum class StairStaticsModel(val label: String) {
    /** One-way inclined strip between two simple supports: M = wL²/8, V = wL/2. */
    SIMPLY_SUPPORTED_STRIP("simply supported inclined strip"),

    /**
     * Strip on its supports with the continuity coefficients, declared by CONTINUOUS_OVER_LANDING.
     * Not implemented: no supplied code text grounds a coefficient for a flight over a landing, and
     * the hogging moment at the landing - with the top steel it needs - is produced by no model on
     * this page. A declared continuity is refused rather than designed as something else.
     */
    CONTINUOUS_STRIP("continuous strip on supports"),

    /** Step fixed at the wall or spine, spanning the stair width: M = wu·W²/2, V = wu·W. */
    CANTILEVER_STEP("cantilever step"),

    /** A spiral stair's step is the same cantilever, taken on the walking line: M = wu·W²/2, V = wu·W. */
    SPIRAL_CANTILEVER_STEP("spiral step cantilever on the walking line");

    /** false = the statics is named and refused; the numbers beside it are not that statics. */
    val implemented: Boolean get() = this != CONTINUOUS_STRIP
}

/**
 * One stair analysis: the statics the case declares, the statics the numbers were actually computed
 * by, the numbers, and the status that says whether they may be issued.
 */
data class StairStatics(
    /** The statics the declared case asks for. */
    val declaredModel: StairStaticsModel,
    /**
     * The statics the numbers were computed by. Equal to [declaredModel] except when the declared one
     * is not implemented: a refused continuity still carries the simply supported numbers it could not
     * issue, and this field says which statics they are.
     */
    val computedModel: StairStaticsModel,
    /** The span the member actually has: the flight span, or the stair width for a step model. */
    val analysisSpanM: Double,
    val momentCoefficient: Double,
    val designMomentKNmPerM: Double,
    val designShearKNmPerM: Double,
    val reactionKN: Double,
    val status: StairAnalysisStatus,
    /** The sentence the `Case model support` row carries, so the page and the sheet cannot say it differently. */
    val reason: String,
    /** Case-model notes for the calculation record. */
    val notes: List<String>,
    /** true = the step models: the member spans the stair width, and the lane's cantilever rows apply. */
    val isStepModel: Boolean
) {
    /** true = the numbers are a design of the declared case. */
    val issuable: Boolean get() = status != StairAnalysisStatus.UNSUPPORTED_CASE
}

/**
 * Routes a stair case to its statics and computes M, V and the reaction.
 *
 * The inputs are geometry and load only - no code constant reaches this file. [factoredLoadKNm2] is the
 * factored load on the horizontal projection, which is the load the lanes already derive from their own
 * code's load factors; a step model carries the same area load over the stair width.
 */
object StairStaticsAnalysis {

    /** The reason an implemented case reports. One sentence, the same in every lane. */
    const val IMPLEMENTED_REASON: String = "Implemented analysis model for this stair case"

    /** The reason a flight with no declared support reports: the wL²/8 numbers are conservative, not a verified restraint. */
    const val FLIGHT_FALLBACK_REASON: String =
        "No support condition is declared: the flight is analysed simply supported (M = wL²/8) and no " +
            "restraint is credited, so this is the conservative design for the span moment"

    /**
     * @param flightSpanM the span the flight would have if the case is a flight - the lane's own adopted
     *   span (entered span or the discrete run, whichever is larger). Ignored by a step model, whose
     *   member spans the stair width.
     * @param stairWidthM the stair width W: the span of a cantilever or spiral step.
     */
    fun analyse(
        stairType: StairType,
        supportCondition: StairSupportCondition,
        flightSpanM: Double,
        stairWidthM: Double,
        factoredLoadKNm2: Double
    ): StairStatics {
        require(flightSpanM.isFinite() && flightSpanM > 0.0) {
            "flightSpanM must be a positive span in m (was $flightSpanM)"
        }
        require(stairWidthM.isFinite() && stairWidthM > 0.0) {
            "stairWidthM must be a positive width in m (was $stairWidthM)"
        }
        require(factoredLoadKNm2.isFinite() && factoredLoadKNm2 > 0.0) {
            "factoredLoadKNm2 must be a positive factored load in kN/m² (was $factoredLoadKNm2)"
        }
        return when (stairType) {
            StairType.CANTILEVER, StairType.SPIRAL ->
                stepModel(stairType, supportCondition, stairWidthM, factoredLoadKNm2)
            StairType.STRAIGHT, StairType.DOG_LEG, StairType.OPEN_WELL ->
                flight(stairType, supportCondition, flightSpanM, factoredLoadKNm2)
        }
    }

    // ── Step models: the member cantilevers from the wall, spine or central column over the stair width ──

    private fun stepModel(
        type: StairType,
        support: StairSupportCondition,
        widthM: Double,
        wu: Double
    ): StairStatics {
        val model = if (type == StairType.SPIRAL) StairStaticsModel.SPIRAL_CANTILEVER_STEP
        else StairStaticsModel.CANTILEVER_STEP
        val moment = wu * widthM * widthM / 2.0
        val shear = wu * widthM
        val statics = StairStatics(
            declaredModel = model,
            computedModel = model,
            analysisSpanM = widthM,
            momentCoefficient = 0.5,
            designMomentKNmPerM = moment,
            designShearKNmPerM = shear,
            reactionKN = shear,
            status = StairAnalysisStatus.CASE_MODEL_IMPLEMENTED,
            reason = IMPLEMENTED_REASON,
            notes = listOf(stepNote(model, widthM)),
            isStepModel = true
        )
        // A step model reads no support condition, and a declaration that arrives with one is not
        // quietly dropped: a design issued beside a condition it never used tells a reader the
        // declaration was part of the basis. It is refused, with the sentence that says why.
        return if (support == StairSupportCondition.UNSPECIFIED) statics
        else statics.copy(
            status = StairAnalysisStatus.UNSUPPORTED_CASE,
            reason = STAIR_STEP_SUPPORT_CONTRADICTION,
            notes = listOf(stepNote(model, widthM), STAIR_STEP_SUPPORT_CONTRADICTION)
        )
    }

    // ── Flights: a one-way inclined strip, or the continuous strip a declared continuity asks for ──

    private fun flight(
        type: StairType,
        support: StairSupportCondition,
        spanM: Double,
        wu: Double
    ): StairStatics {
        // The strip's statics do not depend on the flight count: a second and a third flight are more
        // strips of the same span, and the entered rise and run describe one of them.
        val moment = wu * spanM * spanM / 8.0
        val shear = wu * spanM / 2.0
        val simplySupported = StairStatics(
            declaredModel = StairStaticsModel.SIMPLY_SUPPORTED_STRIP,
            computedModel = StairStaticsModel.SIMPLY_SUPPORTED_STRIP,
            analysisSpanM = spanM,
            momentCoefficient = 1.0 / 8.0,
            designMomentKNmPerM = moment,
            designShearKNmPerM = shear,
            reactionKN = shear,
            status = StairAnalysisStatus.CASE_MODEL_IMPLEMENTED,
            reason = IMPLEMENTED_REASON,
            notes = listOf(flightNote(type, support)),
            isStepModel = false
        )
        return when (support) {
            // A declared continuity is refused, never replaced: the hogging moment at the landing is
            // not computed, so the top steel the declaration needs is never designed. The numbers
            // carried are the simply supported ones, and the status says they are not that statics.
            StairSupportCondition.CONTINUOUS_OVER_LANDING -> simplySupported.copy(
                declaredModel = StairStaticsModel.CONTINUOUS_STRIP,
                status = StairAnalysisStatus.UNSUPPORTED_CASE,
                reason = STAIR_CONTINUITY_REFUSAL,
                notes = listOf(STAIR_CONTINUITY_REFUSAL)
            )
            StairSupportCondition.SIMPLY_SUPPORTED -> simplySupported
            // No support declared: the same strip, with the restraint it does not credit named.
            StairSupportCondition.UNSPECIFIED -> simplySupported.copy(
                status = StairAnalysisStatus.CONSERVATIVE_FALLBACK_RESTRAINT_UNVERIFIED,
                reason = FLIGHT_FALLBACK_REASON,
                notes = listOf(
                    flightNote(type, support),
                    "Case model: the declared support ${support.name} is not used in the analysis; " +
                        "the flight is taken simply supported"
                )
            )
        }
    }

    private fun flightNote(type: StairType, support: StairSupportCondition): String {
        val declared = support == StairSupportCondition.SIMPLY_SUPPORTED
        return when (type) {
            StairType.STRAIGHT ->
                "Case model: single flight — one-way inclined slab strip (1 m), simply supported, " +
                    "M = wL²/8, V = wL/2 on the horizontal projection"
            StairType.DOG_LEG ->
                "Case model: double flight — each flight is analysed as a one-way inclined strip 1 m wide, " +
                    (if (declared) "simply supported as declared" else "simply supported with no restraint credited") +
                    " (M = wL²/8, V = wL/2 on the horizontal projection), and the landing slab is designed on its own strip"
            // Three flights around the well: the flight count changes the number of strips, not the
            // per-flight design, and the entered rise and run describe one flight.
            StairType.OPEN_WELL ->
                "Case model: open-well (three-flight) stair — each flight is designed as a one-way inclined " +
                    "strip 1 m wide, " + (if (declared) "simply supported between its landings as declared"
                    else "simply supported between its landings with no restraint credited") +
                    ", M = wL²/8, V = wL/2 on the horizontal projection; the entered rise and run describe one " +
                    "flight. The well opening, edge beams, landing beams and any torsional action between " +
                    "flights are not part of this model"
            StairType.CANTILEVER, StairType.SPIRAL -> error("a step model has no flight note")
        }
    }

    private fun stepNote(model: StairStaticsModel, widthM: Double): String {
        val widthMm = "%.0f".format(widthM * 1000)
        return when (model) {
            StairStaticsModel.CANTILEVER_STEP ->
                "Case model: cantilever stair — each step projects from the wall or spine over the stair " +
                    "width $widthMm mm; a 1 m wide strip along the flight is a cantilever of span W, " +
                    "M = wu W^2/2 and V = wu W. The wall or spine anchorage, the torsion of the step group " +
                    "and any edge beam are not part of this model"
            StairStaticsModel.SPIRAL_CANTILEVER_STEP ->
                "Case model: spiral stair — each step is a cantilever from the central column over the stair " +
                    "width $widthMm mm, with the going taken at the walk line; a 1 m wide strip along the walk " +
                    "line is designed for M = wu W^2/2 and V = wu W. The column itself, the step-to-column " +
                    "connection, the varying going across the width and any continuous helical waist with its " +
                    "torsion are not part of this model"
            else -> error("not a step model: $model")
        }
    }
}
