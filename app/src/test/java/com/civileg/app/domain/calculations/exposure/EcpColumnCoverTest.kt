// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.exposure

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * ECP 203-2025 cover for a column, from the two places the code gives it.
 *
 * Table 4-13, general group: fcu above 25 gives 20, 25, 30, 40 mm for exposure classes 1 to 4, fcu at or below 25
 * gives 25, 30, 35, 45. The walls and solid slabs group gives 20, 20, 25, 35 and 20, 25, 30, 40.
 *
 * Clause 2-4-3-2-7 adds the durability floor of Tables 2-21 to 2-23, and the larger of the two governs. The floor
 * is not decoration and it is not an edge: Table 2-21's second row gives 25 mm where Table 4-13's general group
 * gives 20, and Table 2-22's third row gives 60 mm where it gives 30. So the row the engineer selects changes the
 * answer, and the tests that matter are the ones where the durability table wins.
 */
class EcpColumnCoverTest {

    private fun cover(
        exposureClass: EcpExposureClass,
        fcu: Double,
        row: EcpDurabilityRow = EcpDurabilityRow.CARBONATION_VERY_DRY,
        bar: Double = 16.0,
        group: EcpCoverGroup = EcpCoverGroup.GENERAL
    ) = EcpColumnCover.cover(exposureClass, fcu, bar, row, group)

    // ── The three acceptance cases ────────────────────────────────────────────────────────────────────────────

    @Test
    fun `class 1 at fcu 30 in the very dry row stays 20 mm from Table 4-13`() {
        val r = cover(EcpExposureClass.FIRST, 30.0) as CoverOutcome.Cover
        assertEquals(20.0, r.mm, 0.0)
        assertEquals("Table 4-13", r.governingTable)
        assertTrue(r.governingRow, r.governingRow.contains("class 1") && r.governingRow.contains("above 25"))
    }

    @Test
    fun `class 4 at fcu 25 stays 45 mm from Table 4-13`() {
        val r = cover(EcpExposureClass.FOURTH, 25.0) as CoverOutcome.Cover
        assertEquals(45.0, r.mm, 0.0)
        assertEquals("Table 4-13", r.governingTable)
        assertTrue(r.governingRow, r.governingRow.contains("class 4") && r.governingRow.contains("at or below 25"))
    }

    @Test
    fun `the durability floor wins by 30 mm where Table 4-13 is smaller`() {
        // Class 3 at fcu 30 is 30 mm in Table 4-13; the chloride row for wetting and drying is 60 mm.
        val r = cover(
            EcpExposureClass.THIRD,
            30.0,
            EcpDurabilityRow.CHLORIDES_WET_DRY
        ) as CoverOutcome.Cover
        assertEquals(60.0, r.mm, 0.0)
        assertEquals("Table 2-22", r.governingTable)
        // The print's own wording, which is "chloride salts"; the test looked for "chlorides" and failed on a
        // row that was right.
        assertTrue(r.governingRow, r.governingRow.contains("chloride salts"))
        assertTrue(r.governingRow, r.governingRow.contains("60 mm"))
    }

    // ── The floor where it wins, at the margins that matter ──────────────────────────────────────────────────

    @Test
    fun `the sea water tidal row takes class 1 from 20 mm to 60 mm`() {
        val r = cover(EcpExposureClass.FIRST, 30.0, EcpDurabilityRow.SEA_WATER_TIDAL) as CoverOutcome.Cover
        assertEquals(60.0, r.mm, 0.0)
        assertEquals("Table 2-23", r.governingTable)
    }

    @Test
    fun `the 30 to 50 percent dry row raises class 1 from 20 mm to 25 mm`() {
        // The case the row was first written with, before the durability floor was modelled: in this row the
        // answer is not 20, and Table 2-21 is what raises it.
        val r = cover(EcpExposureClass.FIRST, 30.0, EcpDurabilityRow.CARBONATION_DRY) as CoverOutcome.Cover
        assertEquals(25.0, r.mm, 0.0)
        assertEquals("Table 2-21", r.governingTable)
    }

