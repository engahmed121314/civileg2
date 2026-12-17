package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The raft page's column list drives the design, and a layout that cannot be built is refused before it is designed.
 *
 * Two things are pinned here, and the first is what the row was opened about. Adding a column changes the design:
 * N columns give N punching checks and, per direction, one strip per column line. The raft is cut at the midpoints
 * between the lines, so N lines give N bands, the outer two reaching the raft edge, and each band carries the column
 * line it surrounds. The form enters Esoil and K because ECP 6-7-3-2 decides whether the rigid method applies and
 * the engine withholds the strips while that check cannot run: a fixture without them measures the withholding, not
 * the column count. The second thing is geometry: a column whose face falls outside the raft, and two columns whose
 * faces overlap, are refused by the parser with their own reason instead of reaching the engine, where the first is a
 * require that arrives at the page as an exception and the second is not looked for at all.
 */
class RaftFormParserColumnsTest {

    private fun form(
        columns: List<RaftFormParser.ColumnText>,
        raftB: String = "6000",
        raftL: String = "6000"
    ) = RaftFormParser.Form(
        raftB = raftB, raftL = raftL, thickness = "600", soil = "150", fcu = "25", fy = "360",
        cover = "", esoil = "20", subgrade = "20000", code = DesignCode.ECP, columns = columns, stock = ""
    )

    /** An n x n grid of 400 mm columns spread evenly inside the raft, centred where the raft is `size` wide. */
    private fun grid(n: Int, size: Double = 6000.0): List<RaftFormParser.ColumnText> {
        val step = size / (n + 1)
        val out = mutableListOf<RaftFormParser.ColumnText>()
        for (i in 1..n) {
            for (j in 1..n) {
                out += RaftFormParser.ColumnText(
                    x = "%.1f".format(step * i), y = "%.1f".format(step * j),
                    w = "400", d = "400", pu = "1500", ps = "1000"
                )
            }
        }
        return out
    }

    private fun designed(n: Int): RaftFoundationEngine.Result {
        val parsed = RaftFormParser.parse(form(grid(n)))
        assertTrue("a ${n} x $n grid has to parse: $parsed", parsed is RaftFormParser.Parsed.Ok)
        return RaftFoundationEngine.design((parsed as RaftFormParser.Parsed.Ok).input)
    }

    @Test
    fun `the column count reaches the design, one punching check per column and one strip fewer than the lines`() {
        val two = designed(2)
        assertEquals("2 x 2 columns punch four times", 4, two.punching.size)
        assertEquals("2 x 2 columns give two strips along x, one per column line", 2, two.strips.count { it.axis == RaftFoundationEngine.Axis.X })
        assertEquals("2 x 2 columns give two strips along y, one per column line", 2, two.strips.count { it.axis == RaftFoundationEngine.Axis.Y })

        val three = designed(3)
        assertEquals("3 x 3 columns punch nine times", 9, three.punching.size)
        assertEquals("3 x 3 columns give three strips along x, one per column line", 3, three.strips.count { it.axis == RaftFoundationEngine.Axis.X })
        assertEquals("3 x 3 columns give three strips along y, one per column line", 3, three.strips.count { it.axis == RaftFoundationEngine.Axis.Y })
    }

    @Test
    fun `a column whose face falls outside the raft is refused rather than designed`() {
        // 5900 + 400/2 = 6100 on a 6000 mm raft: the face is 100 mm outside the edge.
        val parsed = RaftFormParser.parse(
            form(listOf(RaftFormParser.ColumnText("5900", "3000", "400", "400", "1500", "1000")))
        )
        assertEquals(RaftFormParser.Parsed.Rejected(RaftFormParser.Problem.OUTSIDE_FOOTPRINT), parsed)
    }

    @Test
    fun `two columns whose faces overlap are refused rather than designed`() {
        // 200 mm apart with 400 mm faces: they touch, so the check is strict and this is an overlap, not a contact.
        val parsed = RaftFormParser.parse(
            form(
                listOf(
                    RaftFormParser.ColumnText("2000", "3000", "400", "400", "1500", "1000"),
                    RaftFormParser.ColumnText("2200", "3000", "400", "400", "1500", "1000")
                )
            )
        )
        assertEquals(RaftFormParser.Parsed.Rejected(RaftFormParser.Problem.OVERLAP), parsed)
    }

    @Test
    fun `a column that only touches its neighbour is still a layout the design can run`() {
        // Faces exactly touching: 400 mm apart with 400 mm faces. Not an overlap, and it must not be refused.
        val parsed = RaftFormParser.parse(
            form(
                listOf(
                    RaftFormParser.ColumnText("2000", "3000", "400", "400", "1500", "1000"),
                    RaftFormParser.ColumnText("2400", "3000", "400", "400", "1500", "1000")
                )
            )
        )
        assertTrue("touching columns are a layout, not a refusal: $parsed", parsed is RaftFormParser.Parsed.Ok)
    }
}
