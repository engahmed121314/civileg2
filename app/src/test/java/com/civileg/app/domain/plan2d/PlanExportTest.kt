// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.plan2d

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * When the plan can be exported, and what the page says when it cannot.
 *
 * The page used to disable its export control until something was placed, which is a button that says nothing. The
 * decision is here so the control can stay pressable and the page can name the reason, and so this rule is held
 * without a screen: a plan with a grid exports, and a plan with no grid is the one case that has nothing to draw.
 */
class PlanExportTest {

    @Test
    fun `a plan with a grid exports, even before anything is placed`() {
        // A grid with no element on it is still his plot with its axes and its dimensions, and the sheet says what it
        // holds. Refusing it would be the disabled button again, in another form.
        val state = PlanState(grid = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0)))
        assertNull(PlanExport.refusal(state))
    }

    @Test
    fun `a plan with no grid has nothing to draw, and says so`() {
        assertEquals(PlanExport.Refusal.NO_GRID, PlanExport.refusal(PlanState()))
    }

    @Test
    fun `a grid in one direction only is still no grid`() {
        // The writer refuses a plan whose other axis has no bay: there are no lines to hang a dimension chain on.
        assertEquals(PlanExport.Refusal.NO_GRID, PlanExport.refusal(PlanState(grid = GridSpec(listOf(5000.0), emptyList()))))
    }
}