    @Test
    fun `a durability row equal to the table value leaves Table 4-13 governing`() {
        val r = cover(EcpExposureClass.FIRST, 30.0, EcpDurabilityRow.CARBONATION_VERY_DRY) as CoverOutcome.Cover
        assertEquals(20.0, r.mm, 0.0)
        assertEquals("Table 4-13", r.governingTable)
    }

    @Test
    fun `the durability row governs even after the bar raised the table value`() {
        val r = cover(
            EcpExposureClass.FIRST,
            30.0,
            EcpDurabilityRow.CHLORIDES_MODERATE,
            bar = 32.0
        ) as CoverOutcome.Cover
        assertEquals(45.0, r.mm, 0.0)
        assertEquals("Table 2-22", r.governingTable)
    }

    // ── Table 4-13, both groups, in full ─────────────────────────────────────────────────────────────────────

    @Test
    fun `the general group follows the class with fcu above 25`() {
        assertEquals(20.0, (cover(EcpExposureClass.FIRST, 30.0) as CoverOutcome.Cover).mm, 0.0)
        assertEquals(25.0, (cover(EcpExposureClass.SECOND, 30.0) as CoverOutcome.Cover).mm, 0.0)
        assertEquals(30.0, (cover(EcpExposureClass.THIRD, 30.0) as CoverOutcome.Cover).mm, 0.0)
        assertEquals(40.0, (cover(EcpExposureClass.FOURTH, 30.0) as CoverOutcome.Cover).mm, 0.0)
    }

    @Test
    fun `the general group follows the class with fcu at or below 25`() {
        assertEquals(25.0, (cover(EcpExposureClass.FIRST, 25.0) as CoverOutcome.Cover).mm, 0.0)
        assertEquals(30.0, (cover(EcpExposureClass.SECOND, 25.0) as CoverOutcome.Cover).mm, 0.0)
        assertEquals(35.0, (cover(EcpExposureClass.THIRD, 25.0) as CoverOutcome.Cover).mm, 0.0)
        assertEquals(45.0, (cover(EcpExposureClass.FOURTH, 25.0) as CoverOutcome.Cover).mm, 0.0)
    }

    @Test
    fun `the walls and solid slabs group is the table's other pair of columns`() {
        val walls = EcpCoverGroup.WALLS_AND_SOLID_SLABS
        assertEquals(20.0, (cover(EcpExposureClass.FIRST, 30.0, group = walls) as CoverOutcome.Cover).mm, 0.0)
        assertEquals(20.0, (cover(EcpExposureClass.SECOND, 30.0, group = walls) as CoverOutcome.Cover).mm, 0.0)
        assertEquals(25.0, (cover(EcpExposureClass.THIRD, 30.0, group = walls) as CoverOutcome.Cover).mm, 0.0)
        assertEquals(35.0, (cover(EcpExposureClass.FOURTH, 30.0, group = walls) as CoverOutcome.Cover).mm, 0.0)
        assertEquals(20.0, (cover(EcpExposureClass.FIRST, 25.0, group = walls) as CoverOutcome.Cover).mm, 0.0)
        assertEquals(25.0, (cover(EcpExposureClass.SECOND, 25.0, group = walls) as CoverOutcome.Cover).mm, 0.0)
        assertEquals(30.0, (cover(EcpExposureClass.THIRD, 25.0, group = walls) as CoverOutcome.Cover).mm, 0.0)
        assertEquals(40.0, (cover(EcpExposureClass.FOURTH, 25.0, group = walls) as CoverOutcome.Cover).mm, 0.0)
    }

    @Test
    fun `the row says which group it read`() {
        val general = cover(EcpExposureClass.THIRD, 30.0) as CoverOutcome.Cover
        val walls = cover(EcpExposureClass.THIRD, 30.0, group = EcpCoverGroup.WALLS_AND_SOLID_SLABS)
            as CoverOutcome.Cover
        assertTrue(general.governingRow, general.governingRow.contains("except walls and solid slabs"))
        assertTrue(walls.governingRow, walls.governingRow.contains("walls and solid slabs"))
        assertEquals(30.0, general.mm, 0.0)
        assertEquals(25.0, walls.mm, 0.0)
    }

