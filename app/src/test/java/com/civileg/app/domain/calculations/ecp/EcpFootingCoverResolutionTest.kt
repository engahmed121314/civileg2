package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.exposure.CoverOutcome
import com.civileg.app.domain.calculations.exposure.EcpColumnCover
import com.civileg.app.domain.calculations.exposure.EcpCoverGroup
import com.civileg.app.domain.calculations.exposure.EcpDurabilityRow
import com.civileg.app.domain.calculations.exposure.EcpExposureClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The cover an ECP footing is designed on.
 *
 * The first case is the pin: before this change [ECPFooting.getMinCover] answered 50 mm, a constant
 * read from no table, so a footing could be designed on a cover the code does not print. It must
 * refuse instead, naming the two inputs the cover is read from.
 *
 * The rest fix the resolution a footing reads once those inputs are given, which is the same rule the
 * column reads: the larger of Table 4-13 (floored at the largest bar diameter) and the durability row
 * of Tables 2-21 to 2-23 under clause 2-4-3-2-7, with the governing table named. A footing is in Table
 * 4-13's group "all elements except walls and solid slabs", which is [EcpCoverGroup.GENERAL].
 */
class EcpFootingCoverResolutionTest {

    /** Table 4-13, group "all elements except walls and solid slabs", for the four exposure classes. */
    private val table413Above25 = mapOf(
        EcpExposureClass.FIRST to 20.0,
        EcpExposureClass.SECOND to 25.0,
        EcpExposureClass.THIRD to 30.0,
        EcpExposureClass.FOURTH to 40.0
    )
    private val table413AtOrBelow25 = mapOf(
        EcpExposureClass.FIRST to 25.0,
        EcpExposureClass.SECOND to 30.0,
        EcpExposureClass.THIRD to 35.0,
        EcpExposureClass.FOURTH to 45.0
    )

    /** Below every value in both tables, so the largest-bar floor cannot move any of the numbers. */
    private val smallBar = 16.0

    private fun cover(cls: EcpExposureClass, fcu: Double, row: EcpDurabilityRow): CoverOutcome.Cover =
        EcpColumnCover.cover(cls, fcu, smallBar, row, EcpCoverGroup.GENERAL) as CoverOutcome.Cover

    @Test
    fun anEcpFootingWithNoExposureInputHasNoCoverRatherThanAConstant() {
        val footing = ECPFooting()
        val e = assertThrows(IllegalStateException::class.java) { footing.getMinCover() }
        val message = e.message ?: ""
        assertTrue(
            "the refusal names the exposure class: $message",
            message.contains("exposure class", ignoreCase = true)
        )
        assertTrue(
            "and the environment row: $message",
            message.contains("environment row", ignoreCase = true)
        )
    }

    @Test
    fun tableThirteenGovernsWhereTheEnvironmentRowIsBelowIt() {
        // Table 2-21's very dry row gives 20 mm, which is below Table 4-13 for every class on both
        // sides of the 25 N/mm2 split, so the table governs and is named.
        for ((cls, expected) in table413Above25) {
            val read = cover(cls, 26.0, EcpDurabilityRow.CARBONATION_VERY_DRY)
            assertEquals("class ${cls.number} at fcu 26", expected, read.mm, 0.0)
            assertEquals("class ${cls.number} at fcu 26", "Table 4-13", read.governingTable)
        }
        for ((cls, expected) in table413AtOrBelow25) {
            val read = cover(cls, 24.0, EcpDurabilityRow.CARBONATION_VERY_DRY)
            assertEquals("class ${cls.number} at fcu 24", expected, read.mm, 0.0)
            assertEquals("class ${cls.number} at fcu 24", "Table 4-13", read.governingTable)
        }
    }

    @Test
    fun theEnvironmentRowGovernsWhereItIsAboveTableThirteen() {
        // Table 2-21's continuously humid row gives 35 mm. It governs wherever Table 4-13 is below 35.
        val expected = mapOf(
            (EcpExposureClass.FIRST to 26.0) to "Table 2-21",
            (EcpExposureClass.SECOND to 26.0) to "Table 2-21",
            (EcpExposureClass.THIRD to 26.0) to "Table 2-21",
            (EcpExposureClass.FOURTH to 26.0) to "Table 4-13",
            (EcpExposureClass.FIRST to 24.0) to "Table 2-21",
            (EcpExposureClass.SECOND to 24.0) to "Table 2-21",
            // 35 against 35 is a tie, and a tie leaves the table this rule reads directly governing.
            (EcpExposureClass.THIRD to 24.0) to "Table 4-13",
            (EcpExposureClass.FOURTH to 24.0) to "Table 4-13"
        )
        for ((key, governing) in expected) {
            val (cls, fcu) = key
            val read = cover(cls, fcu, EcpDurabilityRow.CARBONATION_HUMID)
            assertEquals("class ${cls.number} at fcu $fcu", governing, read.governingTable)
            val fromTable = if (fcu > 25.0) table413Above25.getValue(cls) else table413AtOrBelow25.getValue(cls)
            assertEquals(
                "class ${cls.number} at fcu $fcu",
                if (governing == "Table 2-21") 35.0 else fromTable,
                read.mm,
                0.0
            )
        }
    }

    @Test
    fun theFootingRowOfTableTwentyOneCarriesTheValuesThePageOffers() {
        // The row the page offers for a footing: 35 mm reinforced, 45 mm prestressed. The print's own
        // example for it is foundations in contact with water.
        assertEquals(35.0, EcpDurabilityRow.CARBONATION_HUMID.coverMm, 0.0)
        assertEquals(45.0, EcpDurabilityRow.CARBONATION_HUMID.prestressedCoverMm, 0.0)
        assertEquals("2-21", EcpDurabilityRow.CARBONATION_HUMID.table.number)
    }
}
