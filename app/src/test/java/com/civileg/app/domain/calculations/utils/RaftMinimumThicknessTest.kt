// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 6-7-1 item 5 on a raft: the thickness is not under 300 mm and not under the smaller column dimension.
 *
 * The raft took the flat floor and never saw the column, so a raft under a 900 mm column was checked against 300 mm.
 * 6-7-3 gives the raft its analysis and no thickness, and it sits under 6-7-1, so a raft is a footing for item 5.
 */
class RaftMinimumThicknessTest {

    private fun input(columnMm: Double, code: DesignCode = DesignCode.ECP, thicknessMm: Double = 600.0) =
        RaftFoundationEngine.Input(
            raftWidthMm = 6000.0, raftLengthMm = 3000.0, thicknessMm = thicknessMm,
            columns = listOf(
                RaftFoundationEngine.Column(1000.0, 1500.0, columnMm, columnMm, 1200.0, 800.0),
                RaftFoundationEngine.Column(5000.0, 1500.0, columnMm, columnMm, 1200.0, 800.0)
            ),
            soilAllowableKpa = 150.0, fcu = 25.0, fy = 360.0, code = code, coverMm = 50.0,
            esoilMpa = 5.0, stockLengthMm = null
        )

    @Test
    fun `a raft under a large column is held to the column dimension, not the floor`() {
        val r = RaftFoundationEngine.design(input(900.0))
        assertEquals("the smaller column dimension governs", 900.0, r.minThicknessMm, 1e-9)
        assertTrue("the note says which of the two governed",
            r.notes.any { it.contains("6-7-1") && it.contains("900 mm") })
        assertTrue("a 600 mm raft under a 900 mm column is not thick enough", !r.thicknessOk)
    }

    @Test
    fun `a raft under a small column keeps the 300 mm floor and says so`() {
        val r = RaftFoundationEngine.design(input(250.0))
        assertEquals("the floor governs", 300.0, r.minThicknessMm, 1e-9)
        assertTrue("the note names the floor", r.notes.any { it.contains("6-7-1") && it.contains("300 mm floor") })
        assertTrue("a 600 mm raft is thick enough", r.thicknessOk)
    }

    @Test
    fun `SBC keeps its own minimum and states no item 5`() {
        val r = RaftFoundationEngine.design(input(900.0, DesignCode.SBC))
        assertTrue("no ECP item 5 on an SBC raft", r.notes.none { it.contains("6-7-1") })
        assertEquals("the code's own minimum, not the column", 300.0, r.minThicknessMm, 1e-9)
    }
}
