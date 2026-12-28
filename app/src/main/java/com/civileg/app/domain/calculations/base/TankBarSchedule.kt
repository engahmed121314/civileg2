package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.utils.BbsEntry
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.CalculatorEngine

/**
 * The tank page's one bar schedule: the list the screen's card and the PDF's schedule section both read.
 *
 * [BbsGenerator.generateTankBbs] was written, tested and never called by the app: TankScreen and TankViewModel each
 * passed an empty list, so a designed tank printed no bar schedule anywhere and its only steel figure was the
 * [TankSteelBasis] ratio. Reading this object in both places is what keeps the card and the report on one schedule,
 * the way the strap footing and retaining wall pages already do it.
 */
object TankBarSchedule {

    /** The member mark the tank's bars carry on the page, on the sheet and in the schedule. */
    const val MEMBER_MARK: String = "T1"

    /**
     * The designed schedule for [result].
     *
     * Empty exactly when [refusal] is not null, and then the caller prints that sentence where the table would be. The
     * empty list on its own was the defect: the generator threw for every circular tank, the throw was caught here, and
     * the page, the report and the sheet showed a design with no schedule and no reason - which reads as a design that
     * needed no bars.
     */
    fun entries(result: CalculatorEngine.TankResult): List<BbsEntry> {
        // No recorded cover, no schedule: the generator cuts every bar at its own 50 mm fallback, which is the same cover
        // the sheet refuses to print for this design. The page then shows no schedule rather than one built on a cover
        // nobody computed.
        if (refusal(result) != null) return emptyList()
        return runCatching { BbsGenerator.generateTankBbs(MEMBER_MARK, result) }.getOrDefault(emptyList())
    }

    /**
     * Why [entries] is empty, or null when a schedule is issued.
     *
     * Every case the generator refuses is answered here, so the catch in [entries] cannot hide a reason the page has no
     * way to print: the cover the design never recorded, the circular layout the app does not model, and a result whose
     * wall or base row carries no bar to schedule.
     */
    fun refusal(result: CalculatorEngine.TankResult): String? {
        if (result.coverMm <= 0.0)
            return "NO BAR SCHEDULE: this design recorded no cover, and every bar in a schedule is cut from it."
        BbsGenerator.tankScheduleRefusal(result)?.let { return it }
        val wall = result.wallReinforcement
        val base = result.baseReinforcement
        if (wall.diameter <= 0 || wall.spacing <= 0.0 || base.diameter <= 0 || base.spacing <= 0.0)
            return "NO BAR SCHEDULE: this design returned no wall or base bar to schedule."
        return null
    }

    /**
     * Bar groups the design holds but the schedule does not issue, so the total it prints reads as partial.
     *
     * Printed under the schedule in the report, in the shape [BbsGenerator.combinedFootingBbsWithheld] established.
     * A group the design does not hold is not reported: there is no bar to schedule.
     */
    fun withheld(result: CalculatorEngine.TankResult): List<String> = buildList {
        if (entries(result).isEmpty()) return@buildList  // no schedule at all: there is no total to qualify
        val horizontal = result.wallHorizontalBar
        if (horizontal.diameter > 0 && horizontal.spacing > 0.0) {
            add(
                // No "@" in this sentence, on purpose. A printed text carrying "@" is a callout by this app's own
                // convention (TankSheetBarLine), and the sheet glyph check reads every such text as count, diameter,
                // spacing. This is prose that names a bar group, so it says the diameter and the spacing in words a
                // reader parses and the checker does not mistake for a callout whose count went missing.
                "Wall horizontal bars, each face, \u00d8${horizontal.diameter} at " +
                    "${String.format(java.util.Locale.US, "%.0f", horizontal.spacing)} mm centres: " +
                    "designed by the engine and drawn on the sheet, not in this schedule, so the total above is the " +
                    "wall vertical bars and the base bottom mat only."
            )
        }
    }
}