    @Test
    fun `the largest bar diameter raises the cover and the row says so`() {
        val r = cover(EcpExposureClass.FIRST, 30.0, bar = 32.0) as CoverOutcome.Cover
        assertEquals(32.0, r.mm, 0.0)
        assertEquals("Table 4-13", r.governingTable)
        assertTrue(r.governingRow, r.governingRow.contains("largest bar diameter"))
    }

    // ── Tables 2-21 to 2-23, every row, as the print gives it ────────────────────────────────────────────────

    @Test
    fun `every durability row carries the cover the print gives it`() {
        assertEquals(20.0, EcpDurabilityRow.CARBONATION_VERY_DRY.coverMm, 0.0)
        assertEquals(25.0, EcpDurabilityRow.CARBONATION_DRY.coverMm, 0.0)
        assertEquals(35.0, EcpDurabilityRow.CARBONATION_HUMID.coverMm, 0.0)
        assertEquals(35.0, EcpDurabilityRow.CARBONATION_MODERATE.coverMm, 0.0)
        assertEquals(40.0, EcpDurabilityRow.CARBONATION_WET_DRY.coverMm, 0.0)
        assertEquals(45.0, EcpDurabilityRow.CHLORIDES_MODERATE.coverMm, 0.0)
        assertEquals(50.0, EcpDurabilityRow.CHLORIDES_HUMID.coverMm, 0.0)
        assertEquals(60.0, EcpDurabilityRow.CHLORIDES_WET_DRY.coverMm, 0.0)
        assertEquals(45.0, EcpDurabilityRow.SEA_WATER_AIRBORNE.coverMm, 0.0)
        assertEquals(50.0, EcpDurabilityRow.SEA_WATER_IMMERSED_PRECAST.coverMm, 0.0)
        assertEquals(50.0, EcpDurabilityRow.SEA_WATER_IMMERSED_CAST_IN_PLACE.coverMm, 0.0)
        assertEquals(60.0, EcpDurabilityRow.SEA_WATER_TIDAL.coverMm, 0.0)
    }

    @Test
    fun `every durability row carries the bracketed prestressed value of the same row`() {
        assertEquals(20.0, EcpDurabilityRow.CARBONATION_VERY_DRY.prestressedCoverMm, 0.0)
        assertEquals(25.0, EcpDurabilityRow.CARBONATION_DRY.prestressedCoverMm, 0.0)
        assertEquals(45.0, EcpDurabilityRow.CARBONATION_HUMID.prestressedCoverMm, 0.0)
        assertEquals(45.0, EcpDurabilityRow.CARBONATION_MODERATE.prestressedCoverMm, 0.0)
        assertEquals(50.0, EcpDurabilityRow.CARBONATION_WET_DRY.prestressedCoverMm, 0.0)
        assertEquals(55.0, EcpDurabilityRow.CHLORIDES_MODERATE.prestressedCoverMm, 0.0)
        assertEquals(60.0, EcpDurabilityRow.CHLORIDES_HUMID.prestressedCoverMm, 0.0)
        assertEquals(70.0, EcpDurabilityRow.CHLORIDES_WET_DRY.prestressedCoverMm, 0.0)
        assertEquals(55.0, EcpDurabilityRow.SEA_WATER_AIRBORNE.prestressedCoverMm, 0.0)
        assertEquals(60.0, EcpDurabilityRow.SEA_WATER_IMMERSED_PRECAST.prestressedCoverMm, 0.0)
        assertEquals(60.0, EcpDurabilityRow.SEA_WATER_IMMERSED_CAST_IN_PLACE.prestressedCoverMm, 0.0)
        assertEquals(70.0, EcpDurabilityRow.SEA_WATER_TIDAL.prestressedCoverMm, 0.0)
    }

