package com.civileg.app.domain.plan2d

import com.civileg.app.domain.calculations.utils.BbsEntry
import com.civileg.app.domain.drawing.SheetPaper
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.DxfExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The plan sheet is a stack of blocks, and these are the properties that make it one.
 *
 * The sheet placed its blocks at fixed heights: the quantities schedule began at the bay dimension chain's own height,
 * so its heading printed through the dimension numbers and its rows through the numbers below them, and the notes then
 * began 350 below the table's last row and printed through the table. Nothing measured it, because the gate's overlap
 * check required a report this page does not owe, so `04-overlaps.txt` read not-run - a gate that did not run reading
 * exactly like a gate that passed.
 *
 * So, measured from the exported coordinates and not from the code that drew them: no two texts on the sheet land on
 * each other, the blocks below the plan sit under the plan's own furniture, and a table that grows pushes what follows
 * it down while leaving what is above it where it was.
 *
 * The measurement is the gate's own, so this test and `tools/ci/check-sheet-overlaps.py` cannot disagree: a box is the
 * insertion point, the text height and 0.62 of the height per character, and two boxes collide at 15 per cent of the
 * smaller box or a quarter of the smaller text's height across.
 *
 * Ported from the older layout branch's PlanSheetLayoutTest. The blocks it names are this sheet's: a quantities
 * schedule, the two scope notes under it, and the frame. It carries no separate bar-schedule block, so the original's
 * bar-schedule assertions are not here; what is kept is its measurement and its two properties.
 */
class PlanSheetLayoutTest {

    private fun state(): PlanState {
        val col = ColumnTypeDef("CT1", "CT1", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP)
        val ftg = FootingTypeDef("FT1", "FT1", 1200.0, 850.0, 150.0, 300.0, 600.0, 30.0, 400.0, DesignCode.ECP)
        var s = PlanState(
            grid = GridSpec(listOf(5000.0, 4000.0), listOf(4000.0)),
            columnTypes = listOf(col),
            footingTypes = listOf(ftg)
        ).addStorey(3000.0, 600.0)
        s = s.place(PlanElementKind.COLUMN, "CT1", 0, 0).place(PlanElementKind.COLUMN, "CT1", 2, 0)
        s = s.place(PlanElementKind.FOOTING, "FT1", 0, 0).place(PlanElementKind.FOOTING, "FT1", 2, 0)
        return s
    }

    /** A quantities table with [rows] element rows, which is what makes the schedule grow. */
    private fun table(rows: Int): PlanQuantities.PlanQuantityTable {
        val elements = (1..rows).map { i ->
            PlanQuantities.ElementRow(
                mark = "C$i",
                kind = PlanElementKind.COLUMN,
                typeName = "CT1",
                concreteM3 = 0.54,
                formworkM2 = 3.60,
                bbsSteelKg = 42.5,
                designConfirmed = true
            )
        }
        return PlanQuantities.PlanQuantityTable(
            elements = elements,
            bbs = emptyList(),
            byDiameter = emptyList(),
            totalConcreteM3 = elements.sumOf { it.concreteM3 },
            totalFormworkM2 = elements.sumOf { it.formworkM2 },
            totalBbsSteelKg = elements.sumOf { it.bbsSteelKg },
            failures = emptyList(),
            columnSizes = mapOf("CT1" to (300.0 to 600.0)),
            footingSizes = mapOf("FT1" to (1800.0 to 1800.0))
        )
    }

    private fun render(rows: Int, bbs: List<BbsEntry> = emptyList()): String {
        val builder = PlanDxfBuilder(
            state(),
            mapOf("CT1" to (300.0 to 600.0)),
            mapOf("FT1" to (1800.0 to 1800.0)),
            quantities = table(rows).copy(bbs = bbs)
        )
        return DxfExporter().renderToString(builder)
    }

    /** Bar schedule rows for one member, so the sheet's own schedule block is on the paper too. */
    private fun bbsRows(n: Int): List<BbsEntry> = (1..n).map { i ->
        BbsEntry(
            memberMark = "C1",
            barMark = "%02d".format(i),
            diameter = 12,
            shapeCode = 0,
            count = 4,
            lengthA = 3758.0,
            totalLengthPerBar = 3758.0,
            totalWeightKg = 3.34
        )
    }

    /** One text entity: where its box sits, from its own insertion point, height and text. */
    private data class T(val text: String, val x: Double, val y: Double, val h: Double) {
        val box get() = doubleArrayOf(x, y, x + ADVANCE * h * text.length, y + h)
    }

