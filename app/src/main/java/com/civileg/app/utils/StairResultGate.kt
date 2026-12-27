// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.domain.calculations.base.StairAnalysisStatus

/** Single gate for every consumer (result card, drawing, quantities, save, PDF) of a stair result. */
object StairResultGate {
    /** A stair result may be presented as a design only when an analysis model exists for the case. */
    fun isDesignUsable(status: StairAnalysisStatus): Boolean = status != StairAnalysisStatus.UNSUPPORTED_CASE

    /** The same gate for a whole result: a failed calculation is never a design, whatever status it carries. */
    fun isDesignUsable(result: com.civileg.app.domain.calculations.utils.CalculatorEngine.StairResult): Boolean =
        !result.calculationFailed && isDesignUsable(result.analysisStatus)
}
