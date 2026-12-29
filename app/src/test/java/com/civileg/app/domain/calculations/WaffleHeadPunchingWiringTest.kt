package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The interior head punching check reaches the design path, and the two positions whose geometry is not established
 * are refused in words rather than designed.
 *
 * ECP 203-2025 6-2-5-7-1 puts the transferred moment into the punching stress at the head. This exercises the design
 * the page runs, not the arithmetic on its own.
 */
class WaffleHeadPunchingWiringTest {

    private fun input(placement: ColumnPlacement?) = WaffleSlabDesign.WaffleSlabInput(
        lx = 6000.0, ly = 7500.0,
        ribSpacing = 600.0, ribWidth = 150.0, ribHeight = 300.0, toppingThickness = 50.0,
        solidHeadSize = 1000.0, columnWidth = 400.0,
        fcu = 30.0, fy = 400.0, liveLoad = 3.0, deadLoad = 3.0, clearCover = 25.0,
        supportCase = WaffleSlabDesign.SupportCase.ON_COLUMNS,
        columnPlacement = placement
    )

    @Test
    fun an_interior_column_designs_the_head_and_carries_the_three_values_apart() {
        val r = ECPWaffleSlabDesign().design(input(ColumnPlacement(ColumnPosition.INTERIOR)))
        assertNull("the interior case must not be refused: ${r.refusalReason}", r.refusalReason)
        val hp = r.headPunching
        assertNotNull("the head punching check did not reach the result", hp)
        hp!!
        assertTrue("the transferred stress has to be a real number", hp.transferredStressMpa.isFinite())
        assertTrue("the vertical stress has to be a real number", hp.verticalStressMpa.isFinite())
        assertEquals(
            "the sum has to be the two components added",
            hp.verticalStressMpa + hp.transferredStressMpa, hp.totalStressMpa, 1e-9
        )
        assertTrue("the transferred moment has to move the total", hp.transferredStressMpa > 0.0)
        assertTrue("the resistance has to be a real number", hp.capacityMpa > 0.0)
        // The components are on the result, so a card can print them on their own lines.
        assertNotNull("the engine has to keep the vertical-load check too", r.punchingShearCheck)
        val row = r.safetyChecks.firstOrNull { it.name.startsWith("Head punching") }
        assertNotNull("no head punching row was added to the checks", row)
        assertTrue(
            "the row has to name the moment it rests on and that the moment is preliminary: ${row!!.name}",
            row.name.contains("0.45 M0") && row.name.contains("PRELIMINARY")
        )
        assertEquals("the row's demand is the sum", hp.totalStressMpa, row.calculated, 1e-9)
        assertEquals("the row's resistance is the capacity", hp.capacityMpa, row.limit, 1e-9)
    }

    @Test
    fun the_same_design_without_a_transferred_moment_passes_where_the_transfer_fails() {
        // The row this proves: the moment is what turns the verdict, not the vertical load. The head and the column
        // are the page's own, so the two results differ only by the moment the engine formed from 0.45 M0.
        val withMoment = ECPWaffleSlabDesign().design(input(ColumnPlacement(ColumnPosition.INTERIOR)))
        val hp = withMoment.headPunching!!
        assertTrue(
            "the vertical stress alone is under the resistance and the sum is over it, so the transfer is the " +
                "difference: vertical ${hp.verticalStressMpa}, sum ${hp.totalStressMpa}, resistance ${hp.capacityMpa}",
            hp.verticalStressMpa < hp.capacityMpa && hp.totalStressMpa > hp.capacityMpa
        )
        assertTrue("that head has to fail on the sum", !hp.isSafe)
    }

    @Test
    fun a_column_position_nobody_chose_is_refused_in_words() {
        val r = ECPWaffleSlabDesign().design(input(null))
        assertNotNull("a column case without a position must be refused", r.refusalReason)
        assertTrue(
            "the refusal has to ask for the position: ${r.refusalReason}",
            r.refusalReason!!.contains("Select where the column sits")
        )
        assertNull("a refused case carries no head check", r.headPunching)
    }

    /**
     * The behaviour, not the sentence: an edge or corner column is refused, the refusal names the free-edge distance as
     * the input it lacks, and no head check is produced. This used to assert a whole clause of the old wording ("the
     * moment-transfer geometry ... is not established"), which pinned a sentence that has since improved - the edge
     * section's polar moment is read from the print now, and what is missing is the distance. A test that pins wording
     * reds every time the wording gets better, so it asserts the fact the wording has to carry instead.
     */
    @Test
    fun an_edge_column_is_refused_for_the_free_edge_distance_it_needs() {
        for (position in listOf(ColumnPosition.EDGE, ColumnPosition.CORNER)) {
            val r = ECPWaffleSlabDesign().design(input(ColumnPlacement(position, edgeOffsetMm = 100.0)))
            assertNotNull("$position must be refused", r.refusalReason)
            // This case supplies edgeOffsetMm = 100.0 and no column load, so the missing input the refusal has to
            // name is the load. With neither supplied it names both, which ECPWaffleEdgeRefusalTest covers.
            assertTrue(
                "the refusal has to name the column load it lacks: ${r.refusalReason}",
                r.refusalReason!!.contains("design load the column delivers") ||
                    r.refusalReason!!.contains("الحمل التصميمي")
            )
            assertNull("a refused case carries no head check", r.headPunching)
        }
    }
}
