// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.ColumnType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-18 18.7.5.1, 18.7.5.3, 18.7.5.5, Table 18.7.5.4 and Table 25.3.2 for SBCAdvancedColumn.
 * Each expected value is worked from the clause, and each one differs from what the code returned before.
 */
class SBCSeismicConfinementClauseTest {
    private val column = SBCAdvancedColumn()

    private fun confine(width: Double, depth: Double, bar: Double, clearHeightMm: Double) =
        column.designSeismicConfinement(
            columnType = ColumnType.Rectangular(width, depth),
            mainBarDiameter = bar,
            numberOfBars = 8,
            isSpiral = false,
            fy = 420.0,
            fcu = 30.0,
            clearHeightMm = clearHeightMm
        )

    @Test
    fun spacing_is_a_quarter_of_the_minimum_dimension_on_a_300x600_column() {
        // 18.7.5.3(a): 300 / 4 = 75. The old d/4 from the 600 side gave 133, and min with 6 x 20 = 120 and 100 gave 100.
        assertEquals(75.0, confine(300.0, 600.0, 20.0, 3000.0).hoopSpacingHingeZone, 1e-9)
    }

    @Test
    fun spacing_is_capped_by_six_bar_diameters_and_the_so_floor() {
        // 18.7.5.3(b) 6 x 12 = 72 governs over 500 / 4 = 125 and so at 100.
        assertEquals(72.0, confine(500.0, 500.0, 12.0, 3000.0).hoopSpacingHingeZone, 1e-9)
        // 18.7.5.3(c): so taken at its 100 mm floor.
        assertEquals(100.0, confine(600.0, 600.0, 25.0, 3000.0).hoopSpacingHingeZone, 1e-9)
    }

    @Test
    fun lo_follows_18_7_5_1_with_no_development_length_term() {
        // 300 x 600, clear 3000: greatest of 600, 3000/6 = 500, 450.
        assertEquals(600.0, confine(300.0, 600.0, 20.0, 3000.0).confinementZoneLength, 1e-9)
        // a tall column: 6600 / 6 = 1100 governs, which the old formula could not reach.
        assertEquals(1100.0, confine(300.0, 600.0, 20.0, 6600.0).confinementZoneLength, 1e-9)
        // 300 x 300, clear 2000: 450.
        assertEquals(450.0, confine(300.0, 300.0, 20.0, 2000.0).confinementZoneLength, 1e-9)
    }

    @Test
    fun spacing_beyond_lo_is_the_lesser_of_six_bars_and_150() {
        // 18.7.5.5: min(6 x 20, 150) = 120. The old min(2 s, 150) gave 150.
        assertEquals(120.0, confine(300.0, 600.0, 20.0, 3000.0).spacingOutsideHinge, 1e-9)
    }

    @Test
    fun table_18_7_5_4_term_b_is_reported() {
        val notes = confine(300.0, 600.0, 20.0, 3000.0).codeNotes.joinToString("\n")
        assertTrue(notes.contains("Table 18.7.5.4"))
        assertTrue(notes.contains("0.09"))
    }

    @Test
    fun hook_extension_has_the_75_mm_floor_with_no_condition() {
        // Table 25.3.2: greater of 6db and 75 mm for a 135 degree hook. Tie dia 10 gives 6 x 10 = 60 -> 75.
        val d = column.getReinforcementDetails(16.0, 400.0, 400.0, isSeismicZone = false)
        assertEquals(75.0, d.hookExtension, 1e-9)
        assertEquals(75.0, d.seismicHookExtension, 1e-9)
    }
}
