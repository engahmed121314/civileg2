package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP Tables 6-7 and 6-8 are indexed by the bracing condition, and the advanced column engine used to answer that
 * question itself with a literal `braced = true` - so every column on that page was given the braced row, 15 and 30
 * rectangular against 10 and 23 unbraced, whatever the building was. A braced column is allowed a slimmer section than
 * the same column unbraced, which makes the literal the favourable answer on the one input that decides whether a
 * second-order effect exists at all.
 *
 * The condition is an input now. These tests hold the same column twice and change nothing but that input, so the
 * difference they assert is the input working and not a change in the section.
 */
class EcpAdvancedColumnBracingTest {

    private val engine = ECPAdvancedColumn()

    /** 300 x 600 at 5.0 m, fixed ends: lambda_t / lambda_b 10.83, between the unbraced 10 and the braced 15. */
    private fun design(braced: Boolean) = engine.designAdvancedColumn(
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
        columnType = ColumnType.Rectangular(300.0, 600.0),
        fcu = 30.0, fy = 400.0, axialLoad = 1200.0, momentX = 80.0, momentY = 40.0,
        unsupportedLength = 5.0,
        endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
        connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE, braced = braced
    )

    @Test
    fun `the same column is slender unbraced and short braced, and nothing but the bracing condition differs`() {
        val braced = design(braced = true)
        val unbraced = design(braced = false)
        assertEquals("the geometry and the demand are the same in both", braced.slendernessRatio, unbraced.slendernessRatio, 1e-9)
        assertFalse("lambda 10.83 is below the braced limit of 15", braced.isSlender)
        assertTrue("lambda 10.83 is above the unbraced limit of 10", unbraced.isSlender)
    }

    @Test
    fun `the unbraced column reports the unbraced row and the second-order moment that follows from it`() {
        val unbraced = design(braced = false)
        val notes = unbraced.codeNotes.joinToString("\n")
        assertTrue("the note must name the row it applied: $notes", notes.contains("unbraced building"))
        // The leading comma matters: "unbraced building)" contains "braced building)", so a bare contains() would pass
        // on the very note it is meant to exclude. The phrase as printed is "(rectangular section, lambda_t / lambda_b,
        // unbraced building)".
        assertFalse("a braced note must not appear on an unbraced column", notes.contains(", braced building)"))
        assertTrue("the Table 6-7 limit applied must be the unbraced 10: $notes", notes.contains("> 10.0"))
        assertTrue("the second-order moment must exist once the column is slender", notes.contains("Madd"))
    }

    @Test
    fun `the braced column takes the braced limit and reports no second-order moment`() {
        val braced = design(braced = true)
        val notes = braced.codeNotes.joinToString("\n")
        assertFalse("lambda 10.83 is inside the braced 15, so no slenderness note belongs here: $notes", notes.contains("> 15.0"))
        assertFalse("a short column has no second-order moment to report", notes.contains("Madd"))
    }
}
