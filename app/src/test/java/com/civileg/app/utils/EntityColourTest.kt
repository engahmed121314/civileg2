package com.civileg.app.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An entity's colour is optional and defaults to the layer's.
 *
 * The drawing carries a colour per bar mark, and a colour is only worth carrying if the entity that does not ask for one
 * is exactly what it was: a DXF entity with no group 62 takes its layer's colour, which is how every sheet in this
 * exporter has always been drawn. So the default writes nothing, and a drawing that never asks for a colour produces
 * the same file it produced before the parameter existed.
 */
class EntityColourTest {

    private fun draw(block: DxfExporter.() -> Unit): String =
        DxfExporter().renderToString(DxfDrawable { ex -> ex.block() })

    private fun entityWith(dxf: String, type: String, needle: String): String {
        val blocks = dxf.split("\n0\n")
        val hit = blocks.firstOrNull { it.startsWith("$type\n") && it.contains(needle) }
        assertTrue("the drawing has a $type carrying \"$needle\"", hit != null)
        return hit!!
    }

    @Test
    fun anEntityThatAsksForAColourCarries62() {
        val dxf = draw { addLine2D(0.0, 0.0, 1000.0, 0.0, "REBAR", colour = 4) }
        val line = entityWith(dxf, "LINE", "REBAR")
        assertTrue("the line carries its colour index: $line", line.contains("62\n4\n"))
    }

    @Test
    fun anEntityThatAsksForNoColourIsLeftToItsLayer() {
        val dxf = draw { addLine2D(0.0, 0.0, 1000.0, 0.0, "REBAR") }
        val line = entityWith(dxf, "LINE", "REBAR")
        assertFalse("no 62 on a BYLAYER entity: $line", line.contains("\n62\n"))
    }

    /** The whole drawing, not one entity: a sheet that asks for no colour anywhere writes no 62 anywhere. */
    @Test
    fun aDrawingWithNoColoursWritesNo62AtAll() {
        val dxf = draw {
            addLine2D(0.0, 0.0, 3000.0, 0.0, "REBAR")
            addCircle(500.0, 500.0, 120.0, "STIRRUPS")
            addArc(0.0, 0.0, 200.0, 0.0, 90.0, "REBAR")
            addPolyline(listOf(0.0 to 0.0, 500.0 to 0.0, 500.0 to 500.0), "FOOTINGS", closed = true)
            addText(0.0, 0.0, "12 @ 150", 100.0, "TEXT")
        }
        // The TABLES section writes 62 for the layer table itself, so the question is about the entities only.
        val entities = dxf.substring(dxf.indexOf("2\nENTITIES"), dxf.indexOf("0\nENDSEC", dxf.indexOf("2\nENTITIES")))
        assertFalse("a plain sheet carries no colour index on any entity", entities.contains("\n62\n"))
    }

    @Test
    fun textAndCirclesTakeAColourToo() {
        val dxf = draw {
            addText(0.0, 0.0, "1", 100.0, "TEXT", colour = 1)
            addCircle(500.0, 500.0, 120.0, "STIRRUPS", colour = 3)
            addPolyline(listOf(0.0 to 0.0, 500.0 to 0.0), "FOOTINGS", closed = false, colour = 5)
            addArc(0.0, 0.0, 200.0, 0.0, 90.0, "REBAR", colour = 6)
        }
        assertTrue(dxf.contains("62\n1\n") && dxf.contains("62\n3\n") && dxf.contains("62\n5\n") && dxf.contains("62\n6\n"))
    }

    /** The colour goes on the entity, not the layer: the layer name is still written and still the caller's. */
    @Test
    fun theLayerIsStillWrittenBesideTheColour() {
        val dxf = draw { addLine2D(0.0, 0.0, 1000.0, 0.0, "REBAR", colour = 110) }
        val line = entityWith(dxf, "LINE", "REBAR")
        assertTrue("layer survives: $line", line.contains("8\nREBAR\n"))
        assertTrue("colour 110 is the spring green the palette uses: $line", line.contains("62\n110\n"))
    }
}
