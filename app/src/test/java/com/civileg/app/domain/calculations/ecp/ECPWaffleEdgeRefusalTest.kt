package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The edge refusal names what it is missing, not just that something is missing.
 *
 * The sentence used to say the edge geometry "is not established from the print". That was true when it was written and
 * is not true now: the edge section's polar moment is read from 6-24a with C_AB from 6-24b and C_CD from Fig 6-15's
 * dimension chain. What is still missing is the free-edge distance that Fig 6-13's edge and corner b0 widths are limited
 * by, and the page collects the column's position without it (WaffleSlabScreen builds ColumnPlacement(position) with no
 * offset). A refusal that names that is worth more than one that says the geometry is unknown, because the next reader
 * knows exactly which input to add.
 *
 * The assertion is the whole sentence in whichever language the locale helper returns, so a reworded or truncated
 * refusal fails here.
 */
class ECPWaffleEdgeRefusalTest {

    private fun reasonAt(position: ColumnPosition): String =
        ECPWaffleSlabDesign().design(
            WaffleSlabDesign.WaffleSlabInput(
                supportCase = WaffleSlabDesign.SupportCase.ON_COLUMNS,
                columnPlacement = ColumnPlacement(position)
            )
        ).refusalReason ?: ""

    @Test
    fun `an edge column is refused and the refusal names both inputs the page owes`() {
        val reason = reasonAt(ColumnPosition.EDGE)
        assertTrue("a refusal has to exist: $reason", reason.isNotEmpty())
        assertTrue("it has to name the free-edge distance: $reason",
            reason.contains("free edge") || reason.contains("الحافة الحرة"))
        assertTrue("it has to name the column load: $reason",
            reason.contains("design load the column delivers") || reason.contains("الحمل التصميمي"))
        assertTrue("and it has to say the check itself is not implemented: $reason",
            reason.contains("not implemented yet") || reason.contains("غير منفَّذ بعد"))
    }

    @Test
    fun `a corner column is refused for the same two inputs`() {
        val reason = reasonAt(ColumnPosition.CORNER)
        assertTrue("a refusal has to exist: $reason", reason.isNotEmpty())
        assertTrue(reason.contains("free edge") || reason.contains("الحافة الحرة"))
        assertTrue(reason.contains("design load the column delivers") || reason.contains("الحمل التصميمي"))
    }
}