    /** Every TEXT the sheet prints, with the box the gate's checker would give it. */
    private fun texts(dxf: String): List<T> =
        Regex("""10\n(-?[\d.]+)\n20\n(-?[\d.]+)\n30\n0\n40\n([\d.]+)\n1\n([^\n]*)\n""")
            .findAll(dxf)
            .map { T(it.groupValues[4], it.groupValues[1].toDouble(), it.groupValues[2].toDouble(), it.groupValues[3].toDouble()) }
            .toList()

    private fun overlapPct(a: DoubleArray, b: DoubleArray): Double {
        val ix = minOf(a[2], b[2]) - maxOf(a[0], b[0])
        val iy = minOf(a[3], b[3]) - maxOf(a[1], b[1])
        if (ix <= 0 || iy <= 0) return 0.0
        val smaller = minOf((a[2] - a[0]) * (a[3] - a[1]), (b[2] - b[0]) * (b[3] - b[1]))
        return if (smaller <= 0) 0.0 else 100.0 * (ix * iy) / smaller
    }

    /** The checker's two ways of calling two strings stacked, so a case this test passes the gate passes too. */
    private fun collisions(dxf: String): List<Pair<String, String>> {
        val ts = texts(dxf)
        val out = ArrayList<Pair<String, String>>()
        for (i in ts.indices) for (j in i + 1 until ts.size) {
            val a = ts[i].box
            val b = ts[j].box
            val ix = minOf(a[2], b[2]) - maxOf(a[0], b[0])
            val iy = minOf(a[3], b[3]) - maxOf(a[1], b[1])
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

    @Test
    fun `no two texts on the plan sheet land on each other`() {
        val bad = collisions(render(2))
        assertEquals("text stacked on text: " + bad.joinToString("; ") { "${it.first} / ${it.second}" }, 0, bad.size)
    }

    @Test
    fun `a table with twice the rows puts no text on another`() {
        val bad = collisions(render(8))
        assertEquals("text stacked on text: " + bad.joinToString("; ") { "${it.first} / ${it.second}" }, 0, bad.size)
    }

    @Test
    fun `the schedule starts below the plan's own dimension chain`() {
        val dxf = render(2)
        val heading = yOf(dxf, "QUANTITIES SCHEDULE")
        // The model is in millimetres and the label on the chain is not: PlanDrawing.dimText prints a dimension as
        // metres to two decimals, so a 5000 mm bay reads "5.00" on the sheet. The bay strings here are the case's own
        // grid worked the way the drawing works it, so this asks for the dimensions that case gave the sheet.
        val bayTexts = state().grid.xLines.zipWithNext { a, b -> PlanDrawing.dimText(b - a) }.toSet()
        val lowestBay = texts(dxf).filter { it.text in bayTexts }.minOfOrNull { it.y }
        assertTrue("the sheet has to print its bay dimensions: $bayTexts", lowestBay != null)
        assertTrue(
            "the schedule heading ($heading) has to sit below the lowest bay dimension ($lowestBay)",
            heading < lowestBay!!
        )
    }

    @Test
    fun `the bar schedule is a block in the stack, not a second writer on the same paper`() {
        val dxf = render(2, bbsRows(3))
        val bad = collisions(dxf)
        assertEquals("text stacked on text: " + bad.joinToString("; ") { "${it.first} / ${it.second}" }, 0, bad.size)
        val totalWeight = yOf(dxf, "TOTAL STEEL WEIGHT")
        val schedule = yOf(dxf, "QUANTITIES SCHEDULE")
        val notes = yOf(dxf, "6. TIE BEAMS ARE NOT SHOWN")
        assertTrue("the quantities schedule ($schedule) has to sit below the bar schedule's total ($totalWeight)", schedule < totalWeight)
        assertTrue("the notes ($notes) have to sit below the quantities schedule ($schedule)", notes < schedule)
    }

    @Test
    fun `a bar schedule that grows pushes the quantities schedule and the notes down`() {
        val three = render(2, bbsRows(3))
        val six = render(2, bbsRows(6))
        val scheduleThree = yOf(three, "QUANTITIES SCHEDULE")
        val scheduleSix = yOf(six, "QUANTITIES SCHEDULE")
        assertTrue("the quantities schedule ($scheduleSix) has to sit below where it sat with fewer bar rows ($scheduleThree)", scheduleSix < scheduleThree)
        val notesThree = yOf(three, "6. TIE BEAMS ARE NOT SHOWN")
        val notesSix = yOf(six, "6. TIE BEAMS ARE NOT SHOWN")
        assertTrue("the notes ($notesSix) have to sit below where they sat with fewer bar rows ($notesThree)", notesSix < notesThree)
    }

    @Test
    fun `the scope notes start below the schedule's last row`() {
        val dxf = render(2)
        val notes = yOf(dxf, "6. TIE BEAMS ARE NOT SHOWN")
        val total = yOf(dxf, "TOTAL")
        assertTrue("the notes ($notes) have to sit below the schedule's total row ($total)", notes < total)
    }

    @Test
    fun `a table that grows pushes the notes down and leaves the plan where it was`() {
        val two = render(2)
        val eight = render(8)
        val planTwo = yOf(two, "QUANTITIES SCHEDULE")
        val planEight = yOf(eight, "QUANTITIES SCHEDULE")
        assertEquals("the plan's own floor does not move when the table grows", planTwo, planEight, 0.001)
        val notesTwo = yOf(two, "6. TIE BEAMS ARE NOT SHOWN")
        val notesEight = yOf(eight, "6. TIE BEAMS ARE NOT SHOWN")
        assertTrue("the notes ($notesEight) have to sit below where they sat with fewer rows ($notesTwo)", notesEight < notesTwo)
    }

    /** The denominator the sheet states in its own title block, or null when it says AS SHOWN. */
    private fun denominator(dxf: String): Int? =
        Regex("""SCALE: 1:(\d+)""").find(dxf)?.groupValues?.get(1)?.toInt()

    /** The drawing extent the DXF header declares: minX, minY, maxX, maxY. */
    private fun extent(dxf: String): DoubleArray {
        val tokens = dxf.replace("\r\n", "\n").split('\n').map { it.trim() }
        fun after(name: String, code: String): Double {
            val at = tokens.indexOf(name)
            require(at >= 0) { "$name is in the header" }
            var i = at + 1
            while (i + 1 < tokens.size) {
                if (tokens[i] == code) return tokens[i + 1].toDouble()
                i += 2
            }
            return Double.NaN
        }
        return doubleArrayOf(
            after("$EXTMIN", "10"), after("$EXTMIN", "20"),
            after("$EXTMAX", "10"), after("$EXTMAX", "20")
        )
    }

    /**
     * The plan's text is a size on the paper, and it is the paper that prints it.
     *
     * The builder used to write its text at 150 model millimetres, so what a reader got was 150 divided by whatever
     * denominator the fit chose: 1.5 mm on a sheet at 1:100, and nothing on the sheet said which. Every line is queued
     * through addPaperText now, so the paper prints it at its body height whatever the denominator, and the builder's
     * own number only ranks it. The axis labels are the rank at 1.0, which is the body height exactly.
     */
    @Test
    fun `every label on the plan sheet prints at the paper's body height`() {
        val dxf = render(3)
        val d = denominator(dxf)
        assertTrue(
            "the sheet has to state the scale it prints at: " +
                dxf.lines().filter { it.contains("SCALE") }.joinToString(" | "),
            d != null
        )
        val bubbles = texts(dxf).filter { it.text.length == 1 && it.text[0].isLetter() }
        assertTrue("the sheet has to carry its axis labels, it carried ${texts(dxf).size} texts", bubbles.isNotEmpty())
        val mm = bubbles.map { it.h / d!! }
        assertTrue(
            "every axis label prints at ${SheetPaper.BODY_TEXT_MM} mm on paper at 1:$d, got: $mm",
            mm.all { kotlin.math.abs(it - SheetPaper.BODY_TEXT_MM) < 0.05 }
        )
    }

    /**
     * The frame is the paper at the scale the title block states.
     *
     * The sheet used to call addSheetFrame, which framed CONTENT: a border padded by up to 260 model mm a side with the
     * title block hung below the drawing. Given a paper it drew a border that was not one, so the declared extent said
     * nothing a reader could check against the scale printed beside it. The shared paper draws the border at the paper's
     * own edges, so the extent is the sheet - 420 by 297 millimetres times the denominator - and the two numbers in the
     * file now agree.
     */
    @Test
    fun `the frame is the paper at the scale the title block states`() {
        val dxf = render(3)
        val d = denominator(dxf) ?: error("the sheet has to state the scale it prints at")
        val e = extent(dxf)
        assertEquals("the frame's width is the paper at 1:$d", SheetPaper.SHEET.widthMm * d, e[2] - e[0], 2.0)
        assertEquals("the frame's height is the paper at 1:$d", SheetPaper.SHEET.heightMm * d, e[3] - e[1], 2.0)
    }

    private companion object {
        /** The gate's character advance per unit of text height (check-sheet-overlaps.py). */
        const val ADVANCE = 0.62
    }
}
