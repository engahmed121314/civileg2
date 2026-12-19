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
     * The designed schedule for [result]: wall vertical bars and the base bottom mat for a rectangular tank, the hoop
     * rings and the wall vertical bars for a circular one.
     *
     * Empty when the design records no cover, because every bar in the schedule is cut from that cover. The caller then
     * draws no card and prints no schedule section, so nothing is claimed for that tank.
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
        if (result.type.name.contains("CIRCULAR")) {
            // A circular slab's mat is a mesh whose bar lengths vary with the chord each bar sits on. That layout is not
            // modelled, so the mat is named rather than issued as a figure.
            val base = result.baseReinforcement
            if (base.diameter > 0 && base.spacing > 0.0) {
                add(
                    "Base mat (\u00d8${base.diameter} @ ${String.format(java.util.Locale.US, "%.0f", base.spacing)} mm): " +
                        "designed by the engine and stated in the results, not in this schedule, because a circular slab's " +
                        "mat bars vary in length with the chord they sit on, which is not modelled here."
                )
            }
            // The rings are closed with one lap each, and that lap is inside the cutting length the schedule prints: a
            // length that quietly contains a lap is a length a reader will cut short.
            TankHoopRing.lapMm(result.bondLengths)?.let { lap ->
                add(
                    "Each hoop ring is closed with one lap: ${Math.round(lap)} mm (1.3 Ld, ECP 203 clause 4-2-5-4-1). " +
                        "The ring's cutting length above includes it."
                )
            }
            return@buildList
        }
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
