package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins ECP 201 Table 8-A (Annex 8-A) as the page offers it: twelve rows, the factor of each row, and the order
 * the print gives them.
 *
 * The numbers are the table's, read off the print: bearing walls 4.5 / 3.5 / 2.0, simple frames 5.0 / 4.5 / 4.5,
 * moment frames 7.0 / 5.0, the dual system 6.0 / 5.0, other structures 3.0 / 3.5. A page that offers eleven rows,
 * repeats a row, or carries a factor the table does not give fails here rather than in a base shear.
 */
class EcpRSystemTest {

    @Test
    fun theTableHasTwelveRowsWithThePrintedFactors() {
        val rows = EcpRSystem.entries
        assertEquals("Table 8-A has twelve rows", 12, rows.size)

        val printed = listOf(
            4.5, 3.5, 2.0,          // bearing walls: RC shear walls, reinforced masonry, unreinforced masonry
            5.0, 4.5, 4.5,          // simple frames: RC shear walls, reinforced masonry, braced frames
            7.0, 5.0,               // moment frames: adequate ductility, limited ductility
            6.0, 5.0,               // dual system: adequate ductility, limited ductility
            3.0, 3.5                // other: lattice towers, minarets, chimneys and silos
        )
        rows.forEachIndexed { i, row -> assertEquals("row ${i + 1} of Table 8-A", printed[i], row.r, 1e-9) }
    }

    @Test
    fun theOrderIsThePrintsSoTheFirstRowIsBearingWallsWithRcShearWalls() {
        // The table opens with bearing walls and their reinforced concrete shear wall row at 4.5. The page must not
        // reorder it around what is commonest in practice: a list sorted by habit is not the code's list.
        val first = EcpRSystem.entries.first()
        assertEquals(EcpRSystem.BEARING_RC_SHEAR_WALLS, first)
        assertEquals(4.5, first.r, 1e-9)
        assertEquals("Bearing walls", first.groupEn)
        assertEquals("حوائط حاملة", first.groupAr)

        // Groups appear in the table's order and never come back once passed.
        val groups = EcpRSystem.entries.map { it.groupEn }.distinct()
        assertEquals(
            listOf(
                "Bearing walls",
                "Simple frames, lateral resistance from walls or bracing",
                "Moment-resisting frames",
                "Dual system of moment frames and shear walls",
                "Other structures"
            ),
            groups
        )
    }

    @Test
    fun theTwoDuctilityRowsAreDistinctInBothLanguages() {
        // The moment-frame and dual-system pairs differ only in the ductility level, so a label that drops the level
        // would make the two rows indistinguishable in the dropdown.
        assertTrue(EcpRSystem.MOMENT_FRAME_ADEQUATE.label(false) != EcpRSystem.MOMENT_FRAME_LIMITED.label(false))
        assertTrue(EcpRSystem.MOMENT_FRAME_ADEQUATE.label(true) != EcpRSystem.MOMENT_FRAME_LIMITED.label(true))
        assertTrue(EcpRSystem.DUAL_ADEQUATE.label(false) != EcpRSystem.DUAL_LIMITED.label(false))
        assertTrue(EcpRSystem.DUAL_ADEQUATE.label(true) != EcpRSystem.DUAL_LIMITED.label(true))

        // And the label carries the factor the row applies, so it can be checked against the print without a lookup.
        assertTrue(EcpRSystem.MOMENT_FRAME_ADEQUATE.label(false).startsWith("R = 7.0"))
        assertTrue(EcpRSystem.BEARING_REINFORCED_MASONRY.label(true).startsWith("R = 3.5"))
    }

    @Test
    fun everyRowCarriesBothLanguages() {
        EcpRSystem.entries.forEach { row ->
            assertTrue("${row.name} English name", row.nameEn.isNotBlank())
            assertTrue("${row.name} Arabic name", row.nameAr.isNotBlank())
            assertTrue("${row.name} English group", row.groupEn.isNotBlank())
            assertTrue("${row.name} Arabic group", row.groupAr.isNotBlank())
            assertTrue("${row.name} R is a positive factor", row.r >= 1.0)
        }
    }
}
