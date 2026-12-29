package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The index the DXF states is resolved to the colour it means, and the four the sources disagree on resolve to nothing.
 *
 * The print paints from this table and the DXF states the index, so a wrong triple here colours a mark as another mark
 * with nothing on the sheet to show it. These cases pin the values two published tables agree on, and pin the absence of
 * the four that they do not.
 */
class DxfAciColourTest {

    @Test
    fun theDocumentedBasicsAreWhatOfficeDrawingStandardNames() {
        assertEquals(DxfAciColour.Rgb(255, 0, 0), DxfAciColour.rgb(1))
        assertEquals(DxfAciColour.Rgb(0, 255, 255), DxfAciColour.rgb(4))
        assertEquals(DxfAciColour.Rgb(255, 0, 255), DxfAciColour.rgb(6))
        assertEquals(DxfAciColour.Rgb(128, 128, 128), DxfAciColour.rgb(8))
    }

    @Test
    fun everyPaletteIndexResolvesExceptTheFourTintRows() {
        val palette = (BarMarkColours.BOTTOM + BarMarkColours.TOP).toSet()
        val unresolved = palette.filter { DxfAciColour.rgb(it) == null }.toSet()
        assertEquals("only the tint rows may be unresolved", setOf(141, 151, 152, 161), unresolved)
    }

    @Test
    fun theTintRowsResolveToNothingRatherThanToAGuess() {
        for (aci in listOf(141, 151, 152, 161)) assertNull("index " + aci, DxfAciColour.rgb(aci))
    }

    @Test
    fun anIndexOutsideTheTableResolvesToNothing() {
        assertNull(DxfAciColour.rgb(0))
        assertNull(DxfAciColour.rgb(256))
        assertNull(DxfAciColour.rgb(999))
    }

    @Test
    fun thePackedColourIsOpaqueAndInChannelOrder() {
        assertEquals(0xFF00FFFF.toInt(), DxfAciColour.rgb(4)!!.argb)
        assertTrue(DxfAciColour.rgb(4)!!.argb ushr 24 == 0xFF)
    }
}
