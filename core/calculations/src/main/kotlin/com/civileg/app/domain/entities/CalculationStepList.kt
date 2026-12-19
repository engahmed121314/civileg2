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

    /** Where a step is being read. The explanation is not the same answer on both. */
    enum class Surface { SCREEN, SHEET }

    /**
     * The explanation a step carries: null when it carries none, and the trimmed text when it does.
     *
     * The screen and the report both ask this, so neither can decide on its own that a step has no explanation and the
     * two surfaces cannot drift apart. Blank is no explanation: a space is not a sentence, and a row that opened an
     * empty panel would be the same defect as a row that pointed at a note nobody wrote.
     *
     * The two answers differ on purpose and in one direction only. A screen holds the sentence behind the "!" beside
     * the step, where the reader asks for it. A printed sheet prints the step's numbers and nothing else: the
     * calculation block is the numbers, and prose inside it is what the sheet is not for. So the sheet's answer is null
     * whatever the step carries, and that is this rule's answer rather than a second condition at the printer - a
     * condition there could be replaced with the step's own text by a later change and nobody would see the prose
     * arrive.
     */
    fun detailOf(step: CalculationStep, surface: Surface): String? = when (surface) {
        Surface.SCREEN -> step.detail.trim().ifEmpty { null }
        Surface.SHEET -> null
    }
}
