package com.civileg.app.utils

import com.civileg.app.domain.drawing.SheetPaper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * The notes band starts below everything the sheet prints, including a dimension string the queue moved.
 *
 * The fit read three of the four numbers the queues report (left, right, top) and hung the band from the drawing's
 * nominal bottom. A string that writeDimension pushed clear of its neighbour, or a row spreadDimensionRows stepped up,
 * sits below that bottom, and the band then began inside it: the notes printed on the string, and the title block sat
 * above a string that was printed under it.
 *
 * The case is a sheet whose two dimensions are close enough that the queue must step one row clear, so the string the
 * band has to clear is one the queue moved rather than one the builder placed. Both assertions read the emitted DXF
 * and the sheet's own recorded extent; neither recomputes where the band should be.
 */
class SheetBandClearsQueuedStringsTest {

    private val widthMm = 12000.0
    private val heightMm = 6000.0

    /** Two dimensions whose rows are too close for their strings: the queue steps the lower one clear. */
    private fun queueDimensions(ex: DxfExporter) {
        ex.addDimensionH(0.0, widthMm, -20.0, "12000")
        ex.addDimensionH(0.0, widthMm, -30.0, "6000")
    }

    /** The sheet, and the denominator it fitted at: the fit records both on the singleton beside the document. */
    private fun render(): Pair<String, Int> {
        val dxf = DxfExporter().renderToString(
            DxfDrawable { ex ->
                queueDimensions(ex)
                ex.sheet("BAND", widthMm, heightMm, "line one", "line two", summaryLines = listOf("NOTE ONE"))
            }
        )
        val denominator = SheetFit.denominatorText().toIntOrNull()
        assertTrue("the sheet recorded no denominator: " + SheetFit.denominatorText(), denominator != null)
        return dxf to denominator!!
    }

    /** The y of the highest note the band printed, read from the emitted file. */
    private fun notesTopY(dxf: String): Double {
        val lines = dxf.lines()
        var best = -Double.MAX_VALUE
        for (i in lines.indices) {
            if (lines[i].trim() != "1") continue
            val text = lines.getOrNull(i + 1)?.trim() ?: continue
            if (!text.startsWith("line ") && !text.startsWith("NOTE")) continue
            for (j in i - 1 downTo 0) {
                if (lines[j].trim() == "20") {
                    val y = lines.getOrNull(j + 1)?.trim()?.toDoubleOrNull() ?: break
                    if (y > best) best = y
                    break
                }
            }
        }
        assertTrue("no note line found in the emitted DXF", best > -Double.MAX_VALUE)
        return best
    }

    /** The lowest box the queue would print, measured the way the fit measures it, at the height the sheet chose. */
    private fun lowestStringBottom(denominator: Int): Double {
        val probe = DxfExporter()
        queueDimensions(probe)
        val dims = probe.pendingDimensionExtent(SheetPaper.BODY_TEXT_MM * denominator)
        assertTrue("the queue reported no extent, so this case measured nothing", dims != null)
        return dims!![1]
    }

    @Test
    fun theBandStartsBelowTheLowestStringTheQueuePrints() {
        val (dxf, denominator) = render()
        val lowest = lowestStringBottom(denominator)
        val notesTop = notesTopY(dxf)
        assertTrue(
            String.format(
                Locale.US,
                "the notes band starts at y %.1f, above the lowest dimension string's bottom at y %.1f " +
                    "(denominator 1:%d) - the band is not hanging from what the queue prints",
                notesTop, lowest, denominator
            ),
            notesTop <= lowest
        )
    }

    /**
     * The four numbers at the front of [SheetFit.extentText], and nothing after them.
     *
     * The line grew a suffix of band parts after a bar, so a sheet that misses its scale says which term of the band
     * moved. The four numbers are unchanged and still first - the comment in SheetFit says so - so a reader that wants
     * the extent takes the part before the bar. Splitting the whole line on spaces splits on the bar and on "top=" and
     * throws NumberFormatException, which is what this test did until now. The count is asserted so the next suffix
     * cannot change what this test is reading without it being told.
     */
    private fun extentNumbers(): List<Double> {
        val head = SheetFit.extentText().substringBefore(" | ")
        val numbers = head.split(" ").map { it.toDouble() }
        assertEquals("the extent line starts with its four numbers: $head", 4, numbers.size)
        return numbers
    }

    @Test
    fun theTitleBlockSitsBelowTheLowestStringTheQueuePrints() {
        render()
        val denominator = SheetFit.denominatorText().toIntOrNull()!!
        val lowest = lowestStringBottom(denominator)
        // The sheet's extent is top - blockBottom + 2 pad, so the block's bottom is recoverable from the numbers the
        // sheet recorded rather than from a constant this test would be inventing.
        val extent = extentNumbers()
        val pad = (maxOf(widthMm, heightMm) * 0.08).coerceIn(40.0, maxOf(260.0, widthMm * 0.03))
        val blockBottom = extent[2] - extent[3] + 2.0 * pad
        assertTrue(
            String.format(
                Locale.US,
                "the title block's bottom is at y %.1f, above the lowest dimension string's bottom at y %.1f " +
                    "(denominator 1:%d, extent %s)",
                blockBottom, lowest, denominator, SheetFit.extentText()
            ),
            blockBottom <= lowest
        )
    }
}
