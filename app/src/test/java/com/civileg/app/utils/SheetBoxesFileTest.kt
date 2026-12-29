package com.civileg.app.utils

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.calculations.ecp.ECPFlatSlab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The boxes file beside a scripted sheet is about that sheet, and says what each box is the box of.
 *
 * Two things could go wrong and neither is visible on the sheet: the file could carry the hash of a different drawing,
 * or its lines could name strings the DXF never printed. The first makes the file an alibi, the second makes it a
 * record of nothing, and a checker reading either would be answering about a drawing it does not hold.
 */
class SheetBoxesFileTest {

    private fun sheet(lxMm: Double, lyMm: Double): Pair<String, String> {
        val input = FlatSlabInput(lx = lxMm, ly = lyMm)
        val res = ECPFlatSlab().design(input)
        val exporter = DxfExporter()
        val dxf = exporter.renderToString(
            FlatSlabDxfSheet.typicalPanelSheet(
                input = input, res = res, codeLabel = "ECP 203",
                concreteLabel = "fcu = " + input.fcu + " MPa (cube)"
            )
        )
        return dxf to SheetBoxesFile.of(exporter, dxf, "flat_slab_short")
    }

    @Test
    fun theBoxesFileNamesTheDrawingItSitsBeside() {
        val (dxf, boxes) = sheet(4500.0, 4500.0)
        val header = boxes.lineSequence().first { it.startsWith("# dxf-sha256 ") }
        assertEquals("# dxf-sha256 " + SheetBoxesFile.sha256(dxf), header)
    }

    @Test
    fun everyBoxNamesAStringTheDrawingPrints() {
        val (dxf, boxes) = sheet(4500.0, 4500.0)
        val lines = boxes.lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }.toList()
        assertTrue("the boxes file is empty", lines.isNotEmpty())
        for (line in lines) {
            val parts = line.split(" ", limit = 5)
            assertEquals("not an x y w h text line: " + line, 5, parts.size)
            for (i in 0 until 4) parts[i].toDouble()  // throws on a line whose box is not four numbers
            val text = parts[4]
            assertTrue("the boxes file names a string the DXF does not print: " + text, dxf.contains(text))
        }
    }

    @Test
    fun theShortPanelStillHasItsSectionCallouts() {
        // The case exists to render the four gap labels, so a file with no callout in it would be a green that measured
        // nothing. The four are two TOP and two BOT labels, and the check is that the file names callouts at all
        // rather than that it names a particular one: which label sits where is the question the checker answers.
        val (_, boxes) = sheet(4500.0, 4500.0)
        assertTrue("no TOP callout in the boxes file", boxes.contains("TOP:"))
        assertTrue("no BOT callout in the boxes file", boxes.contains("BOT:"))
    }
}
