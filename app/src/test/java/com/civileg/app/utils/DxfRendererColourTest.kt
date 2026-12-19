package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A colour written on a DXF entity is the sheet's decision about what that bar is, and the page that renders the
 * drawing has to read it - otherwise every mark prints in its layer's colour and the colour key on the sheet is a lie.
 *
 * These tests read the parser's output, which is the half that decides: what the paint does with the value is one line
 * of android.graphics.
 */
class DxfRendererColourTest {

    private fun dxf(vararg entities: String): String = buildString {
        append("0\nSECTION\n2\nENTITIES\n")
        entities.forEach { append(it) }
        append("0\nENDSEC\n0\nEOF\n")
    }

    private fun text(x: Int, y: Int, s: String, colour: Int?): String = buildString {
        append("0\nTEXT\n8\nTEXT\n10\n").append(x).append("\n20\n").append(y).append("\n40\n50\n1\n").append(s).append('\n')
        if (colour != null) append("62\n").append(colour).append('\n')
    }

    @Test
    fun aColourOnTheEntityIsRead() {
        val prims = DxfBitmapRenderer.parse(dxf(text(0, 0, "MARK 1", 4), text(0, 100, "MARK 2", 6)))
        assertEquals(listOf(4, 6), prims.filterIsInstance<DxfBitmapRenderer.Prim.Text>().map { it.colour })
    }

    @Test
    fun anEntityWithNoColourSaysSoRatherThanInventingOne() {
        val prims = DxfBitmapRenderer.parse(dxf(text(0, 0, "MARK 1", null)))
        assertNull(prims.filterIsInstance<DxfBitmapRenderer.Prim.Text>().single().colour)
    }

    /** The mark number is the record: a coloured row still prints the number that ties it to the schedule. */
    @Test
    fun theMarkNumberIsStillPrintedInAColouredRow() {
        val prims = DxfBitmapRenderer.parse(dxf(text(0, 0, "1 BOTTOM LONG. 10 x 16 mm", 4)))
        assertEquals("1 BOTTOM LONG. 10 x 16 mm", prims.filterIsInstance<DxfBitmapRenderer.Prim.Text>().single().s)
    }
}
