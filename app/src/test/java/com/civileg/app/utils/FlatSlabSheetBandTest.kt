package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The flat slab sheet's lower band: the notes column, the schedule and the frame. Four properties, all
 * measured on the rendered DXF rather than on the constants that produced it:
 *
 *  1. no text sits outside the sheet border;
 *  2. the notes column and the schedule band do not overlap;
 *  3. the lowest schedule row is inside the frame;
 *  4. the frame is no taller than [FlatSlabDxfSheet.MAX_FRAME_HEIGHT], the sheet's own limit.
 *
 * The case carries three warnings that each wrap to two lines, so the band is measured the way a real
 * design grows it. The frame grows downwards with the schedule, so there is no fixed lower bound to
 * assert: what degrades is the scale, which is why the cap is a limit in the sheet and the test reads it
 * from there instead of carrying a number of its own.
 */
class FlatSlabSheetBandTest {

    private val scheduleLayer = "0_BBS_TABLE"

    private fun parsed(entries: Int = 6) = DxfLayoutLint.parse(
        DxfExporter().renderToString(FlatSlabSheetSamples.sheet(entries))
    )

    private fun frame(dxf: DxfLayoutLint.Parsed) = dxf.polys
        .filter { it.layer.equals("SHEET", true) && it.closed }
        .maxByOrNull { val b = it.box; (b.x1 - b.x0) * (b.y1 - b.y0) }!!.box

    @Test
    fun noTextLeavesTheSheetBorder() {
        val p = parsed()
        val border = frame(p)
        val outside = p.texts.filterNot { border.contains(it.box) }
        assertTrue("text outside the border: " + outside.joinToString("; ") { it.describe() }, outside.isEmpty())
    }

    @Test
    fun notesColumnAndScheduleBandDoNotOverlap() {
        val p = parsed()
        val notes = p.texts.filter { it.layer.equals("TEXT", true) }
        val schedule = p.texts.filter { it.layer.equals(scheduleLayer, true) }
        assertTrue("schedule band is empty, the case is not exercising it", schedule.isNotEmpty())
        val clashes = notes.flatMap { n -> schedule.filter { it.box.overlaps(n.box) }.map { n to it } }
        assertTrue(
            "notes and schedule overlap: " + clashes.joinToString("; ") { (n, s) -> n.describe() + " / " + s.describe() },
            clashes.isEmpty()
        )
    }

    @Test
    fun lowestScheduleRowIsInsideTheFrame() {
        val p = parsed()
        val border = frame(p)
        val schedule = p.texts.filter { it.layer.equals(scheduleLayer, true) }
        assertTrue("schedule band is empty, the case is not exercising it", schedule.isNotEmpty())
        val lowest = schedule.minOf { it.box.y0 }
        assertTrue("lowest schedule row at y $lowest is below the frame bottom ${border.y0}", lowest >= border.y0)
    }

    @Test
    fun frameIsNoTallerThanTheSheetsLimit() {
        val border = frame(parsed())
        val height = border.y1 - border.y0
        assertTrue(
            "frame height $height exceeds the sheet limit ${FlatSlabDxfSheet.MAX_FRAME_HEIGHT}",
            height <= FlatSlabDxfSheet.MAX_FRAME_HEIGHT
        )
    }

    @Test
    fun aLongScheduleStaysInsideTheSameLimit() {
        // Sixteen schedule rows is more than one panel produces: the band must shrink rather than grow
        // the page, which is the whole point of the cap being in the sheet.
        val border = frame(parsed(entries = 16))
        val height = border.y1 - border.y0
        assertTrue(
            "frame height $height exceeds the sheet limit ${FlatSlabDxfSheet.MAX_FRAME_HEIGHT} with 16 schedule rows",
            height <= FlatSlabDxfSheet.MAX_FRAME_HEIGHT
        )
    }
}
