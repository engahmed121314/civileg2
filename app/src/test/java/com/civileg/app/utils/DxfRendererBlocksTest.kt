package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A DXF whose geometry lives inside a block must still draw.
 *
 * A DIMENSION carries its lines and its number in the anonymous block it names, and an INSERT carries the block it
 * places. A reader that walks only the ENTITIES section draws neither, and that is how every sheet this app exported
 * came out undimensioned: the dimension was in the file and in no drawing made from it. These cases fail if the reader
 * goes back to skipping them.
 */
class DxfRendererBlocksTest {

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
    fun aDimensionDrawsTheGeometryInItsBlock() {
        val prims = DxfBitmapRenderer.parse(dxf(dimBlock, dimEntity))
        assertTrue("a DIMENSION must draw the block it names, not nothing", prims.isNotEmpty())
        val line = prims.filterIsInstance<DxfBitmapRenderer.Prim.Line>().firstOrNull()
        assertTrue("the dimension line is missing", line != null)
        assertEquals(2050.0, line!!.x2, 0.01)
        val text = prims.filterIsInstance<DxfBitmapRenderer.Prim.Text>().firstOrNull()
        assertTrue("the dimension's number is missing", text != null)
        assertEquals("2050", text!!.s)
    }

    @Test
    fun anInsertPlacesItsBlockAtTheInsertionPoint() {
        val insert = "\n0\nINSERT\n8\n0\n2\n*D1\n10\n5000.0\n20\n3000.0\n"
        val prims = DxfBitmapRenderer.parse(dxf(dimBlock, insert))
        val line = prims.filterIsInstance<DxfBitmapRenderer.Prim.Line>().firstOrNull()
        assertTrue("an INSERT must place the block it names", line != null)
        assertEquals(5000.0, line!!.x1, 0.01)
        assertEquals(3000.0, line.y1, 0.01)
        assertEquals(7050.0, line.x2, 0.01)
    }

    @Test
    fun aPlainLineStillDrawsOnce() {
        val line = "\n0\nLINE\n8\n0\n10\n0.0\n20\n0.0\n11\n100.0\n21\n0.0\n"
        val prims = DxfBitmapRenderer.parse(dxf("", line))
        assertEquals(1, prims.size)
    }
}
