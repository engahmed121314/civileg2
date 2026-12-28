package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.PanelType
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The flat slab's factored load and static moment, pinned to hand numbers rather than to the engine they feed.
 *
 * Both are the input to the DDM distribution, the strip steel and the punching check below them on the card, so
 * reading them back off the engine proves only that the engine agrees with itself.
 *
 * 6.00 x 7.50 m panel, 250 mm, 400 x 400 mm column, fcu 30, fy 400, live 3.00, finish 2.00, ECP:
 *   self-weight = 25 x 0.250 = 6.25 kN/m2,  total dead = 6.25 + 2.00 = 8.25 kN/m2
 *   wu  = 1.4 x 8.25 + 1.6 x 3.00 = 11.55 + 4.80 = 16.35 kN/m2
 *   Mo  = wu x l2/8 x (l1 - 2d/3)^2, with d the column side over 2/3:
 *     e   = 6.00 - 2 x 0.40/3 = 5.733333 m
 *     Mo,x = 16.35 x 7.50/8 x 5.733333^2 = 503.8525 kN.m
 *     Mo,y = 16.35 x 6.00/8 x (7.50 - 0.266667)^2 = 641.5876 kN.m
 *
 * Step 3 is not pinned here: the column-strip share of Mo is a table coefficient, so a hand number for it would be the
 * table copied into the test.
 */
class FlatSlabDemandStepHandNumbersTest {

    private fun design() = ECPFlatSlab().design(
        FlatSlabInput(
            panelType = PanelType.INTERIOR,
            lx = 6000.0, ly = 7500.0, slabThickness = 250.0,
            columnWidth = 400.0, columnDepth = 400.0,
            fcu = 30.0, fy = 400.0, liveLoad = 3.0, floorFinish = 2.0
        )
    )

    @Test
    fun `the factored load step prints the hand load`() {
        val step = design().calculationSteps.first { it.stepNumber == 1 }
        assertEquals("wu = 16.35 kN/m²", step.formulaWithValues)
        assertEquals("16.35 kN/m²", step.result)
    }

    @Test
    fun `the static moment step prints the hand moments for both directions`() {
        val step = design().calculationSteps.first { it.stepNumber == 2 }
        assertEquals("Mo = wu·l2·ln²/8", step.formula)
        assertEquals("Mo,x = 503.9 kN·m, Mo,y = 641.6 kN·m", step.formulaWithValues)
        assertEquals("Mo = 503.9 kN·m", step.result)
    }
}
