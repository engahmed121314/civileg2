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
    fun stirrup(res: CalculatorEngine.StrapFootingResult): String? =
        if (res.stirrupDiaMm > 0.0 && res.stirrupSpacingMm > 0.0)
            "Ø${res.stirrupDiaMm.toInt()} @ ${res.stirrupSpacingMm.toInt()} mm" else null

    /**
     * سطر تسليح القاعدة: الاتجاهان معًا.
     *
     * One pad, one line, both directions. A strap pad is designed twice - along its length and across its width, each
     * from its own moment, each with its own rate, count and spacing - and the schedule, the priced steel and the
     * drawing's schedule rows all carry both. This line did not: it read the engine's first row and stopped, so the
     * report and the card stated half of the pad's steel as the pad's reinforcement. The two directions stay on one
     * line because they are one pad; two rows would read as two members, which is the shape the single-count defect
     * took in the first place.
     *
     * A pad with no second direction - the isolated and combined paths state none - gives the one row it has, so a
     * caller cannot tell a missing direction from an unstated one by looking for a separator.
     *
     * English only, like every row here: the report is English (ADR-005/009) and the card prints these values as they
     * are, with its own localized labels around them.
     */
    fun padLine(pad: CalculatorEngine.FootingResult): String {
        val along: String = pad.reinforcementBottom.barString
        val across: String? = pad.reinforcementAcross?.barString
        return if (across == null) along else "$along along the length, $across across the width"
    }

    /**
     * The reinforcement rows of the strap report, in the order the screen card shows them.
     *
     * The top row is the one that matters: when the engine refused the top mat, `barString` returns the refusal
     * sentence itself, so a reader of the report alone sees why the drawing shows no top mat instead of a blank.
     */
    fun reportRows(res: CalculatorEngine.StrapFootingResult): LinkedHashMap<String, String> {
        val rows = LinkedHashMap<String, String>()
        rows["Reinforcement 1"] = padLine(res.footing1)
        rows["Reinforcement 2"] = padLine(res.footing2)
        rows["Top Rebar"] = res.strapTopReinforcement.barString
        rows["Bottom Rebar"] = res.strapBottomReinforcement.barString
        stirrup(res)?.let { rows["Stirrups"] = it }
        return rows
    }
}
