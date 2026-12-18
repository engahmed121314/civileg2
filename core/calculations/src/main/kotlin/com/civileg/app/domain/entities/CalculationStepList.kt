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

    /**
     * The one line a step that did not run shows on the screen: what was not computed, named, with the engine's
     * explanation left behind the control that opens it.
     *
     * A design screen carries numbers, not paragraphs. The engine's sentence is written for the report, where it is
     * printed in full; on the card it is one line a reader can scan, and the line has to name the thing specifically -
     * "not computed" alone leaves a reader with five rows and no way to tell which one they need to open.
     *
     * The name is the sentence up to its first colon, without a trailing clause reference in brackets, and without
     * the engine's leading "not computed" wording if the sentence already carries it.
     */
    fun notComputedName(step: CalculationStep): String {
        val sentence = step.result.trim()
        val head = sentence.substringBefore(": ").trim().ifEmpty { sentence }
        val named = stripTrailingBrackets(head).ifEmpty { head }
        return named.replaceFirstChar { it.lowercaseChar() }
    }

    /** Drops a trailing parenthesised group, nested brackets included: a clause reference belongs behind the
     *  control, not in the line that names the check. */
    private fun stripTrailingBrackets(text: String): String {
        var end = text.length
        while (end > 0 && text[end - 1] == ')') {
            var depth = 0
            var i = end - 1
            while (i >= 0) {
                if (text[i] == ')') depth++
                else if (text[i] == '(') {
                    depth--
                    if (depth == 0) break
                }
                i--
            }
            if (i < 0) break
            end = i
            while (end > 0 && text[end - 1] == ' ') end--
        }
        return text.substring(0, end).trim()
    }
}
