package com.civileg.app.domain.calculations.exposure

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Table 2-21's cover column, read from the print: the plain value in each row, because the bracketed one belongs to
 * prestressed concrete by the table's own footnote.
 */
class EcpDurabilityCoverTest {

    @Test
    fun `the five conditions carry the plain cover values in table order`() {
        val expected = listOf(20.0, 25.0, 35.0, 35.0, 40.0)
        assertEquals(expected, EcpCarbonationCondition.entries.map { it.coverMm })
    }

    @Test
    fun `every row names the table it came from and a row of its own`() {
        for (condition in EcpCarbonationCondition.entries) {
            assertEquals("Table 2-21", condition.durability.governingTable)
            assertEquals(condition.labelEn, condition.durability.governingRow)
            assertTrue("${condition.name} has no cover", condition.durability.mm > 0.0)
        }
    }

    @Test
    fun `the durability floor is below Table 4-13's cover for class 4 at fcu 25 so the table governs there`() {
        // 40 mm from Table 2-21's wet-and-dry row against 45 mm from Table 4-13: the greater governs, and this pins
        // that the two axes are not the same number dressed twice.
        val outcome = EcpColumnCover.cover(
            exposureClass = EcpExposureClass.FOURTH,
            fcuNmm2 = 25.0,
            largestBarDiaMm = 16.0,
            durability = EcpCarbonationCondition.WET_AND_DRY_CYCLES.durability
        )
        assertTrue(outcome is CoverOutcome.Cover)
        assertEquals(45.0, (outcome as CoverOutcome.Cover).mm, 0.0)
        assertEquals("Table 4-13", outcome.governingTable)
    }
}
