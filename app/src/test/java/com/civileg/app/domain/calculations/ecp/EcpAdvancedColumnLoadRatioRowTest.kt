package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Table 6-9's row is selected by the column's load ratio, and the sentence beside the ceiling printed one at 0.50
 * whether or not the table had a row there: the fallback was `topRow?.maxLoadRatio ?: 0.50`, so a column past the
 * table's only ratio was told it had been read against "Table 6-9: 25 at a ratio of 0.50" - a row it is not in, with
 * a limit that does not apply to it. The fallback also put Table 6-8's ceiling in Table 6-9's place.
 *
 * The row is now printed when it exists and named as missing when it does not. Nothing is substituted for it.
 */
class EcpAdvancedColumnLoadRatioRowTest {

    private val engine = ECPAdvancedColumn()

    /**
     * 400 x 800 at fcu 40, fixed ends, unbraced: the condition the unbraced row of 6-9-a is written for.
     *
     * The section was 300 x 600 at fcu 30 and is not any more, and the reason is the refusal row rather than this test.
     * This fixture's nominal column supplies the axial capacity that every load below is a fraction of, and 300 x 600
     * at fcu 30 is now past the singly reinforced limit at these moments - the page refuses it, its axial capacity is
     * zero, and every fraction of zero is zero. Raising the grade to 40 let the nominal column design again, but a
     * design at 0.80 of that column's capacity was refused in turn (1818 kN on a 300 x 600 at fcu 40), so the divisor
     * of the ratio below was still zero. 400 x 800 at fcu 40 designs at every fraction this test asks for, from 0.30 to
     * 0.80, which is what a fixture whose whole subject is the ratio needs. The section moved; no assertion did.
     */
    private fun design(axialLoad: Double) = engine.designAdvancedColumn(
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
        columnType = ColumnType.Rectangular(400.0, 800.0),
        fcu = 40.0, fy = 400.0, axialLoad = axialLoad, momentX = 80.0, momentY = 40.0,
        unsupportedLength = 5.0,
        endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
        connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE, braced = false
    )

    @Test
    fun `inside the table's ratio the row is printed as it stands`() {
        val nominal = design(1200.0)
        val low = design(0.30 * nominal.axialCapacity)
        val notes = low.codeNotes.joinToString("\n")
        assertTrue("the unbraced row of 6-9-a is 25 at 0.50: $notes",
            notes.contains("Table 6-9: 25 at a ratio of 0.50"))
    }

    @Test
    fun `past the table's ratio the sentence says there is no row, and prints none`() {
        val nominal = design(1200.0)
        val high = design(0.80 * nominal.axialCapacity)
        val notes = high.codeNotes.joinToString("\n")
        assertTrue("the sentence says the table has no row here: $notes",
            notes.contains("Table 6-9 has no row at this column's load ratio"))
        assertFalse("no ratio is substituted for the row that does not exist: $notes",
            notes.contains("at a ratio of 0.50"))
        // And the ratio it does print is this column's own, from the capacity the verdict was formed on.
        val own = "%.2f".format(0.80 * nominal.axialCapacity / high.axialCapacity)
        assertTrue("the sentence prints this column's own ratio $own: $notes",
            notes.contains("load ratio of $own"))
        // The relaxation note opens with the limit it is not applying. There is none here, so it says so instead of
        // naming Table 6-8's ceiling as the table's limit.
        assertTrue("the relaxation note says there is no relaxed limit to apply: $notes",
            notes.contains("there is no relaxed limit to apply"))
        assertFalse("and does not name a limit it would have relaxed to: $notes",
            notes.contains("the relaxation to a limit of"))
    }
}
