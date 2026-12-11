package com.civileg.app.domain.entities

/**
 * What a calculation steps card shows, decided by state rather than by reading the row's words.
 *
 * The card used to drop every step whose text contained a phrase. That is a text match, not a state: a legitimate
 * row that happened to carry the phrase in a sentence disappeared from the screen while the PDF report - which
 * prints every step it is given - still carried it. Two surfaces of one calculation, disagreeing, with the one the
 * engineer holds in his hand being the one that told the truth.
 *
 * So nothing is hidden here. A check that did not run is a step with [StepStatus.NOT_RUN], and it is listed with the
 * sentence that says which check and why, in the same words the report prints.
 */
object CalculationStepList {

    /** Every step, in step order. Kept as a function of its own so the rule is testable off the screen. */
    fun shown(steps: List<CalculationStep>): List<CalculationStep> = steps.sortedBy { it.stepNumber }

    /** True when this step reports a check the engine did not make. */
    fun reportsNoAssessment(step: CalculationStep): Boolean = step.status == StepStatus.NOT_RUN
}
