// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A dimension has to survive the export as a dimension, not as a line with a number typed next to it.
 *
 * These tests read the emitted DXF as the pair list it is and check the things a reader depends on: a DIMENSION
 * entity exists, it names a DIMSTYLE record that the file carries, that record scales the style instead of leaving
 * DIMSCALE at 0, the anonymous block it references exists and holds the geometry, and the old exploded form - a free
 * TEXT in model space carrying the same number - is gone rather than left running alongside.
 */
class DxfDimensionEntityTest {

    private class Entity(val type: String, val codes: List<Pair<String, String>>, val section: String, val block: String) {
        fun value(code: String): String? = codes.firstOrNull { it.first == code }?.second
        fun values(code: String): List<String> = codes.filter { it.first == code }.map { it.second }
    }

    private fun drawing(textHeight: Double = 50.0): String = DxfExporter().renderToString(DxfDrawable { ex ->
        ex.addLine2D(0.0, 0.0, 3000.0, 0.0, "DIMENSIONS")
        ex.addDimensionH(0.0, 3000.0, 200.0, "3000")
        ex.addDimensionV(0.0, 600.0, -200.0, "600")
        ex.flushDimensionText(textHeight)
    })

    /** The file as its (code, value) pairs, grouped into entities, with the section and block each one sits in. */
    private fun entities(dxf: String): List<Entity> {
        val lines = dxf.split("\n")
        val pairs = ArrayList<Pair<String, String>>()
        var i = 0
        while (i + 1 < lines.size) {
            pairs.add(lines[i].trim() to lines[i + 1])
            i += 2
        }
        val out = ArrayList<Entity>()
        var section = ""
        var block = ""
        var j = 0
        while (j < pairs.size) {
            val (code, value) = pairs[j]
            if (code == "0" && value == "SECTION") {
                section = pairs.getOrNull(j + 1)?.takeIf { it.first == "2" }?.second ?: ""
            }
            if (code == "0" && value == "BLOCK") {
                // The block's name is the 2 code before the geometry that follows.
                var k = j + 1
                while (k < pairs.size && pairs[k].first != "2") k++
                block = pairs.getOrNull(k)?.second ?: ""
            }
            if (code == "0" && value == "ENDBLK") block = ""
            if (code == "0" && value != "SECTION" && value != "ENDSEC" && value != "TABLE" && value != "ENDTAB") {
                val codes = ArrayList<Pair<String, String>>()
                var k = j + 1
                while (k < pairs.size && pairs[k].first != "0") {
                    codes.add(pairs[k])
                    k++
                }
                out.add(Entity(value, codes, section, block))
                j = k - 1
            }
            j++
        }
        return out
    }

    @Test
    fun aDimensionIsWrittenAsADimensionEntityAndNotAsLineAndText() {
        val all = entities(drawing())
        val dims = all.filter { it.section == "ENTITIES" && it.type == "DIMENSION" }
        assertEquals("two dimensions were drawn, so two DIMENSION entities are expected", 2, dims.size)

        // The old form is gone: no free TEXT in model space carries either dimension's number.
        val freeText = all.filter { it.section == "ENTITIES" && it.type == "TEXT" }.mapNotNull { it.value("1") }
        assertFalse("a dimension number must not also be a free TEXT: $freeText", freeText.contains("3000"))
        assertFalse("a dimension number must not also be a free TEXT: $freeText", freeText.contains("600"))
    }

    @Test
    fun everyDimensionNamesAStyleTheFileCarries() {
        val all = entities(drawing())
        val styleNames = all.filter { it.type == "DIMSTYLE" }.mapNotNull { it.value("2") }.toSet()
        assertTrue("the RBCT DIM family should be in the table: $styleNames", styleNames.any { it.startsWith("RBCT DIM ") })
        val dims = all.filter { it.section == "ENTITIES" && it.type == "DIMENSION" }
        dims.forEach { d ->
            val named = d.value("3")
            assertTrue("dimension names style '$named', which the table does not carry: $styleNames", named in styleNames)
        }
    }

    /**
     * The style is the drawing scale, so DIMSCALE is the scale and the block's text height is DIMTXT x DIMSCALE.
     * This is the arithmetic that was wrong: the records carried DIMSCALE 0, which means "scale to the viewport",
     * so a dimension using them would have printed at the paper size in model units - invisible on a real drawing.
     */
    @Test
    fun theStyleScalesItsPaperTextOntoTheDrawing() {
        val all = entities(drawing(textHeight = 50.0))
        val dim = all.first { it.section == "ENTITIES" && it.type == "DIMENSION" }
        val styleName = dim.value("3")!!
        val style = all.first { it.type == "DIMSTYLE" && it.value("2") == styleName }
        val dimScale = style.value("40")!!.toDouble()
        val dimTxt = style.value("140")!!.toDouble()
        assertEquals("a 50 mm annotation height is a 1:20 drawing", 20.0, dimScale, 1e-9)
        assertEquals("the paper text height is the office's 2.5 mm", 2.5, dimTxt, 1e-9)

        val blockName = dim.value("2")!!
        val blockText = all.first { it.section == "BLOCKS" && it.block == blockName && it.type == "TEXT" }
        assertEquals("the block's text height must be DIMTXT x DIMSCALE", dimTxt * dimScale,
            blockText.value("40")!!.toDouble(), 1e-9)
    }

    @Test
    fun theDimensionReferencesABlockThatHoldsWhatItDraws() {
        val all = entities(drawing())
        val dims = all.filter { it.section == "ENTITIES" && it.type == "DIMENSION" }
        dims.forEach { d ->
            val blockName = d.value("2")
            assertTrue("dimension $blockName must name an anonymous block", blockName != null && blockName.startsWith("*D"))
            val inBlock = all.filter { it.section == "BLOCKS" && it.block == blockName }
            assertTrue("block $blockName is missing from the BLOCKS section", inBlock.isNotEmpty())
            assertTrue("block $blockName draws no lines", inBlock.any { it.type == "LINE" })
            assertTrue("block $blockName draws no arrowhead", inBlock.any { it.type == "SOLID" })
            val texts = inBlock.filter { it.type == "TEXT" }.mapNotNull { it.value("1") }
            assertTrue("block $blockName does not carry the dimension text $texts", d.value("1") in texts)
        }
    }

    /** The printed number stays the app's, and the measured distance is carried beside it so the two can be compared. */
    @Test
    fun thePrintedNumberAndTheMeasurementAgree() {
        val all = entities(drawing())
        val dims = all.filter { it.section == "ENTITIES" && it.type == "DIMENSION" }
        val byText = dims.associate { it.value("1") to it.value("42")?.toDouble() }
        assertEquals(3000.0, byText["3000"] ?: -1.0, 1e-6)
        assertEquals(600.0, byText["600"] ?: -1.0, 1e-6)
    }
}
