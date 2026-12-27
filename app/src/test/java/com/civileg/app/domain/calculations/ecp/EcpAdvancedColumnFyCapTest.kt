// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.ColumnEndConditions
import com.civileg.app.domain.entities.ColumnType
import com.civileg.app.domain.entities.ConnectedSlabType
import com.civileg.app.domain.entities.EndCondition
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 4-2-1-5 item 4 caps a column's longitudinal grade at 420 N/mm2, and the advanced column door enforces
 * it at ECPAdvancedColumn.kt:79 with the same constant, the same tolerance and the same sentence the page's door uses
 * (CalculatorEngine.kt:1318). Nothing pinned that line: a refactor that moved or dropped it would have left the suite
 * green, which is how a guard disappears.
 *
 * The tolerance is pinned on both sides of the cap because a +1e-9 nobody tests is a tolerance somebody removes as
 * noise: exactly 420.0 designs, and 500 is refused. The message assertions are against master's own text
 * (EcpColumnRules.columnFyAboveLimit), which states the clause as "4-2-1-5 ... فقرة 4" - not the Arabic-Indic "٤" a
 * second copy of the sentence used.
 */
class EcpAdvancedColumnFyCapTest {

    private val engine = ECPAdvancedColumn()

    private fun design(fy: Double) = engine.designAdvancedColumn(
        columnType = ColumnType.Rectangular(300.0, 600.0),
        fcu = 30.0, fy = fy, axialLoad = 1000.0,
        momentX = 0.0, momentY = 0.0, unsupportedLength = 3.0,
        endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
        connectedSlab = ConnectedSlabType.FLAT, hasCap = false, inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE,
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR)
    )

    @Test
    fun `a grade of exactly 420 designs at the advanced door`() {
        val r = design(420.0)
        assertTrue(
            "420.0 is the cap, not above it: the +1e-9 tolerance must let it through, ${r.reinforcementResult.numberOfBars} bars",
            r.reinforcementResult.numberOfBars >= 4
        )
    }

    @Test
    fun `a grade of 500 is refused at the advanced door with the clause, the item, the limit and the value`() {
        val e = assertThrows(IllegalArgumentException::class.java) { design(500.0) }
        val m = requireNotNull(e.message) { "the refusal carries a message" }
        assertTrue("the clause is in the message: $m", m.contains("4-2-1-5"))
        assertTrue("the item is in the message: $m", m.contains("فقرة 4"))
        assertTrue("the limit is in the message: $m", m.contains("420"))
        assertTrue("the entered value is in the message: $m", m.contains("500"))
    }
}
