// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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
     * Empty when the generator refuses the case, which today is the circular tank (hoop and radial layouts are not
     * modelled and the generator throws rather than issuing a schedule it cannot back). The caller then draws no card
     * and prints no schedule section, so nothing is claimed for that tank.
     */
    fun entries(result: CalculatorEngine.TankResult): List<BbsEntry> {
        // No recorded cover, no schedule: the generator cuts every bar at its own 50 mm fallback, which is the same cover
        // the sheet refuses to print for this design. The page then shows no schedule rather than one built on a cover
        // nobody computed.
        if (result.coverMm <= 0.0) return emptyList()
        return runCatching { BbsGenerator.generateTankBbs(MEMBER_MARK, result) }.getOrDefault(emptyList())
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
                "Wall horizontal bars, each face " +
                    "(\u00d8${horizontal.diameter} @ ${String.format(java.util.Locale.US, "%.0f", horizontal.spacing)} mm): " +
                    "designed by the engine and drawn on the sheet, not in this schedule, so the total above is the " +
                    "wall vertical bars and the base bottom mat only."
            )
        }
    }
}
