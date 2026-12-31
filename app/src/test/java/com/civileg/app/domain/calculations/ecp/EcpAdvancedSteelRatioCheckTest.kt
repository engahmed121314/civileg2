package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.ColumnEndConditions
import com.civileg.app.domain.entities.ColumnType
import com.civileg.app.domain.entities.ConnectedSlabType
import com.civileg.app.domain.entities.EndCondition
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203 6-4-7 (ب) on the result: the longitudinal steel ratio, the cap its position sets, and the verdict.
 *
 * The engine has always checked that cap - it warns when the steel is over it - but the result carried no ratio row, so
 * the card showed the bars and a passing utilization while the only word about the ceiling was in the warnings list.
 * On this column the bars are 8 D25, 3927 mm2, against 3240 mm2 required, and the section is 300 x 300, Ag = 90 000 mm2:
 *
 *   ratio = 3927 / 90 000 = 4.363 per cent
 *   interior cap 4 per cent = 3600 mm2, so 4.363 > 4 and the design fails the ceiling
 *   edge cap 5 per cent = 4500 mm2, so the SAME bars are inside it
 *
 * That pair is the point of the test: one column, one bar set, two positions, two verdicts, and the row says which.
 */
class EcpAdvancedSteelRatioCheckTest {

    private fun design(position: ColumnPosition) = ECPAdvancedColumn().designAdvancedColumn(
        columnPlacement = ColumnPlacement(position),
        columnType = ColumnType.Rectangular(300.0, 300.0),
        fcu = 25.0, fy = 420.0, axialLoad = 1000.0, momentX = 90.0, momentY = 0.0,
        unsupportedLength = 3.0,
        endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
        connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE, braced = true
    )

    @Test
    fun `the interior column reports 4_363 per cent against its 4 per cent cap and fails it`() {
        val r = design(ColumnPosition.INTERIOR)
        val check = r.longitudinalSteelCheck
        assertNotNull("the steel ratio row must be on the result", check)
        val ag = 300.0 * 300.0
        assertEquals("3927 / 90000 = 4.363 per cent", 100.0 * r.reinforcementResult.astProvided / ag, check!!.ratioPercent, 1e-9)
        assertEquals("interior cap of 6-4-7 (ب)", 4.0, check.limitPercent, 1e-9)
        assertFalse("4.363 per cent is over the 4 per cent cap", check.isSafe)
        assertTrue("the basis names the clause and the three caps: ${check.clause}", check.clause.contains("6-4-7"))
    }

    @Test
    fun `the same bars pass at an edge column, whose cap is 5 per cent`() {
        val r = design(ColumnPosition.EDGE)
        val check = r.longitudinalSteelCheck
        assertNotNull("the steel ratio row must be on the result at an edge too", check)
        assertEquals("edge cap of 6-4-7 (ب)", 5.0, check!!.limitPercent, 1e-9)
        assertTrue("the same 4.363 per cent is inside the edge cap", check.isSafe)
    }
}
