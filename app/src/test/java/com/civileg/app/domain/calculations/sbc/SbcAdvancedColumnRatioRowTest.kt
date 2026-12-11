package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.*
import com.civileg.app.domain.entities.LongitudinalRatioCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-2018 10.6.1.1 and 18.7.4.1 on the advanced column page: the longitudinal steel ratio against the limit that
 * governs it, in both modes. The limit is a hand number - 8 percent in an ordinary column, 6 in a special moment frame
 * column - and the ratio is hand-checkable where the minimum steel governs, because the minimum is 1 percent of Ag by the
 * same clause: 0.01 x 400 x 400 = 1600 mm2 on a 400 x 400.
 */
class SbcAdvancedColumnRatioRowTest {

    private val engine = SBCAdvancedColumn()

    private fun design(width: Double, depth: Double, axialKn: Double, seismic: Boolean) =
        engine.designAdvancedColumn(
            columnType = ColumnType.Rectangular(width, depth), fcu = 30.0, fy = 420.0,
            axialLoad = axialKn, momentX = 40.0, momentY = 20.0, unsupportedLength = 3.0,
            endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
            connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE,
            columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
            isSeismicZone = seismic
        )

    @Test
    fun `an ordinary column is held to 0_08 Ag and prints 10_6_1_1`() {
        val r = design(400.0, 400.0, 300.0, seismic = false)
        val check = r.longitudinalRatioCheck
        assertNotNull("the ratio row is reported on a design that formed", check)
        assertEquals(8.0, check!!.maxPercent, 1e-9)
        assertEquals(1.0, check.minPercent, 1e-9)
        assertTrue("the clause is named: ${check.clause}", check.clause.contains("10.6.1.1"))
        // The ratio is the provided area over Ag, by definition, so the row cannot print a ratio the section was not built
        // at: provided / (400 x 400) x 100.
        assertEquals(r.reinforcementResult.astProvided / 160000.0 * 100.0, check.ratioPercent, 1e-9)
        assertTrue("1 percent is inside 1 to 8", check.isSafe)
    }

    @Test
    fun `a special moment frame column is held to 0_06 Ag and prints 18_7_4_1`() {
        val r = design(400.0, 400.0, 300.0, seismic = true)
        val check = r.longitudinalRatioCheck
        assertNotNull(check)
        assertEquals(6.0, check!!.maxPercent, 1e-9)
        assertEquals(1.0, check.minPercent, 1e-9)
        assertTrue("the clause is named: ${check.clause}", check.clause.contains("18.7.4.1"))
        assertEquals(r.reinforcementResult.astProvided / 160000.0 * 100.0, check.ratioPercent, 1e-9)
        assertTrue("the limit switches on the seismic mode, the ratio does not", check.isSafe)
    }

    @Test
    fun `the band between the two limits fails seismic mode and passes ordinary mode on the same ratio`() {
        // 10000 / 160000 = 6.25 percent by hand: above 18.7.4.1's 0.06 and below 10.6.1.1's 0.08. This is the case the
        // row exists for, and it needs no section the engine can select because the comparison takes the areas.
        val seismic = LongitudinalRatioCheck.of(10000.0, 160000.0, specialMomentFrame = true)
        val ordinary = LongitudinalRatioCheck.of(10000.0, 160000.0, specialMomentFrame = false)
        assertEquals(6.25, seismic.ratioPercent, 1e-9)
        assertEquals(6.0, seismic.maxPercent, 1e-9)
        assertFalse("6.25 percent is above 0.06Ag", seismic.isSafe)
        assertTrue(seismic.clause.contains("18.7.4.1"))
        assertEquals(8.0, ordinary.maxPercent, 1e-9)
        assertTrue("6.25 percent is below 0.08Ag", ordinary.isSafe)
        assertTrue(ordinary.clause.contains("10.6.1.1"))
    }

    @Test
    fun `below the floor fails in both modes`() {
        // 1500 / 160000 = 0.9375 percent, under the 0.01Ag both clauses give.
        val ordinary = LongitudinalRatioCheck.of(1500.0, 160000.0, specialMomentFrame = false)
        val seismic = LongitudinalRatioCheck.of(1500.0, 160000.0, specialMomentFrame = true)
        assertEquals(0.9375, ordinary.ratioPercent, 1e-9)
        assertFalse(ordinary.isSafe)
        assertFalse(seismic.isSafe)
    }

    @Test
    fun `the row is the ratio against its limit, not the cap the capacity helper applies`() {
        // The same section and load in the two modes: one ratio, two limits. A row that restated the capacity helper's
        // 0.08 cap would report the same limit twice.
        val ordinary = design(400.0, 400.0, 300.0, seismic = false).longitudinalRatioCheck!!
        val seismic = design(400.0, 400.0, 300.0, seismic = true).longitudinalRatioCheck!!
        assertEquals(ordinary.ratioPercent, seismic.ratioPercent, 1e-9)
        assertTrue("the limits differ by mode", ordinary.maxPercent > seismic.maxPercent)
    }
}
