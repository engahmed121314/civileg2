// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.EcpColumnRules
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The columns page asks where the column sits, and that answer sets the maximum longitudinal steel of ECP 203-2025
 * 6-4-7 (أ): 4 per cent of Ag at an interior column, 5 at an edge and 6 at a corner.
 *
 * Before this, designColumn had no position to take and the ceiling was the interior 4 per cent for every column, so a
 * corner column holding 5.5 per cent was reported as a section to enlarge and told its steel exceeded a limit the code
 * does not apply to it. The advanced column page already collected the position for the punching perimeter; this is the
 * simple page's path (designColumn), which is the one that had nothing.
 *
 * One test per position, not one parametrised test: the point of the row is that the position changes the answer, and a
 * single case that never varies the position proves nothing. Each asserts the number the page reports
 * (ColumnResult.maxReinforcementArea, which is what the bar fit is checked against) and the note that names the limit and
 * the position it came from, so a limit cannot be applied without being printed.
 */
class ColumnPageSteelPositionTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    /**
     * 400 x 400 mm at fcu 30 and fy 420, Pu 1200 kN, no moment, 8 dia 20 provided (1.57 per cent of Ag). The provided
     * steel sits inside every one of the three ceilings, so the only number that moves between these tests is the
     * ceiling itself.
     */
    private fun design(position: EcpColumnRules.Position?) = engine.designColumn(
        width = 400.0, depth = 400.0, pu = 1200.0, mx = 0.0, my = 0.0, fcu = 30.0, fy = 420.0,
        code = DesignCode.ECP, clearHeight = 3000.0, preferredDiameter = 20, autoOptimize = false,
        manualNumBars = 8, autoIncludeSelfWeight = false, columnPosition = position
    )

    @Test
    fun `an interior column is held to four per cent of Ag and the note names the position`() {
        val r = design(EcpColumnRules.Position.MIDDLE)
        assertEquals("4 per cent of 160000 mm2", 6400.0, r.maxReinforcementArea, 1e-6)
        assertTrue(
            "the note names the limit, the position and the area: ${r.codeNotes}",
            r.codeNotes.any {
                it.contains("maximum longitudinal steel taken at an interior column") &&
                    it.contains("4.0% of Ag = 6400 mm2")
            }
        )
        assertFalse(
            "the page asked for the position, so the no-position sentence must not appear: ${r.codeNotes}",
            r.codeNotes.any { it.contains("No column position was entered") }
        )
    }

    @Test
    fun `an edge column is held to five per cent of Ag and the note names the position`() {
        val r = design(EcpColumnRules.Position.EDGE)
        assertEquals("5 per cent of 160000 mm2", 8000.0, r.maxReinforcementArea, 1e-6)
        assertTrue(
            "the note names the limit, the position and the area: ${r.codeNotes}",
            r.codeNotes.any {
                it.contains("maximum longitudinal steel taken at an edge column") &&
                    it.contains("5.0% of Ag = 8000 mm2")
            }
        )
    }

    @Test
    fun `a corner column is held to six per cent of Ag and the note names the position`() {
        val r = design(EcpColumnRules.Position.CORNER)
        assertEquals("6 per cent of 160000 mm2", 9600.0, r.maxReinforcementArea, 1e-6)
        assertTrue(
            "the note names the limit, the position and the area: ${r.codeNotes}",
            r.codeNotes.any {
                it.contains("maximum longitudinal steel taken at a corner column") &&
                    it.contains("6.0% of Ag = 9600 mm2")
            }
        )
    }

    @Test
    fun `a column with no position entered keeps the interior limit and says so`() {
        val r = design(null)
        assertEquals("the strictest of the three applies when the page was not told", 6400.0, r.maxReinforcementArea, 1e-6)
        assertTrue(
            "the note says no position was entered and what that did: ${r.codeNotes}",
            r.codeNotes.any {
                it.contains("No column position was entered on this page") &&
                    it.contains("interior column")
            }
        )
    }
}
