// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A bar shape's segment label is a number a reader measures, so it prints at the height the sheet's dimensions print
 * at - one constant, not two that happen to agree.
 *
 * The shape panel is drawn before the sheet is fitted, so its label height was derived from the panel's own width:
 * 0.7 x width/28, which on a strap sheet came out at 60 model mm, 0.600 mm on paper at 1:100, against the 2.0 mm the
 * sheet measures itself against. The labels are queued now and written by the flush, at the style's own text height.
 */
class ShapeLabelHeightTest {

    private fun drawing(denominator: Int?): String = DxfExporter().renderToString(DxfDrawable { ex ->
        ex.addLine2D(0.0, 0.0, 3000.0, 0.0, "DIMENSIONS")
        // Two dimension lines 274 apart: the cap sees the gap, the 2.0 mm floor raises the size back to 400 at 1:200.
        ex.addDimensionH(0.0, 3000.0, 6401.97, "3000")
        ex.addDimensionH(0.0, 3000.0, 6127.5, "3000")
        // Shape labels as the panel queues them: no height of their own any more.
        ex.addShapeLabel(500.0, 400.0, "1350")
        ex.addShapeLabel(900.0, 800.0, "2450", 90.0)
        ex.flushDimensionText(1700.0, denominator)
    })

    /** Every TEXT height the flush wrote, with the string it wrote it for, read entity by entity. */
    private fun texts(dxf: String): List<Pair<String, Double>> {
        val lines = dxf.split("\n")
        val out = ArrayList<Pair<String, Double>>()
        var text: String? = null
        var h = 0.0
        var i = 0
        while (i + 1 < lines.size) {
            val code = lines[i].trim()
            val v = lines[i + 1].trim()
            if (code == "0") {
                text?.let { out.add(it to h) }
                text = null; h = 0.0
            }
            if (code == "1") text = v
            if (code == "40") h = v.toDoubleOrNull() ?: h
            i += 2
        }
        text?.let { out.add(it to h) }
        return out
    }

    @Test
    fun aShapeLabelPrintsAtTheDimensionHeightNotAtThePanelsOwn() {
        val all = texts(drawing(200))
        val labels = all.filter { it.first == "1350" || it.first == "2450" }
        assertEquals("both labels are written", 2, labels.size)
        // 2.0 mm at 1:200 is 400 units: the floor, which is the height the dimensions on this sheet print at.
        labels.forEach { assertEquals("label '${it.first}'", 400.0, it.second, 0.01) }
    }

    /**
     * One constant, not two that agree: the label prints at the floor the dimension style is held to, 2.0 mm times the
     * denominator the sheet fitted at. If the two ever diverged the paper check would hold them to different floors and
     * the sheet would look inconsistent for a reason nobody could find.
     */
    @Test
    fun aLabelPrintsAtTheFloorTheDimensionsAreHeldTo() {
        val label = texts(drawing(200)).first { it.first == "1350" }.second
        assertEquals("2.0 mm at 1:200", 2.0 * 200.0, label, 0.01)
    }

    /** The anchor is on the bar; the label is placed off it in units of its own height, so a taller label steps back. */
    @Test
    fun aTallerLabelIsPlacedFurtherFromItsBar() {
        val dxf = drawing(200)
        val lines = dxf.split("\n")
        var x = 0.0; var y = 0.0; var text = ""
        val placed = ArrayList<Triple<String, Double, Double>>()
        var i = 0
        while (i + 1 < lines.size) {
            val code = lines[i].trim(); val v = lines[i + 1].trim()
            if (code == "1") text = v
            if (code == "10") x = v.toDoubleOrNull() ?: x
            if (code == "20") y = v.toDoubleOrNull() ?: y
            if (code == "0" && text.isNotEmpty()) { placed.add(Triple(text, x, y)); text = "" }
            i += 2
        }
        val label = placed.first { it.first == "1350" }
        // Anchor was (500, 400) and the height is 400: x = 500 - 1.2 * 400, y = 400 + 0.6 * 400.
        assertEquals(500.0 - 1.2 * 400.0, label.second, 0.01)
        assertEquals(400.0 + 0.6 * 400.0, label.third, 0.01)
    }

    @Test
    fun aRotatedLabelKeepsItsRotation() {
        val dxf = drawing(200)
        assertTrue("a 90 degree label is still a 90 degree label", dxf.contains("50\n90"))
    }

