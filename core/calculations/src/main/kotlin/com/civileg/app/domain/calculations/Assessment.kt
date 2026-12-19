package com.civileg.app.domain.calculations

/**
 * One assessment shape for every result that hands a verdict to a screen, a report or a sheet.
 *
 * Three states, and they are not a scale: a result either had every check it lists run and pass, or it has a reason it
 * could not be completed, or a check it ran failed. A page reading a boolean cannot tell the middle state from the
 * other two, which is how a design whose check never ran came to print as a failure this morning and, before that, as
 * a pass.
 *
 * The reasons travel with the state rather than beside it: a state that says "incomplete" and cannot say why is the
 * bare word the app has been removing everywhere.
 *
 * Deliberately NOT here: whether the assessment was audited. "Was it looked at" and "did what ran pass" are two
 * questions, and folding them into one field is what made a page that had not been opened read the same as a page that
 * had. The audit flag stays on the result it belongs to.
 */
sealed interface Assessment {
    /** The reasons the state carries: empty for [Complete], never empty for the other two. */
    val reasons: List<String>

    data object Complete : Assessment {
        override val reasons: List<String> get() = emptyList()
    }

    /** A check the result lists did not run. Not a failure: the design is not finished, and [reasons] says what is missing. */
    data class Incomplete(override val reasons: List<String>) : Assessment

    /** A check the result ran did not pass. [reasons] names the checks that failed. */
    data class Failed(override val reasons: List<String>) : Assessment
}

/** The derivation, in one place, so no surface invents a fourth reading. */
object AssessmentState {
    /**
     * [failedReasons] wins over [incompleteReasons]: a failure is a fact about the design, while an incomplete check is
     * a fact about the assessment, and the reader needs the fact first.
     */
    fun of(failedReasons: List<String>, incompleteReasons: List<String>): Assessment = when {
        failedReasons.isNotEmpty() -> Assessment.Failed(failedReasons)
        incompleteReasons.isNotEmpty() -> Assessment.Incomplete(incompleteReasons)
        else -> Assessment.Complete
    }
}
