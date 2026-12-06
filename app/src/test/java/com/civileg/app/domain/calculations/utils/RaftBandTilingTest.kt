package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.utils.RaftFoundationEngine.Axis
import com.civileg.app.domain.calculations.utils.RaftFoundationEngine.Column
import com.civileg.app.domain.calculations.utils.RaftFoundationEngine.Input
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bands always tile the raft and none is empty, across the awkward layouts: every column on one line, two columns 400 mm apart,
 * columns at the raft edges, and a single column. This is the proof that the `inBand.isEmpty()` guard in the strip loop cannot fire for an
 * input the engine admits (every column must sit inside the raft, x - width/2 >= 0 and x + width/2 <= width).
 */
class RaftBandTilingTest {
    private fun input(b: Double, l: Double, columns: List<Column>) = Input(
        raftWidthMm = b, raftLengthMm = l, thicknessMm = 600.0, columns = columns,
        soilAllowableKpa = 150.0, fcu = 25.0, fy = 360.0, code = DesignCode.ECP, coverMm = 50.0
    )

    private fun col(x: Double, y: Double) = Column(x, y, 400.0, 400.0, 1200.0, 800.0)

    /** Every band holds the columns of its own line: contiguous from 0, widths summing to the extent, at least one column inside each. */
    private fun assertTiles(r: RaftFoundationEngine.Result, b: Double, l: Double, columns: List<Column>, case: String) {
        for (axis in Axis.entries) {
            val bands = r.strips.filter { it.axis == axis }.sortedBy { it.index }
            val extent = if (axis == Axis.X) l else b
            var edge = 0.0
            for (band in bands) {
                assertEquals("$case, ${axis.name}${band.index} starts where the previous band ended", edge, band.bandStartMm, 1e-6)
                assertTrue("$case, ${axis.name}${band.index} has a positive width", band.bandWidthMm > 0.0)
                val coord = { c: Column -> if (axis == Axis.X) c.yMm else c.xMm }
                val inside = columns.count { coord(it) >= band.bandStartMm && coord(it) <= band.bandStartMm + band.bandWidthMm }
                assertTrue("$case, ${axis.name}${band.index} is not empty: it holds at least one column", inside >= 1)
                edge = band.bandStartMm + band.bandWidthMm
            }
            assertEquals("$case, ${axis.name} bands tile the extent", extent, edge, 1e-6)
        }
    }

    @Test
    fun everyColumnOnOneLine() {
        val cols = listOf(col(500.0, 1500.0), col(1500.0, 1500.0), col(2500.0, 1500.0))
        val r = RaftFoundationEngine.design(input(3000.0, 3000.0, cols))
        assertTiles(r, 3000.0, 3000.0, cols, "one line")
        assertEquals("one line: one X band for the single y line", 1, r.strips.count { it.axis == Axis.X })
        assertEquals("one line: three Y bands", 3, r.strips.count { it.axis == Axis.Y })
    }

    @Test
    fun twoColumnsFourHundredApart() {
        val cols = listOf(col(1000.0, 1500.0), col(1400.0, 1500.0))
        val r = RaftFoundationEngine.design(input(3000.0, 3000.0, cols))
        assertTiles(r, 3000.0, 3000.0, cols, "400 mm apart")
        assertEquals("400 mm apart: two Y bands, one per column line", 2, r.strips.count { it.axis == Axis.Y })
    }

    @Test
    fun columnsAtTheRaftEdges() {
        val cols = listOf(col(200.0, 200.0), col(2800.0, 200.0), col(200.0, 2800.0), col(2800.0, 2800.0))
        val r = RaftFoundationEngine.design(input(3000.0, 3000.0, cols))
        assertTiles(r, 3000.0, 3000.0, cols, "edges")
    }

    @Test
    fun aSingleColumn() {
        val cols = listOf(col(1500.0, 1500.0))
        val r = RaftFoundationEngine.design(input(3000.0, 3000.0, cols))
        assertTiles(r, 3000.0, 3000.0, cols, "single column")
        assertEquals("single column: one band each way", 1, r.strips.count { it.axis == Axis.X })
        assertEquals("single column: one band each way", 1, r.strips.count { it.axis == Axis.Y })
    }
}
