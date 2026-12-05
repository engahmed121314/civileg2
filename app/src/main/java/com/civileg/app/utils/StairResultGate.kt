package com.civileg.app.utils

import com.civileg.app.domain.calculations.base.StairAnalysisStatus

/** Single gate for every consumer (result card, drawing, quantities, save, PDF) of a stair result. */
object StairResultGate {
    /** The catch-all's own suggestion repeats the failure title, so it is never shown as the reason. */
    private const val CATCH_ALL_SUGGESTION = "Calculation failed"

    /** A stair result may be presented as a design only when an analysis model exists for the case. */
    fun isDesignUsable(status: StairAnalysisStatus): Boolean = status != StairAnalysisStatus.UNSUPPORTED_CASE

    /** The same gate for a whole result: a failed calculation is never a design, whatever status it carries. */
    fun isDesignUsable(result: com.civileg.app.domain.calculations.utils.CalculatorEngine.StairResult): Boolean =
        !result.calculationFailed && isDesignUsable(result.analysisStatus)

    /**
     * The reason a failed result carries, in the words the page shows, or null when it has none of its own.
     * The failure card and the export refusal both read it, so the reader is told the same thing either way.
     */
    fun failureReason(result: com.civileg.app.domain.calculations.utils.CalculatorEngine.StairResult): String? =
        result.suggestions.firstOrNull { it.isNotBlank() && !it.startsWith(CATCH_ALL_SUGGESTION) }
}
