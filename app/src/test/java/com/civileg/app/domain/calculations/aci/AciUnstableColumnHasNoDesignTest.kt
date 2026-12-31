package com.civileg.app.domain.calculations.aci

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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A column past 0.75 Pc has no finite magnifier, so it has no design - and the page must not print one.
 *
 * calculateMomentMagnification answers 10.0 when Pu / (0.75 Pc) >= 1, a marker rather than a number. The engine used
 * that marker as a moment: it sized the reinforcement on ten times M, put 200.0 kN.m on the result as the design
 * moment, and the card printed both beside a status row saying the design stops. The refusal withholds all three and
 * says what to do next; these assertions keep it withheld.
 */
class AciUnstableColumnHasNoDesignTest {

    private fun design(section: Double, lengthM: Double, pu: Double) =
        ACIAdvancedColumn().designAdvancedColumn(
            columnType = ColumnType.Rectangular(section, section),
            fcu = 24.0, fy = 420.0, axialLoad = pu, momentX = 20.0, momentY = 10.0,
            unsupportedLength = lengthM,
            endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
            connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE,
            columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR)
        )

    @Test
    fun `a column past 0_75 Pc reports no design moment and no bars`() {
        // 300 x 300 at 5.0 m with k = 1.0: Pc = pi^2 x 8.786930e12 / 5000^2 = 3469.0 kN, so 0.75 Pc = 2601.8 kN is
        // below Pu = 3000 kN - past the point where a magnifier exists at all.
        val r = design(300.0, 5.0, 3000.0)
        assertFalse("the engine must report the column as not stable", r.secondOrderStable)
        assertNull("no design moment may be reported for a column with no magnifier", r.designMomentX)
        assertNull("no design moment may be reported for a column with no magnifier", r.designMomentY)
        assertEquals("a refused column contributes no steel to a quantity", 0.0, r.steelWeightPerMeter, 0.0)
        // The same three zeros SBCAdvancedColumn reports for the same event, so a summary reading either page's result
        // cannot print a capacity beside the sentence that says the design stopped.
        assertEquals("no axial capacity on a refused design", 0.0, r.axialCapacity, 0.0)
        assertEquals("no moment capacity about X on a refused design", 0.0, r.momentCapacityX, 0.0)
        assertEquals("no moment capacity about Y on a refused design", 0.0, r.momentCapacityY, 0.0)
        assertTrue(
            "the notes say the weight is withheld rather than leaving a zero unexplained: ${r.codeNotes}",
            r.codeNotes.any { it.contains("A larger section or a shorter effective length") }
        )
        assertTrue("the concrete volume is the section's own and is still reported", r.concreteVolumePerMeter > 0.0)
    }

    @Test
    fun `the stable sibling still reports its design`() {
        // 400 x 400 at 6.0 m: slender (lambda 32.5 against the 22 limit) and stable - Pc = 5702.3 kN, so 0.75 Pc is
        // 4276.7 kN, above Pu = 1000 kN and a magnifier exists. It stays both slender and stable after k = 1.0 lands
        // (lambda 50.0, Pc 2409.4 kN, 0.75 Pc 1807 kN), which is why this is the sibling rather than the 4.0 m column:
        // at 4.0 m the 0.65 factor keeps the column short today and the 1.0 factor makes it slender, so it would test
        // different things before and after that change.
        val r = design(400.0, 6.0, 1000.0)
        assertTrue("this column is stable", r.secondOrderStable)
        assertNotNull("a stable slender column reports its design moment", r.designMomentX)
        assertTrue("and it still carries a steel weight", r.steelWeightPerMeter > 0.0)
    }
}
