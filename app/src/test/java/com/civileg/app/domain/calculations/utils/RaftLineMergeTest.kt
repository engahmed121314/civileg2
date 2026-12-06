package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.utils.RaftFoundationEngine.Axis
import com.civileg.app.domain.calculations.utils.RaftFoundationEngine.Column
import com.civileg.app.domain.calculations.utils.RaftFoundationEngine.Input
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Two columns at different coordinates are two column lines, not one line at their mean, and the report names what stands on each line.
 *
 * Raft 3000 x 3000, h 600, cover 50. Two columns 400 x 400, Pu 1200 / Ps 800, at x = 1000 and x = 1400, both at y = 1500.
 *   X strips are positioned by the column's y: one y value, so 1 X band (the full 3000 mm length).
 *   Y strips are positioned by the column's x: two x values 400 mm apart, so 2 Y bands.
 *     Edges: 0, (1000 + 1400)/2 = 1200, 3000 -> widths 1200 and 1800 (sum 3000).
 *   The old 500 mm grouping made one line at 1200 mm and therefore ONE Y band for two columns.
 */
class RaftLineMergeTest {
    private fun input(x2: Double) = Input(
        raftWidthMm = 3000.0, raftLengthMm = 3000.0, thicknessMm = 600.0,
        columns = listOf(
            Column(1000.0, 1500.0, 400.0, 400.0, 1200.0, 800.0),
            Column(x2, 1500.0, 400.0, 400.0, 1200.0, 800.0)
        ),
        soilAllowableKpa = 150.0, fcu = 25.0, fy = 360.0, code = DesignCode.ECP, coverMm = 50.0
    )

    @Test
    fun twoColumnsFourHundredApartAreTwoLines() {
        val r = RaftFoundationEngine.design(input(1400.0))
        val y = r.strips.filter { it.axis == Axis.Y }
        assertEquals("row: Y bands for two distinct x coordinates", 2, y.size)
        assertEquals("row: Y band widths, hand values", listOf(1200.0, 1800.0), y.map { Math.round(it.bandWidthMm).toDouble() })
        assertEquals("row: Y bands tile the x extent", 3000.0, y.sumOf { it.bandWidthMm }, 1e-6)
        assertEquals("row: X bands for one y line", 1, r.strips.count { it.axis == Axis.X })
    }

    @Test
    fun theReportNamesWhatStandsOnEachLine() {
        val notes = RaftFoundationEngine.design(input(1400.0)).notes.joinToString("\n")
        assertTrue("row: Y line at 1000 mm named with one column", notes.contains("x = 1000 mm (1 column)"))
        assertTrue("row: Y line at 1400 mm named with one column", notes.contains("x = 1400 mm (1 column)"))
        assertTrue("row: X line at 1500 mm named with two columns", notes.contains("y = 1500 mm (2 columns)"))
    }

    @Test
    fun columnsOnTheSameLineAreCountedOnThatLine() {
        val notes = RaftFoundationEngine.design(input(1000.0)).notes.joinToString("\n")
        assertTrue("row: one Y line carrying two columns", notes.contains("x = 1000 mm (2 columns)"))
        assertEquals("row: one Y band when both columns share the coordinate", 1,
            RaftFoundationEngine.design(input(1000.0)).strips.count { it.axis == Axis.Y })
    }
}
