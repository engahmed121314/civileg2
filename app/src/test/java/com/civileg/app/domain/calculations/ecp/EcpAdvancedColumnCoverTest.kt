package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.calculations.exposure.EcpColumnInputs
import com.civileg.app.domain.calculations.exposure.EcpDurabilityRow
import com.civileg.app.domain.calculations.exposure.EcpExposureClass
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The advanced column is sized on a cover read from ECP 203-2025, not on the engine constant of 40 mm.
 *
 * The constant was Table 2-21's last row - cycles of wetting and drying - standing for every environment. That is
 * above the print for a dry column (20 and 25 mm) and below it for a chloride or sea-water one (45, 50 and 60 mm),
 * so the same 40 mm was wasting steel on one column and under-covering another, and neither reader could tell from
 * the sheet which of the two had happened.
 *
 * The cover is read by `EcpColumnCover.cover` from Table 4-13 in the column group, floored by clause 2-4-3-2-7
 * against Tables 2-21 to 2-23, with the larger of the two governing. These cases pin the read, the sentence that
 * names the table and the row, and the fact that the number reaches the design rather than stopping at a note.
 */
class EcpAdvancedColumnCoverTest {

    private val fcu = 30.0
    private val fy = 420.0

    private fun design(cover: EcpColumnInputs?) = ECPAdvancedColumn(cover).designAdvancedColumn(
        columnType = ColumnType.Rectangular(400.0, 400.0),
        fcu = fcu,
        fy = fy,
        axialLoad = 1500.0,
        momentX = 60.0,
        momentY = 0.0,
        unsupportedLength = 3.0,
        endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
        connectedSlab = ConnectedSlabType.SOLID,
        hasCap = false,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE,
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
        braced = true
    )

    /**
     * Class 3 at fcu 30 is 30 mm in Table 4-13, and Table 2-21's moderate-humidity row is 35 mm, so the durability
     * floor governs. 40 mm was this column's cover before, and 35 is the number the print gives it.
     */
    @Test
    fun theDurabilityFloorGovernsWhenItIsAboveTable413() {
        val r = design(
            EcpColumnInputs(EcpExposureClass.THIRD, fcu, EcpDurabilityRow.CARBONATION_MODERATE)
        )
        val note = r.codeNotes.firstOrNull { it.startsWith("COVER") }
        assertTrue("a cover note names the number and the table: $note", note != null && note.contains("COVER 35 mm"))
        assertTrue("Table 2-21's row is the one that won: $note", note!!.contains("Table 2-21"))
        assertTrue("the row's own condition is printed: $note", note.contains("moderate humidity"))
    }

    /**
     * Class 4 at fcu 30 is 40 mm in Table 4-13, above Table 2-21's 25 mm dry row, so the table governs and the row
     * that lost is not named as the source. The number here is the same 40 the constant gave, which is the point: the
     * coincidence is what made the constant invisible.
     */
    @Test
    fun table413GovernsWhenItIsAboveTheDurabilityRow() {
        val r = design(
            EcpColumnInputs(EcpExposureClass.FOURTH, fcu, EcpDurabilityRow.CARBONATION_DRY)
        )
        val note = r.codeNotes.firstOrNull { it.startsWith("COVER") }
        assertTrue("Table 4-13 is named: $note", note != null && note.contains("Table 4-13"))
        assertTrue("the cover is the table's 40 mm: $note", note!!.contains("COVER 40 mm"))
    }

    /**
     * The number reaches the design. A 60 mm cover puts the steel 20 mm deeper than a 20 mm one, so the section's
     * moment capacity at the same steel and the same section falls: the check is on the capacity, not on a string,
     * because a cover that only changed a note would leave the design where it was.
     *
     * The values are the engine's own, so the assertion is a direction with a margin rather than a hand number that
     * would have to move whenever the capacity rule does.
     */
    @Test
    fun theCoverReachesTheCapacity() {
        val dry = design(EcpColumnInputs(EcpExposureClass.FIRST, fcu, EcpDurabilityRow.CARBONATION_VERY_DRY))
        val tidal = design(EcpColumnInputs(EcpExposureClass.FIRST, fcu, EcpDurabilityRow.SEA_WATER_TIDAL))
        assertTrue(
            "60 mm must not give the same moment capacity as 20 mm: " +
                "20 mm gives ${dry.momentCapacityX}, 60 mm gives ${tidal.momentCapacityX}",
            tidal.momentCapacityX < dry.momentCapacityX - 1.0
        )
    }

    /**
     * A caller that supplies nothing keeps the engine constant, and the sheet says so instead of implying the table
     * was read. Every test and every call site that predates the page input lands here, so the sentence has to be
     * true for them.
     */
    @Test
    fun noInputsPrintsTheConstantAndSaysTable413WasNotRead() {
        val r = design(null)
        val note = r.codeNotes.firstOrNull { it.startsWith("COVER") }
        assertTrue("the constant is named: $note", note != null && note.contains("COVER 40 mm"))
        assertTrue("and the table is stated as not read: $note", note!!.contains("Table 4-13 was not read"))
        assertTrue(
            "the fallback is a warning, not only a note: ${r.warnings}",
            r.warnings.any { it.contains("Cover not read from ECP 203-2025") }
        )
    }

    /** A design that read its cover from the tables raises no cover warning: the warning belongs to the fallback. */
    @Test
    fun aChosenCoverRaisesNoCoverWarning() {
        val r = design(EcpColumnInputs(EcpExposureClass.THIRD, fcu, EcpDurabilityRow.CARBONATION_MODERATE))
        assertTrue("no cover warning when the cover was read: ${r.warnings}",
            r.warnings.none { it.contains("Cover not read from ECP 203-2025") })
    }

    /** A design that cannot read a cover refuses and names the table, rather than sizing on a number it did not read. */
    @Test
    fun aCoverThatCannotBeReadIsARefusal() {
        val thrown = assertThrows(IllegalArgumentException::class.java) {
            ECPAdvancedColumn(EcpColumnInputs(EcpExposureClass.FIRST, -1.0, EcpDurabilityRow.CARBONATION_VERY_DRY))
        }
        assertTrue("the refusal names the table: ${thrown.message}", thrown.message!!.contains("Table 4-13"))
    }

    /**
     * The footnote floor of Table 4-13 - cover not less than the largest bar - cannot bite on this path yet, because
     * the engine applies it at the 20 mm bar its diagram assumes and no value in the column group is below 20 mm. The
     * smallest value, class 1 at fcu 30, is 20 mm, so the two agree exactly and the tie leaves the table governing.
     * This case pins that: the day a bar is chosen and named, this is the row where the floor starts to move.
     */
    @Test
    fun theFootnoteFloorAndTheSmallestTableValueAgreeAtTheAssumedBar() {
        val r = design(EcpColumnInputs(EcpExposureClass.FIRST, fcu, EcpDurabilityRow.CARBONATION_VERY_DRY))
        val note = r.codeNotes.firstOrNull { it.startsWith("COVER") }
        assertTrue("20 mm from the table, and the floor at a 20 mm bar does not raise it: $note",
            note != null && note.contains("COVER 20 mm") && note.contains("Table 4-13"))
        assertEquals("the bar the floor is applied at is the one number, named once",
            20.0, ECPColumn.NOMINAL_BAR_MM, 0.0)
    }
}
