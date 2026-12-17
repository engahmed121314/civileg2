package com.civileg.app.domain.calculations.utils

/**
 * The bars the page lets a user add to a flight: the step bars that follow the riser and the tread, and the
 * stirrup cage. They are user inputs, not design output, so the engine cannot know them; every surface that
 * weighs the stair has to be handed them.
 */
data class StairExtraBars(
    val stepBarDiaMm: Double = 0.0,
    val stepBarSpacingMm: Double = 0.0,
    val cageDiaMm: Double = 0.0,
    val cageSpacingMm: Double = 0.0,
    val cageHeightMm: Double = 0.0,
    val cageLengthMm: Double = 0.0
) {
    companion object {
        /** No step bars and no cage: what the engine's own schedule carries. */
        val NONE = StairExtraBars()
    }
}

/**
 * The one place that builds a stair's bar schedule.
 *
 * The screen prints these rows, the report prints them, and the saved design bills their total. While each of
 * those three built its own call to [BbsGenerator.generateStairBbs], the saved design's call left the step-bar
 * and cage arguments at their defaults, so a stair with those bars entered weighed less in the project BOQ than
 * on its own sheet. Nothing could catch that but a test that saves a stair with the bars in it, which is why the
 * call lives here: one function, so the three surfaces cannot drift by an argument.
 */
object StairSchedule {

    /** The scope word stored with a stair design, next to the steel figure it describes. */
    const val SCHEDULE_TOTAL = "SCHEDULE_TOTAL_NOT_FINAL"
    const val NET_FLIGHT_ONLY = "NET_FLIGHT_ONLY_NOT_FINAL"

    fun rows(
        result: CalculatorEngine.StairResult,
        extra: StairExtraBars = StairExtraBars.NONE,
        mark: String = "ST1"
    ): List<BbsEntry> = BbsGenerator.generateStairBbs(
        mark = mark,
        result = result,
        stairWidthMm = result.stairWidthMm,
        stepBarDiaMm = extra.stepBarDiaMm,
        stepBarSpacingMm = extra.stepBarSpacingMm,
        cageDiaMm = extra.cageDiaMm,
        cageSpacingMm = extra.cageSpacingMm,
        cageHeightMm = extra.cageHeightMm,
        cageLengthMm = extra.cageLengthMm
    )

    /** The schedule's total, or null when the schedule is withheld for this result or nothing came back. */
    fun kgOrNull(
        result: CalculatorEngine.StairResult,
        extra: StairExtraBars = StairExtraBars.NONE
    ): Double? = runCatching { rows(result, extra).sumOf { it.totalWeightKg } }
        .getOrNull()
        ?.takeIf { it > 0.0 }

    /**
     * The result as it is saved: the billed steel is the schedule's total for the bars the user entered, and the
     * review carries that same number as its final figure. Without a schedule the result is returned untouched,
     * so a withheld schedule keeps the net flight figure and the qualification that says so.
     */
    fun withBilledSteel(
        result: CalculatorEngine.StairResult,
        extra: StairExtraBars = StairExtraBars.NONE
    ): CalculatorEngine.StairResult {
        val kg = kgOrNull(result, extra) ?: return result
        val review = result.quantityReview ?: return result.copy(steelWeight = kg)
        return result.copy(steelWeight = kg, quantityReview = review.copy(finalSteelKg = kg))
    }

    /** What the saved design states its steel figure is: the schedule's total, or the net flight segments. */
    fun quantityScope(result: CalculatorEngine.StairResult): String =
        if (result.quantityReview?.fabricationScheduleAvailable == true) SCHEDULE_TOTAL else NET_FLIGHT_ONLY
}
