// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.plan2d

/**
 * Whether the plan on the page can be exported, and when it cannot, why.
 *
 * The page used to keep its export control disabled until something was placed, which is a dead button: it says
 * nothing, and the engineer has to work out for himself which of the page's inputs the button is waiting for. The
 * decision lives here so the control can stay pressable in every state and the page can say the reason in his
 * language, and so a test can hold the rule without a screen.
 *
 * A plan with a grid exports in every other state. A grid with no element on it is still a drawing of his plot with
 * its axes and its dimensions, and the sheet says what it holds; a plan with no grid has nothing to draw and no
 * corner to hang a title block, legend or schedule on, which is the one case the writer refuses too.
 */
object PlanExport {

    /** The reason the plan cannot be exported; null when it can. */
    enum class Refusal {
        /** No bay spacings entered yet, so there are no grid lines to draw. */
        NO_GRID
    }

    fun refusal(state: PlanState): Refusal? = if (state.grid.isEmpty) Refusal.NO_GRID else null
}
