// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.frameview

import com.civileg.app.domain.entities.FrameAnalysisResult

/**
 * What a frames surface is actually showing: which solve the numbers come from, and which basis the verdicts were
 * computed on. Both read off the result, never off a separately chosen label, because a label that is its own string is
 * how the two drift apart - the sheet printed "Base solve" beside an envelope design.
 */
object FrameDesignBasis {

    fun label(arabic: Boolean, solve: String?, result: FrameAnalysisResult?): String {
        val forces = if (solve != null) {
            if (arabic) "الحل: $solve" else "Solve: $solve"
        } else {
            if (arabic) "الحل الأساسي" else "Base solve"
        }
        val design = when {
            result == null -> null
            result.designedOnEnvelope -> {
                val count = result.combinationSolves.size
                if (arabic) "التصميم على المغلف" + if (count > 0) " ($count)" else ""
                else "design on envelope" + if (count > 0) " ($count)" else ""
            }
            else -> if (arabic) "التصميم على التوفيقة ${result.designCombination}"
            else "design for ${result.designCombination}"
        }
        return if (design == null) forces else "$forces · $design"
    }

    /** The governing combination per force, for the one line that names what the envelope picked. */
    fun governing(moment: String, shear: String): String = listOfNotNull(
        moment.takeIf { it.isNotBlank() && it != "—" }?.let { "M $it" },
        shear.takeIf { it.isNotBlank() && it != "—" }?.let { "V $it" }
    ).joinToString(" · ")
}