    @Test
    fun `every durability row carries the table it was printed in`() {
        for (row in EcpDurabilityRow.entries) {
            val expected = when (row) {
                EcpDurabilityRow.CARBONATION_VERY_DRY,
                EcpDurabilityRow.CARBONATION_DRY,
                EcpDurabilityRow.CARBONATION_HUMID,
                EcpDurabilityRow.CARBONATION_MODERATE,
                EcpDurabilityRow.CARBONATION_WET_DRY -> EcpDurabilityTable.CARBONATION

                EcpDurabilityRow.CHLORIDES_MODERATE,
                EcpDurabilityRow.CHLORIDES_HUMID,
                EcpDurabilityRow.CHLORIDES_WET_DRY -> EcpDurabilityTable.CHLORIDES

                EcpDurabilityRow.SEA_WATER_AIRBORNE,
                EcpDurabilityRow.SEA_WATER_IMMERSED_PRECAST,
                EcpDurabilityRow.SEA_WATER_IMMERSED_CAST_IN_PLACE,
                EcpDurabilityRow.SEA_WATER_TIDAL -> EcpDurabilityTable.SEA_WATER
            }
            assertEquals(row.name, expected, row.table)
        }
        assertEquals("2-21", EcpDurabilityTable.CARBONATION.number)
        assertEquals("2-22", EcpDurabilityTable.CHLORIDES.number)
        assertEquals("2-23", EcpDurabilityTable.SEA_WATER.number)
    }

    @Test
    fun `a row never carries a cover below the print's smallest value`() {
        // The floors are 20 mm and up: no row is blank and no row is zero, which is what a missing read looks like.
        for (row in EcpDurabilityRow.entries) {
            assertTrue(row.name, row.coverMm >= 20.0)
            assertTrue(row.name, row.prestressedCoverMm >= row.coverMm)
        }
    }

    // ── Refusals ────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `an fcu that is not positive is refused`() {
        val r = cover(EcpExposureClass.FIRST, 0.0) as CoverOutcome.Refused
        assertTrue(r.reasonEn, r.reasonEn.contains("fcu"))
        assertTrue(r.reasonAr, r.reasonAr.contains("fcu"))
    }

    @Test
    fun `a bar diameter that is not positive is refused`() {
        val r = cover(EcpExposureClass.FIRST, 30.0, bar = 0.0) as CoverOutcome.Refused
        assertTrue(r.reasonEn, r.reasonEn.contains("bar diameter"))
    }

    // ── Table 4-12 and the class bridge ─────────────────────────────────────────────────────────────────────

    @Test
    fun `the class carries the Table 4-12 crack width for the same class`() {
        assertEquals(0.30, EcpExposureClass.FIRST.crackWidthLimitMm, 0.0)
        assertEquals(0.20, EcpExposureClass.SECOND.crackWidthLimitMm, 0.0)
        assertEquals(0.15, EcpExposureClass.THIRD.crackWidthLimitMm, 0.0)
        assertEquals(0.10, EcpExposureClass.FOURTH.crackWidthLimitMm, 0.0)
    }

    @Test
    fun `the class number bridges a caller that already holds the class as a number`() {
        assertEquals(EcpExposureClass.THIRD, EcpExposureClass.of(3))
        try {
            EcpExposureClass.of(5)
            fail("class 5 is not a row in Table 4-11")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("1 to 4"))
        }
    }

    // ── The dispatcher ──────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `ColumnCoverRule reads ECP from the class and the row when it is given them`() {
        val inputs = EcpColumnInputs(
            EcpExposureClass.FIRST,
            30.0,
            EcpDurabilityRow.CARBONATION_VERY_DRY
        )
        val r = ColumnCoverRule.cover(
            DesignCode.ECP,
            Exposure(SurfaceExposure.INTERIOR),
            16.0,
            inputs
        ) as CoverOutcome.Cover
        assertEquals(20.0, r.mm, 0.0)
        assertEquals("Table 4-13", r.governingTable)
    }

    @Test
    fun `ColumnCoverRule refuses ECP when no class is supplied`() {
        val r = ColumnCoverRule.cover(
            DesignCode.ECP,
            Exposure(SurfaceExposure.INTERIOR),
            16.0
        ) as CoverOutcome.Refused
        assertTrue(r.reasonEn, r.reasonEn.contains("Table 4-13"))
    }
}
