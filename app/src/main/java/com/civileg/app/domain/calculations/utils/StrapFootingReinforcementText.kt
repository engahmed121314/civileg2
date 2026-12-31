package com.civileg.app.domain.calculations.utils

/**
 * The strap footing's reinforcement lines, written once so the report and the screen card cannot drift apart.
 *
 * Every bar row reads the engine's own [CalculatorEngine.ReinforcementBar.barString]. For a row the engine refused
 * that string IS the refusal sentence ([CalculatorEngine.ReinforcementBar.placementProblem]), so the report carries
 * the engine's words rather than a second sentence written here - the sheet prints the same field under its own
 * heading, and the two surfaces therefore share one source and one wording.
 *
 * English only: the report is English (ADR-005/009). The labels are the English text of the screen's own resources
 * (`lbl_reinf1`, `lbl_reinf2`, `lbl_top_rebar`, `lbl_bottom_rebar`, `stirrups`), so a reader comparing the report
 * with the screen reads the same row names.
 */
object StrapFootingReinforcementText {

    /**
     * The stirrups the sheet schedules as its mark 7, or null when the engine recorded none.
     *
     * Null rather than a sentence: a page whose engine recorded no stirrup draws no sheet at all
     * (`StrapFootingViewModel.buildDxfDrawing` refuses it), so neither surface may print a stirrup line there.
     */
    fun stirrup(res: CalculatorEngine.StrapFootingResult): String? {
        if (res.stirrupDiaMm <= 0.0 || res.stirrupSpacingMm <= 0.0) return null
        val dia = res.stirrupDiaMm.toInt()
        val spacing = res.stirrupSpacingMm.toInt()
        // A stirrup row is a callout: count, diameter, spacing. It printed as "Ø8 @ 200 mm" - a diameter and a spacing
        // with no count - which no reader and no checker can turn into a number of stirrups. The count is the stirrups
        // across the strap span at this spacing, one at each end included; where the design carries no span, the row
        // says so in words rather than inventing a count of one.
        if (res.distanceMm <= 0.0) {
            return "stirrups: spacing $spacing mm, count not stated (the design carries no span)"
        }
        val count = kotlin.math.floor(res.distanceMm / res.stirrupSpacingMm).toInt() + 1
        return "${count}Ø${dia} @ $spacing mm"
    }

    /**
     * The reinforcement rows of the strap report, in the order the screen card shows them.
     *
     * The top row is the one that matters: when the engine refused the top mat, `barString` returns the refusal
     * sentence itself, so a reader of the report alone sees why the drawing shows no top mat instead of a blank.
     */
    fun reportRows(res: CalculatorEngine.StrapFootingResult): LinkedHashMap<String, String> {
        val rows = LinkedHashMap<String, String>()
        rows["Reinforcement 1"] = res.footing1.reinforcementBottom.barString
        rows["Reinforcement 2"] = res.footing2.reinforcementBottom.barString
        rows["Top Rebar"] = res.strapTopReinforcement.barString
        rows["Bottom Rebar"] = res.strapBottomReinforcement.barString
        stirrup(res)?.let { rows["Stirrups"] = it }
        return rows
    }
}
