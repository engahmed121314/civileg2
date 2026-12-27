// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.column.ColumnTieRules
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 6-4-7 detailing rules for columns, printed p.6-55 (PDF 246):
 *  - (و) not fewer than six longitudinal bars in a circular section;
 *  - (و) crossties where the bars on a side wider than 300 mm are more than 150 mm apart;
 *  - (ج) a bar in every corner of a rectangular section (four bars).
 * Every expected value below is worked out by hand in the comment, not read back from the code.
 */
class ECPColumnDetailingTest {

    // Circular D = 200 mm, fcu = 30, fy = 420, Pu = 100 kN, M = 0.
    // Ag = pi 200^2 / 4 = 31 415.93 mm2; min steel 0.8% = 251.33 mm2.
    // e = 0, so the design moment is Pu x e_min = 100 kN x max(0.05 x 200, 20) = 100 x 20 mm = 2.0 kN.m,
    // which the interaction diagram of the minimum-steel section carries, so the minimum governs.
    // Smallest bar with <= 12 bars: D12 (113.097 mm2) needs ceil(251.33 / 113.097) = 3 bars.
    // Circular: 3 raised to the six-bar minimum -> 6 x 113.097 = 678.58 mm2.
    @Test
    fun circularColumnTakesAtLeastSixLongitudinalBars() {
        val r = ECPColumn(40.0).calculateReinforcement(
            fcu = 30.0, fy = 420.0, width = 200.0, depth = 200.0,
            axialLoad = 100.0, momentX = 0.0, momentY = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE, circular = true
        )
        assertEquals(12.0, r.barDiameter, 1e-9)
        assertEquals(6, r.numberOfBars)
        assertEquals(678.58, r.astProvided, 0.05)
    }

    // Same section and load, rectangular: the four-corner minimum applies, so the same 3 bars become 4.
    // 4 x 113.097 = 452.39 mm2.
    @Test
    fun rectangularColumnKeepsTheFourCornerMinimum() {
        val r = ECPColumn(40.0).calculateReinforcement(
            fcu = 30.0, fy = 420.0, width = 200.0, depth = 200.0,
            axialLoad = 100.0, momentX = 0.0, momentY = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertEquals(12.0, r.barDiameter, 1e-9)
        assertEquals(4, r.numberOfBars)
        assertEquals(452.39, r.astProvided, 0.05)
        // The P-M note states the eccentricity the diagram was actually built at: 2.0 kN.m / 100 kN = 20 mm,
        // not the 0.0 mm the entered moment alone would suggest.
        assertTrue(r.codeNotes.any { it.contains("design moment 2.0 kN.m (e=20.0 mm)") })
        assertTrue("no e = 0.0 mm beside a Pu x e_min moment", r.codeNotes.none { it.contains("(e=0.0 mm)") })
        // The screening note states what was computed; it must not carry a "clause not verified" qualifier.
        assertTrue(r.codeNotes.any { it.contains("Strain-compatibility P-M check at e=20.0mm: ") })
        assertTrue("no 'clause not verified' wording in the column notes", r.codeNotes.none { it.contains("clause not verified") })
    }

    // Pu = 0 with a moment: pure bending, where no eccentricity exists. The note says so instead of printing a stand-in.
    @Test
    fun pureBendingNoteReportsNoEccentricity() {
        val r = ECPColumn(40.0).calculateReinforcement(
            fcu = 30.0, fy = 420.0, width = 300.0, depth = 300.0,
            axialLoad = 0.0, momentX = 60.0, momentY = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertTrue(r.codeNotes.any { it.contains("design moment 60.0 kN.m (e=not defined at Pu = 0)") })
    }

    // Tie perimeter = 2 x ((300 - 80) + (600 - 80)) = 1480 mm; 8 bars -> 185 mm apart > 150 mm.
    @Test
    fun crosstiesRequiredWhenBarsAreMoreThan150mmApartOnAWideSide() {
        assertTrue(ColumnTieRules.ecpCrosstiesRequired(300.0, 600.0, 8, 40.0))
    }

    // 300 mm is the largest side that may carry bars at the corners only, so no crosstie rule applies.
    @Test
    fun noCrosstiesForASideOf300mmOrLess() {
        assertFalse(ColumnTieRules.ecpCrosstiesRequired(300.0, 300.0, 8, 40.0))
    }

    // 400 x 400, 12 bars: perimeter 2 x (320 + 320) = 1280 mm; 1280 / 12 = 106.7 mm <= 150 mm.
    @Test
    fun noCrosstiesWhenBarsAreWithin150mm() {
        assertFalse(ColumnTieRules.ecpCrosstiesRequired(400.0, 400.0, 12, 40.0))
    }

    // SBC 304-CR-18 25.7.2.3 (printed p.207) has no corner-only side exemption, but 4 bars leave no
    // intermediate bar to support, and 300 x 300 with 8 bars gives 880 / 8 = 110 mm <= 150 mm.
    @Test
    fun sbcCrosstieRule() {
        assertFalse(ColumnTieRules.sbcCrosstiesRequired(300.0, 300.0, 4, 40.0))
        assertFalse(ColumnTieRules.sbcCrosstiesRequired(300.0, 300.0, 8, 40.0))
        assertTrue(ColumnTieRules.sbcCrosstiesRequired(300.0, 600.0, 8, 40.0))
    }
}