    /**
     * The fit measures what the flush will write, so the extent has to be the box the label actually lands in - the
     * same two factors and the same width advance, asked before anything is written.
     */
    @Test
    fun theMeasuredExtentIsTheBoxTheLabelLandsIn() {
        val ex = DxfExporter()
        ex.addShapeLabel(500.0, 400.0, "1350")
        val e = ex.pendingShapeLabelExtent(400.0)
        assertTrue("a queued label reports an extent", e != null)
        assertEquals(500.0 - 1.2 * 400.0, e!![0], 1e-9)
        assertEquals(400.0 + 0.6 * 400.0, e[1], 1e-9)
        assertEquals(500.0 - 1.2 * 400.0 + 4 * 0.62 * 400.0, e[2], 1e-9)
        assertEquals(400.0 + 0.6 * 400.0 + 400.0, e[3], 1e-9)
    }

    /** A taller label claims more of the sheet, which is what makes the fit reserve room for it. */
    @Test
    fun aTallerLabelClaimsMoreOfTheSheet() {
        val small = DxfExporter().also { it.addShapeLabel(500.0, 400.0, "1350") }
        val tall = DxfExporter().also { it.addShapeLabel(500.0, 400.0, "1350") }
        val a = small.pendingShapeLabelExtent(60.0)!!
        val b = tall.pendingShapeLabelExtent(400.0)!!
        assertTrue("400 is wider than 60", (b[2] - b[0]) > (a[2] - a[0]))
        assertTrue("400 is taller than 60", (b[3] - b[1]) > (a[3] - a[1]))
        // The panel's old height and the paper height are 6.7 apart on the strap, so the box has to be too.
        assertEquals(400.0 / 60.0, (b[2] - b[0]) / (a[2] - a[0]), 1e-9)
    }

    /** No labels queued, no extent: the fit must not read a null as a box at the origin. */
    @Test
    fun noQueuedLabelsMeansNoExtent() {
        assertTrue(DxfExporter().pendingShapeLabelExtent(400.0) == null)
    }

    /** A drawing whose one shape label has to live in a cell of [cell] model units. */
    private fun drawingInCell(cell: Double, denominator: Int, minHeight: Double = 1700.0): String =
        DxfExporter().renderToString(DxfDrawable { ex ->
            ex.addLine2D(0.0, 0.0, 3000.0, 0.0, "DIMENSIONS")
            ex.addDimensionH(0.0, 3000.0, 6401.97, "3000")
            ex.addShapeLabel(500.0, 400.0, "1350", 0.0, cell, "BAR SHAPES")
            ex.flushDimensionText(minHeight, denominator)
        })

    /**
     * The cell decides when the body height does not fit it: a label takes the cell's height rather than crossing into
     * the row below, and the dimension strings on the same sheet stay where the style put them.
     */
    @Test
    fun aLabelTakesTheCellHeightWhenTheBodyHeightDoesNotFit() {
        val t = texts(drawingInCell(428.0, 200))
        val dim = t.first { it.first == "3000" }.second
        val label = t.first { it.first == "1350" }.second
        assertTrue("the body height is taller than the cell in this case: $dim against 428", dim > 428.0)
        assertEquals("the label prints at the cell, not at the body height", 428.0, label, 1e-9)
    }

    /** Where the cell is roomy, nothing changes: the label keeps the sheet's own height. */
    @Test
    fun aRoomyCellLeavesTheLabelAtTheSheetHeight() {
        val t = texts(drawingInCell(343.0, 100, minHeight = 250.0))
        val dim = t.first { it.first == "3000" }.second
        val label = t.first { it.first == "1350" }.second
        assertTrue("the cell is roomy for a 1:100 sheet: $dim against 343", dim <= 343.0)
        assertEquals("a roomy cell does not change the height", dim, label, 1e-9)
    }

    /**
     * A cell that cannot hold the 2.0 mm floor is a sheet that has to change, and it says so with the numbers rather
     * than printing under the floor.
     */
    @Test
    fun aCellUnderTheFloorRefusesAndNamesWhatItCannotHold() {
        try {
            drawingInCell(300.0, 200)
            throw AssertionError("a 300 unit cell cannot hold the 2.0 mm floor at 1:200 and the flush must refuse")
        } catch (e: IllegalStateException) {
            val m = e.message ?: ""
            assertTrue("the message names the panel: $m", m.contains("BAR SHAPES"))
            assertTrue("the message names the cell: $m", m.contains("300"))
            assertTrue("the message names the floor: $m", m.contains("400"))
            assertTrue("the message names the shortfall: $m", m.contains("100"))
        }
    }
}
