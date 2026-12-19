package com.civileg.app.domain.entities

/**
 * The rows a calculation step prints, from the engine's own step, without a copy in between.
 *
 * The report used to print four things per step and the app copied the engine's step into a five-field shape first. The
 * copy is what lost the calculation: `equation` was filled with the substitution, so the symbols were overwritten and a
 * reader saw numbers with nothing behind them, and the result row appended the unit through a heuristic that dropped it
 * whenever the result carried a diameter sign or no digit, which is why one row read "26.8 kN·m/m" and the next two read
 * "B012" and "408". One rule, three different-looking rows.
 *
 * So the rows are built here, once, from the type the engine writes:
 *
 * - the equation in symbols, as the engine wrote it;
 * - the substitution with the actual numbers, or a sentence saying it was not recorded;
 * - the result with its unit, exactly once, and no rule that decides a unit by looking at the text;
 * - the check the result answers to, when the step is a check, and nothing when it is not.
 */
object CalculationStepRows {

    /** What a step with no substitution prints. Visible on purpose: an absent row is a gap, not a blank line. */
    const val NO_SUBSTITUTION = "substitution not recorded for this step"

    data class Row(val label: String, val text: String)

    /** The equation row: the formula in symbols, as the engine wrote it. */
    const val EQUATION = "Equation"
    const val SUBSTITUTION = "Substitution"
    const val RESULT = "Result"
    const val CHECK = "Check"

    fun rows(step: CalculationStep): List<Row> {
        val out = ArrayList<Row>(4)
        if (step.formula.isNotBlank()) out.add(Row(EQUATION, step.formula))
        out.add(Row(SUBSTITUTION, step.formulaWithValues.ifBlank { NO_SUBSTITUTION }))
        val result = resultWithUnit(step.result, step.unit)
        if (result.isNotEmpty()) out.add(Row(RESULT, result))
        checkRow(step)?.let { out.add(it) }
        return out
    }

    /**
     * The result as the page prints it: the number the engine wrote, then its unit when the engine gave one. No text
     * inspection decides this: a step whose result is a bar callout has no unit on the engine's own record, and a step
     * whose result is a moment has one.
     */
    fun resultWithUnit(result: String, unit: String): String {
        val r = result.trim()
        val u = unit.trim()
        return when {
            r.isEmpty() -> ""
            u.isEmpty() -> r
            else -> "$r $u"
        }
    }

    /**
     * The check the step's result answers to. A step that is not a check prints no check row, and a check that could not
     * run says so instead of reading as a pass.
     *
     * The row is the verdict and nothing else. It used to read "NOT RUN (see the note on this step)", and a step has no
     * note: the reason it could not run is that step's own result, printed on the row above. A pointer to a note that
     * does not exist sends the reader looking for something the sheet never had, so the verdict stands alone.
     */
    private fun checkRow(step: CalculationStep): Row? = when (step.status) {
        StepStatus.CHECK_PASS -> Row(CHECK, "PASS")
        StepStatus.CHECK_FAIL -> Row(CHECK, "FAIL")
        StepStatus.WARNING -> Row(CHECK, "NOT CONFIRMED")
        StepStatus.NOT_RUN -> Row(CHECK, "NOT RUN")
        StepStatus.CALCULATION, StepStatus.INFO, StepStatus.SECTION_HEADER -> null
    }
}
