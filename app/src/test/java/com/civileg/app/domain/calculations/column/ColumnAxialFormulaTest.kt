// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.ecp.ECPColumn
import com.civileg.app.domain.calculations.testCalculatorEngine
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.civileg.app.domain.calculations.ColumnPosition

/**
 * The axial capacity step printed "Pu = 0.8·(0.67fcu/γc·Ac + fy/γs·As)" while the engine computes Eq [4-12-a] as printed
 * on 4-2-1-3: Pu = 0.35 fcu (Ac - Asc) + 0.67 fy Asc, with fy not above 420 N/mm2. Those are two different sets of
 * constants, not one expression rounded - 0.8 x 0.67 / 1.5 = 0.357 against 0.35, and fy / 1.15 against 0.67 fy - so an
 * engineer checking the capacity by hand got a different number from the one printed beside it and no way to tell which
 * was the clause. The formula line now prints the clause's own expression, and the engine is unchanged because the print
 * gives 0.35 and 0.67.
 *
 * The two halves are pinned separately: the text the page prints, and the number the clause's expression gives for a
 * known steel area. Together they say the line and the capacity are the same expression.
 */
class ColumnAxialFormulaTest {

    private val engine = testCalculatorEngine()

    private fun design() = engine.designColumn(
        width = 400.0, depth = 400.0, pu = 1500.0, fcu = 30.0, fy = 420.0, code = DesignCode.ECP,
        isCircular = false, clearHeight = 3000.0,
        bracing = ColumnBracing.Braced, alpha1 = 1.0, alpha2 = 1.0
    )

    @Test
    fun thePrintedFormulaCarriesTheClauseConstants() {
        val step = design().calculationSteps.first { it.stepNumber == 4 }
        assertTrue("0.35 on the concrete term: ${step.formula}", step.formula.contains("0.35"))
        assertTrue("0.67 on the steel term: ${step.formula}", step.formula.contains("0.67"))
        assertFalse(
            "and not the paraphrase that was printed: ${step.formula}",
            step.formula.contains("0.8·(0.67")
        )
        assertTrue("the clause it comes from: ${step.formula}", step.formula.contains("4-12-a"))
    }

    /** The engine's number is the clause's expression, with the 420 N/mm2 cap the print puts on fy. */
    @Test
    fun theCapacityIsTheClauseExpression() {
        val fcu = 30.0
        val fy = 420.0
        val ag = 400.0 * 400.0
        val ast = 1600.0
        val expected = (0.35 * fcu * (ag - ast) + 0.67 * fy * ast) / 1000.0
        val capacity = ECPColumn(40.0).calculateAxialCapacity(
            fcu = fcu, fy = fy, width = 400.0, depth = 400.0,
            reinforcementArea = ast, loadCombination = LoadCombination.DEAD_LIVE,
            ColumnPosition.INTERIOR
        )
        assertEquals("Eq [4-12-a] as printed, for As = 1600 mm2", expected, capacity, 1e-6)
    }

    /** The cap is the print's, not the app's: a higher fy must not raise the capacity above the capped value. */
    @Test
    fun theYieldCapIsThePrints() {
        val capped = ECPColumn(40.0).calculateAxialCapacity(
            fcu = 30.0, fy = 420.0, width = 400.0, depth = 400.0,
            reinforcementArea = 1600.0, loadCombination = LoadCombination.DEAD_LIVE,
            ColumnPosition.INTERIOR
        )
        val above = ECPColumn(40.0).calculateAxialCapacity(
            fcu = 30.0, fy = 520.0, width = 400.0, depth = 400.0,
            reinforcementArea = 1600.0, loadCombination = LoadCombination.DEAD_LIVE,
            ColumnPosition.INTERIOR
        )
        assertEquals("fy above 420 does not raise the capacity", capped, above, 1e-9)
    }
}
