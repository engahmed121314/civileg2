package com.civileg.app

import com.civileg.app.ui.compose.components.drawings.parseDxfSheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The shipping DXF reader must draw what a dimension and an insert keep in their blocks.
 *
 * This is the parser the page uses: the card draws DxfSheetView, the PDF embeds the capture of that card, and
 * [parseDxfSheet] is what turns the DXF into what either of them shows. It walked the ENTITIES section only, so a
 * DIMENSION - which keeps its lines and its number in the anonymous block it names - drew nothing, and every sheet
 * this app exported came out undimensioned with its dimensions sitting in the file.
 *
 * It lives in androidTest rather than in the JVM suite because the file it exercises pulls in Compose, and a test of
 * the shipping parser that cannot run where the shipping parser runs is the mistake this one exists to prevent.
 */
class DxfSheetViewBlocksTest {

    // No leading newline: the reader pairs lines two at a time, and a leading blank line shifts every pair by one,
    // so the fixture would be parsed as garbage and the test would fail for its own reason rather than the reader's.
    private fun dxf(blocks: String, entities: String) = buildString {
        append("0\nSECTION\n2\nBLOCKS\n")
        if (blocks.isNotBlank()) { append(blocks.trim('\n')); append("\n") }
        append("0\nENDSEC\n0\nSECTION\n2\nENTITIES\n")
        if (entities.isNotBlank()) { append(entities.trim('\n')); append("\n") }
        append("0\nENDSEC\n0\nEOF\n")
    }

    private val dimBlock = "\n0\nBLOCK\n2\n*D1\n70\n1\n10\n0.0\n20\n0.0\n" +
        "\n0\nLINE\n8\nDIMENSIONS\n10\n0.0\n20\n0.0\n11\n2050.0\n21\n0.0\n" +
        "\n0\nTEXT\n8\nDIMENSIONS\n10\n1000.0\n20\n40.0\n40\n70.0\n1\n2050\n" +
        "\n0\nENDBLK\n"

    private val dimEntity = "\n0\nDIMENSION\n8\nDIMENSIONS\n2\n*D1\n10\n0.0\n20\n0.0\n1\n2050\n"

    @Test
    fun aDimensionDrawsTheLineAndTheNumberInItsBlock() {
        val entities = parseDxfSheet(dxf(dimBlock, dimEntity))
        assertTrue("a DIMENSION must draw the block it names, not nothing", entities.isNotEmpty())
        val line = entities.firstOrNull { it.kind == 'L' }
        assertTrue("the dimension line is missing", line != null)
        assertEquals(2050.0, line!!.xs.max(), 0.01)
        val text = entities.firstOrNull { it.kind == 'T' }
        assertTrue("the dimension's number is missing", text != null)
        assertEquals("2050", text!!.text)
    }

    @Test
    fun anInsertPlacesItsBlockAtTheInsertionPoint() {
        val insert = "\n0\nINSERT\n8\n0\n2\n*D1\n10\n5000.0\n20\n3000.0\n"
        val entities = parseDxfSheet(dxf(dimBlock, insert))
        val line = entities.firstOrNull { it.kind == 'L' }
        assertTrue("an INSERT must place the block it names", line != null)
        assertEquals(5000.0, line!!.xs.min(), 0.01)
        assertEquals(7050.0, line.xs.max(), 0.01)
        assertEquals(3000.0, line.ys.min(), 0.01)
    }

    @Test
    fun aPlainLineStillDrawsOnce() {
        val line = "\n0\nLINE\n8\n0\n10\n0.0\n20\n0.0\n11\n100.0\n21\n0.0\n"
        assertEquals(1, parseDxfSheet(dxf("", line)).size)
    }
}
