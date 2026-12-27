// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 4-2-1-5 item 4 caps the yield stress of a column's longitudinal reinforcement at 420 N/mm2, and the symbol
 * list of 4-2-1-3 carries the same cap inside the definitions of fy and fyp. Two capacities of the same column used to
 * disagree about the same steel: the axial capacity held the entered grade to the cap, while the interaction diagram
 * that sizes the steel and answers the moment verdict was built at the entered grade. A 500 grade therefore had its
 * steel sized against a section the code does not allow, beside an axial capacity formed at 420.
 *
 * These tests are on the live capacities, not on the definition alone. Each of them fails on the tree before
 * [EcpColumnRules.columnFy] was read by the diagram: the diagram, the moment capacity, the steel sized from it and the
 * advanced diagram all move with a grade above the cap there.
 */
class EcpColumnFyOneDefinitionTest {

    private val fcu = 25.0
    private val width = 300.0
    private val depth = 300.0
    private val ast = 1600.0

    @Test
    fun `the definition holds the entered grade to the code ceiling and leaves a grade under it alone`() {
        assertEquals("a grade under the cap is the grade", 360.0, EcpColumnRules.columnFy(360.0), 0.0)
        assertEquals("300 is under the cap", 300.0, EcpColumnRules.columnFy(300.0), 0.0)
        assertEquals("exactly the cap", 420.0, EcpColumnRules.columnFy(420.0), 0.0)
        assertEquals("above the cap", 420.0, EcpColumnRules.columnFy(500.0), 0.0)
        assertEquals("520 is the case the axial formula test pins", 420.0, EcpColumnRules.columnFy(520.0), 0.0)
    }

    @Test
    fun `the rectangular interaction diagram is formed at the cap, not at the entered grade`() {
        val atCap = ECPColumn(40.0).generateInteractionDiagram(fcu, 420.0, width, depth, ast)
        val above = ECPColumn(40.0).generateInteractionDiagram(fcu, 500.0, width, depth, ast)
        assertEquals("the same sweep of neutral-axis depths", atCap.size, above.size)
        atCap.indices.forEach { i ->
            assertEquals("point $i moment", atCap[i].first, above[i].first, 1e-9)
            assertEquals("point $i axial", atCap[i].second, above[i].second, 1e-9)
        }
    }

    @Test
    fun `the moment capacity at an axial load does not rise with a grade above the cap`() {
        val atCap = ECPColumn(40.0).uniaxialMomentCapacity(fcu, 420.0, width, depth, ast, 600.0)
        val above = ECPColumn(40.0).uniaxialMomentCapacity(fcu, 500.0, width, depth, ast, 600.0)
        assertTrue("a capacity is formed at the cap, so this compares two numbers: $atCap", atCap > 0.0)
        assertEquals("500 N/mm2 buys no moment capacity the code does not allow", atCap, above, 1e-9)
    }

    @Test
    fun `the steel the column is sized for does not change with a grade above the cap`() {
        val atCap = ECPColumn(40.0).calculateReinforcement(
            fcu, 420.0, width, depth, 900.0, 60.0, 0.0, LoadCombination.DEAD_LIVE
        )
        val above = ECPColumn(40.0).calculateReinforcement(
            fcu, 500.0, width, depth, 900.0, 60.0, 0.0, LoadCombination.DEAD_LIVE
        )
        assertEquals("the bar count", atCap.numberOfBars, above.numberOfBars)
        assertEquals("the steel area", atCap.astProvided, above.astProvided, 1e-6)
    }
}
