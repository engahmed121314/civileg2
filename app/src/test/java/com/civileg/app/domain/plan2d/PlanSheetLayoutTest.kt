package com.civileg.app.domain.plan2d

import com.civileg.app.domain.calculations.utils.BbsEntry
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.DxfExporter
import com.civileg.app.utils.SheetTextMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The plan sheet is a stack of blocks, and these are the two properties that make it one.
 *
 * The sheet used to place its blocks at fixed y positions: the bar schedule began at -2500 on every sheet, so
 * its title printed through the quantities schedule, its rows through the two scope notes, and the frame - drawn
 * before the schedule existed - could not grow to hold it, so the title block printed across the subtotal table.
 * 23 pairs of text on text, all from three blocks that did not know about each other.
 *
 * So: a block that follows another starts below it, a block that grows pushes what follows down, and no two texts
 * on the sheet land on each other. The last one is measured here the way the gate measures it, from the exported
 * coordinates rather than from the code that drew them.
 */
class PlanSheetLayoutTest {

    private fun state(): PlanState {
        val col = ColumnTypeDef("CT1", "CT1", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP)
        val ftg = FootingTypeDef("FT1", "FT1", 1200.0, 850.0, 150.0, 300.0, 600.0, 30.0, 400.0, DesignCode.ECP)
        return PlanState(grid = GridSpec(listOf(5000.0), listOf(4000.0)), columnTypes = listOf(col), footingTypes = listOf(ftg))
            .place(PlanElementKind.COLUMN, "CT1", 0, 0)
            .place(PlanElementKind.FOOTING, "FT1", 0, 0)
    }

    private fun entry(barMark: String, diameter: Int) = BbsEntry(
        memberMark = "C1", barMark = barMark, diameter = diameter, shapeCode = 0, count = 4,
        lengthA = 3758.0, totalLengthPerBar = 3758.0, totalWeightKg = 6.0
    )

    private fun render(bars: Int): String {
        val b = PlanDxfBuilder(state(), mapOf("CT1" to (300.0 to 600.0)), mapOf("FT1" to (1800.0 to 1800.0)))
        val entries = (1..bars).map { entry("%02d".format(it), if (it % 2 == 0) 12 else 10) }
        return DxfExporter().renderToString(b, entries)
    }

    /**
     * One text entity: where its box sits, from its own insertion point, height and text.
     *
     * The width is measured on the sheet's font, the same width the checker measures. It used to be 0.62 of the text
     * height per character, which is narrower than the ink: this test passed on a sheet whose schedule headers were
     * drawn through each other, because the boxes it compared were narrower than the strings it was comparing.
     */
    private data class T(val text: String, val x: Double, val y: Double, val h: Double) {
        val box get() = doubleArrayOf(x, y, x + SheetTextMetrics.width(text, h), y + h)
    }

    /** Every TEXT the sheet prints, with the box the gate's checker would give it. */
    private fun texts(dxf: String): List<T> =
        Regex("""10\n(-?[\d.]+)\n20\n(-?[\d.]+)\n30\n0\n40\n([\d.]+)\n1\n([^\n]*)\n""")
            .findAll(dxf)
            .map { T(it.groupValues[4], it.groupValues[1].toDouble(), it.groupValues[2].toDouble(), it.groupValues[3].toDouble()) }
            .toList()

    /** Shared area over the smaller box, in per cent: the checker's own metric. */
    private fun overlapPct(a: DoubleArray, b: DoubleArray): Double {
        val ix = minOf(a[2], b[2]) - maxOf(a[0], b[0])
        val iy = minOf(a[3], b[3]) - maxOf(a[1], b[1])
        if (ix <= 0 || iy <= 0) return 0.0
        val inter = ix * iy
        val areaA = (a[2] - a[0]) * (a[3] - a[1])
        val areaB = (b[2] - b[0]) * (b[3] - b[1])
        val smaller = minOf(areaA, areaB)
        return if (smaller <= 0) 0.0 else 100.0 * inter / smaller
    }

    /**
     * The checker's two ways of calling two strings stacked: 15 per cent of the smaller box, or a quarter of the
     * smaller text's height across. The second is what catches two headers on one baseline, which is 6.7 per cent of
     * the box and a third of a character - the case this sheet shipped.
     */
    private fun collisions(dxf: String): List<Pair<String, String>> {
        val ts = texts(dxf)
        val out = ArrayList<Pair<String, String>>()
        for (i in ts.indices) for (j in i + 1 until ts.size) {
            val a = ts[i].box
            val b = ts[j].box
            val iy = minOf(a[3], b[3]) - maxOf(a[1], b[1])
            val ix = minOf(a[2], b[2]) - maxOf(a[0], b[0])
            if (ix <= 0 || iy <= 0) continue
            val smallerH = minOf(a[3] - a[1], b[3] - b[1])
            if (overlapPct(a, b) >= 15.0 || (smallerH > 0 && ix / smallerH >= 0.25)) out += ts[i].text to ts[j].text
        }
        return out
    }

    private fun yOf(dxf: String, prefix: String): Double {
        val t = texts(dxf).firstOrNull { it.text.startsWith(prefix) }
        assertTrue("text not found: $prefix", t != null)
        return t!!.y
    }

    @Test fun `no two texts on the plan sheet land on each other`() {
        val bad = collisions(render(2))
        assertEquals("text stacked on text: " + bad.joinToString("; ") { "${it.first} / ${it.second}" }, 0, bad.size)
    }

    @Test fun `one more bar row does not put any text on another`() {
        val bad = collisions(render(3))
        assertEquals("text stacked on text: " + bad.joinToString("; ") { "${it.first} / ${it.second}" }, 0, bad.size)
    }

    @Test fun `the bar schedule starts below the scope notes`() {
        val dxf = render(2)
        val scheduleTitle = yOf(dxf, "BAR BENDING SCHEDULE")
        val lastNote = yOf(dxf, "TIE BEAMS NOT SHOWN")
        assertTrue(
            "the bar schedule title ($scheduleTitle) has to sit below the last scope note ($lastNote)",
            scheduleTitle < lastNote
        )
    }

    @Test fun `a block that grows pushes what follows down and leaves what is above it where it was`() {
        val two = render(2)
        val three = render(3)
        val aboveTwo = yOf(two, "TIE BEAMS NOT SHOWN")
        val aboveThree = yOf(three, "TIE BEAMS NOT SHOWN")
        assertEquals("the notes are above the schedule and must not move when it grows", aboveTwo, aboveThree, 0.001)
        val totalTwo = yOf(two, "TOTAL STEEL WEIGHT")
        val totalThree = yOf(three, "TOTAL STEEL WEIGHT")
        assertTrue(
            "the total ($totalThree) has to sit below where it sat with one row fewer ($totalTwo)",
            totalThree < totalTwo
        )
    }
}
