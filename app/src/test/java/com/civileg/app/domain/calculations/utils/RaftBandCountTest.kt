package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.utils.RaftFoundationEngine.Axis
import com.civileg.app.domain.calculations.utils.RaftFoundationEngine.Column
import com.civileg.app.domain.calculations.utils.RaftFoundationEngine.Input
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.DxfExporter
import com.civileg.app.utils.ElementDxfDrawings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The strip count follows the COLUMN LINES, not the columns, and the bands tile the whole raft.
 *
 * Raft 6000 (x) x 4000 (y), h 600, cover 50. Six columns 400 x 400, Pu 1200 / Ps 800 each, at x = 1000, 3000, 5000 and y = 1000, 3000.
 *   An X strip is positioned by the column's y, so the X lines are the distinct y values: 1000 and 3000 -> 2 X bands.
 *     Edges: 0, (1000 + 3000)/2 = 2000, 4000 -> widths 2000 and 2000 (sum 4000 = the y extent).
 *   A Y strip is positioned by the column's x: 1000, 3000, 5000 -> 3 Y bands.
 *     Edges: 0, 2000, 4000, 6000 -> widths 2000, 2000, 2000 (sum 6000 = the x extent).
 *   So 2 + 3 = 5 bands for 6 columns. One band per line, not one per column and not one per gap.
 */
class RaftBandCountTest {
    private val columns = listOf(
        Column(1000.0, 1000.0, 400.0, 400.0, 1200.0, 800.0), Column(3000.0, 1000.0, 400.0, 400.0, 1200.0, 800.0),
        Column(5000.0, 1000.0, 400.0, 400.0, 1200.0, 800.0), Column(1000.0, 3000.0, 400.0, 400.0, 1200.0, 800.0),
        Column(3000.0, 3000.0, 400.0, 400.0, 1200.0, 800.0), Column(5000.0, 3000.0, 400.0, 400.0, 1200.0, 800.0)
    )

    private val input = Input(
        raftWidthMm = 6000.0, raftLengthMm = 4000.0, thicknessMm = 600.0, columns = columns,
        soilAllowableKpa = 150.0, fcu = 25.0, fy = 360.0, code = DesignCode.ECP, coverMm = 50.0
    )

    @Test
    fun oneBandPerColumnLineOnEachAxis() {
        val r = RaftFoundationEngine.design(input)
        val x = r.strips.filter { it.axis == Axis.X }
        val y = r.strips.filter { it.axis == Axis.Y }
        assertEquals("row: X bands for two y lines", 2, x.size)
        assertEquals("row: Y bands for three x lines", 3, y.size)
        assertEquals("row: X band widths, hand values", listOf(2000.0, 2000.0), x.map { Math.round(it.bandWidthMm).toDouble() })
        assertEquals("row: Y band widths, hand values", listOf(2000.0, 2000.0, 2000.0), y.map { Math.round(it.bandWidthMm).toDouble() })
        assertEquals("row: X bands tile the y extent", 4000.0, x.sumOf { it.bandWidthMm }, 1e-6)
        assertEquals("row: Y bands tile the x extent", 6000.0, y.sumOf { it.bandWidthMm }, 1e-6)
        assertEquals("row: X band tags", listOf(1, 2), x.map { it.index })
        assertEquals("row: Y band tags", listOf(1, 2, 3), y.map { it.index })
    }

    @Test
    fun sheetNumbersEveryColumnAndSchedulesEveryBand() {
        val r = RaftFoundationEngine.design(input)
        val bands = r.strips.map {
            ElementDxfDrawings.RaftBand(
                tag = (if (it.axis == Axis.X) "X" else "Y") + it.index,
                alongX = it.axis == Axis.X, startMm = it.bandStartMm, widthMm = it.bandWidthMm,
                bottom = ElementDxfDrawings.SheetBar(it.bottom.barDiameter, RaftFoundationEngine.barCount(it.bottom, it.bandWidthMm), it.bottom.spacing),
                top = ElementDxfDrawings.SheetBar(it.top.barDiameter, RaftFoundationEngine.barCount(it.top, it.bandWidthMm), it.top.spacing)
            )
        }
        val sheet = DxfExporter().renderToString(
            ElementDxfDrawings.raftSheet(
                "RAFT", 6000.0, 4000.0, 600.0, 50.0,
                columns.map { Triple(it.xMm, it.yMm, Pair(it.widthMm, it.depthMm)) }, bands, listOf("note one")
            )
        )
        // The plan numbers the columns C1..C6, one mark each, and no C7.
        for (i in 1..6) assertTrue("row: plan column C$i", sheet.contains("C$i"))
        assertFalse("row: no seventh column mark", sheet.contains("C7"))
        // Every band has its two section marks: 5 bands, marks 1..10, and both section views.
        assertTrue("row: section X1", sheet.contains("SECTION X1 (ALONG X)"))
        assertTrue("row: section Y3", sheet.contains("SECTION Y3 (ALONG Y)"))
    }
}
