package com.civileg.app.domain.modeler

import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameNode
import com.civileg.app.domain.entities.MemberLoad
import com.civileg.app.domain.entities.MemberLoadType
import com.civileg.app.domain.entities.NodalLoad
import com.civileg.app.domain.entities.SlabPanel
import com.civileg.app.domain.entities.SupportType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameDxfBuilderTest {

    private val squareNodes = listOf(
        FrameNode(1, 0.0, 0.0, SupportType.Pin),
        FrameNode(2, 4.0, 0.0, SupportType.Roller),
        FrameNode(3, 4.0, 3.0),
        FrameNode(4, 0.0, 3.0)
    )

    private val squareMembers = listOf(
        FrameMember(1, 1, 2),
        FrameMember(2, 2, 3),
        FrameMember(3, 3, 4),
        FrameMember(4, 4, 1)
    )

    @Test
    fun writesAc1027HeaderTablesAndBlocks() {
        val dxf = FrameDxfBuilder.build(squareNodes, squareMembers, emptyList(), emptyList(), emptyList())

        assertTrue(dxf.startsWith("0\nSECTION\n2\nHEADER"))
        assertTrue(dxf.contains("\$ACADVER\n1\nAC1027"))
        assertTrue(dxf.contains("\$HANDSEED\n5\nFFFFFFFF"))
        // Geometry is written in millimeters, so the header must declare INSUNITS = 4.
        assertTrue(dxf.contains("\$INSUNITS\n70\n4"))
        assertTrue(dxf.contains("0\nSECTION\n2\nTABLES"))
        assertTrue(dxf.contains("2\nLTYPE"))
        assertTrue(dxf.contains("2\nLAYER"))
        assertTrue(dxf.contains("2\nSTYLE"))
        assertTrue(dxf.contains("2\nBLOCK_RECORD"))
        assertTrue(dxf.contains("2\n*Model_Space"))
        assertTrue(dxf.contains("0\nSECTION\n2\nBLOCKS"))
        assertTrue(dxf.contains("0\nSECTION\n2\nOBJECTS"))
        assertTrue(dxf.contains("2\nMEMBERS"))
        assertTrue(dxf.endsWith("0\nENDSEC\n0\nEOF\n"))
    }

    @Test
    fun declaresDefaultLayerAndWellFormedLinetypes() {
        val dxf = FrameDxfBuilder.build(squareNodes, squareMembers, emptyList(), emptyList(), emptyList())
        val tags = tags(dxf)

        // Layer "0" is mandatory in every DXF file.
        assertTrue(tags.any { it.first == 2 && it.second == "0" })

        // Every LTYPE entry must declare exactly as many dash items (73) as it emits (49).
        var i = 0
        var linetypes = 0
        while (i < tags.size) {
            if (tags[i] == (0 to "LTYPE") && tags.getOrNull(i + 1)?.first == 5) {
                var j = i + 1
                var dashCount = -1
                var emitted = 0
                while (j < tags.size && tags[j].first != 0) {
                    when (tags[j].first) {
                        73 -> dashCount = tags[j].second.toInt()
                        49 -> emitted++
                    }
                    j++
                }
                assertEquals("LTYPE dash count mismatch", dashCount, emitted)
                linetypes++
                i = j
            } else {
                i++
            }
        }
        assertEquals("Expected three linetype definitions", 3, linetypes)
    }

    @Test
    fun assignsUniqueHandlesToEveryObjectAndEntity() {
        val dxf = FrameDxfBuilder.build(
            squareNodes,
            squareMembers,
            listOf(NodalLoad(nodeId = 2, fx = 10.0, fy = -20.0, loadCase = "LL")),
            listOf(MemberLoad(memberId = 1, loadType = MemberLoadType.UDL, value = 12.5)),
            listOf(SlabPanel(id = 1, nodeIds = listOf(1, 2, 3, 4)))
        )
        val tags = tags(dxf)
        val handles = tags.filter { it.first == 5 }.map { it.second }

        assertTrue("Handles must not be empty", handles.isNotEmpty())
        assertTrue("Handles must be unique", handles.size == handles.distinct().size)
        assertTrue("Handles must be hexadecimal", handles.all { it.matches(Regex("[0-9A-F]+")) })

        // All model entities are owned by the *Model_Space block record.
        val modelSpaceHandle = handleOf(tags, "BLOCK_RECORD", "*Model_Space")
        assertTrue(modelSpaceHandle.isNotEmpty())
        val entitiesSection = dxf.substringAfter("2\nENTITIES").substringBefore("0\nENDSEC")
        assertTrue(entitiesSection.contains("330\n$modelSpaceHandle"))
    }

    @Test
    fun everyEntityCarriesRequiredSubclassMarker() {
        val dxf = FrameDxfBuilder.build(
            squareNodes,
            squareMembers,
            emptyList(),
            emptyList(),
            listOf(SlabPanel(id = 1, nodeIds = listOf(1, 2, 3, 4)))
        )

        assertTrue(dxf.contains("100\nAcDbLine"))
        assertTrue(dxf.contains("100\nAcDbCircle"))
        assertTrue(dxf.contains("100\nAcDbText"))
        assertTrue(dxf.contains("100\nAcDbPolyline"))
        assertTrue(dxf.contains("100\nAcDbEntity"))
    }

    @Test
    fun convertsMetersToMillimeters() {
        val nodes = listOf(
            FrameNode(1, 1.25, -2.5),
            FrameNode(2, 2.0, 0.0)
        )
        val dxf = FrameDxfBuilder.build(
            nodes,
            listOf(FrameMember(1, 1, 2)),
            emptyList(),
            emptyList(),
            emptyList()
        )

        // The model is 750 x 2500 mm, so the sheet picks 1:20 and places it at (-1625, 1710).
        // Old assertions: the file contained "1250.000", "-2500.000" and "2000.000" - the model's own millimetres,
        // from when the DXF was model millimetres on no paper. Those three strings are gone because every coordinate
        // now carries the sheet's placement.
        // New: the same conversion read off the placed line - the vector is still metres x 1000, and the placed
        // coordinates are that vector plus the sheet's offset, which is what a reader measures on the paper.
        val line = memberLine(dxf)
        assertEquals(-375.0, line[0], 1e-6)
        assertEquals(-790.0, line[1], 1e-6)
        assertEquals(375.0, line[2], 1e-6)
        assertEquals(1710.0, line[3], 1e-6)
        assertEquals("dx = (2.0 - 1.25) m in mm", 750.0, line[2] - line[0], 1e-6)
        assertEquals("dy = (0.0 - (-2.5)) m in mm", 2500.0, line[3] - line[1], 1e-6)
    }

    /**
     * The first LINE on the MEMBERS layer as (x1, y1, x2, y2), read from the DXF pair stream.
     *
     * The sheet places the model, so a coordinate on its own says nothing about the model: every assertion about
     * geometry in this file reads the placed line and then subtracts, and the subtraction is the model's own vector.
     */
    private fun memberLine(dxf: String): List<Double> {
        val rows = dxf.lines()
        var i = 0
        var type: String? = null
        var layer: String? = null
        val vals = HashMap<String, Double>()
        while (i + 1 < rows.size) {
            val code = rows[i].trim()
            val value = rows[i + 1].trim()
            if (code == "0") {
                if (type == "LINE" && layer == "MEMBERS" &&
                    listOf("10", "20", "11", "21").all { vals.containsKey(it) }
                ) {
                    return listOf(vals.getValue("10"), vals.getValue("20"), vals.getValue("11"), vals.getValue("21"))
                }
                type = value
                layer = null
                vals.clear()
            } else when (code) {
                "8" -> layer = value
                "10", "20", "11", "21" -> value.toDoubleOrNull()?.let { vals[code] = it }
            }
            i += 2
        }
        throw AssertionError("no LINE on the MEMBERS layer in the DXF")
    }

    @Test
    fun writesClosedSlabPolylineWithFourVertices() {
        val slab = SlabPanel(
            id = 1,
            nodeIds = listOf(1, 2, 3, 4),
            thicknessMm = 200.0
        )
        val dxf = FrameDxfBuilder.build(
            squareNodes,
            squareMembers,
            emptyList(),
            emptyList(),
            listOf(slab)
        )

        // LWPOLYLINE (DXF 2000+) with 4 corners and closed flag = 1 (no duplicated vertex)
        assertTrue(dxf.contains("8\nSLABS\n100\nAcDbPolyline\n90\n4\n70\n1"))
        // LWPOLYLINE embeds vertices directly, no separate VERTEX entities
        assertTrue(dxf.contains("S1 200.00mm"))
    }

    @Test
    fun writesLoadCaseLayersAndLoadLabels() {
        val nodalLoad = NodalLoad(nodeId = 2, fx = 10.0, fy = -20.0, loadCase = "LL")
        val memberLoad = MemberLoad(
            memberId = 1,
            loadType = MemberLoadType.UDL,
            value = 12.5,
            loadCase = "Wind X"
        )
        val dxf = FrameDxfBuilder.build(
            squareNodes,
            squareMembers,
            listOf(nodalLoad),
            listOf(memberLoad),
            emptyList()
        )

        assertTrue(dxf.contains("2\nLOAD_LL"))
        assertTrue(dxf.contains("2\nLOAD_WIND_X"))
        assertTrue(dxf.contains("Fx=10.00 Fy=-20.00"))
        assertTrue(dxf.contains("w=12.50 kN/m"))
    }

    @Test
    fun writesSupportsAndJoints() {
        val dxf = FrameDxfBuilder.build(squareNodes, squareMembers, emptyList(), emptyList(), emptyList())

        assertTrue(dxf.contains("8\nSUPPORTS"))
        assertTrue(dxf.contains("8\nJOINTS"))
        assertTrue(dxf.contains("8\nTEXT"))
    }

    @Test
    fun hiddenLayersOmitTheirEntitiesButKeepLayerTable() {
        val slab = SlabPanel(id = 1, nodeIds = listOf(1, 2, 3, 4), thicknessMm = 200.0)
        val nodalLoad = NodalLoad(nodeId = 2, fx = 10.0, fy = -20.0, loadCase = "LL")
        val memberLoad = MemberLoad(
            memberId = 1,
            loadType = MemberLoadType.UDL,
            value = 12.5,
            loadCase = "DL"
        )
        val dxf = FrameDxfBuilder.build(
            squareNodes,
            squareMembers,
            listOf(nodalLoad),
            listOf(memberLoad),
            listOf(slab),
            layers = ModelerLayerVisibility(
                grid = false,
                joints = false,
                members = false,
                supports = false,
                loads = false,
                slabs = false
            )
        )
        val entities = dxf.substringAfter("2\nENTITIES").substringBefore("0\nENDSEC")

        assertFalse(entities.contains("8\nGRID"))
        assertFalse(entities.contains("8\nSLABS"))
        assertFalse(entities.contains("8\nMEMBERS"))
        assertFalse(entities.contains("8\nSUPPORTS"))
        assertFalse(entities.contains("8\nJOINTS"))
        assertFalse(entities.contains("8\nLOAD_LL"))
        assertTrue(dxf.contains("2\nMEMBERS"))
        assertTrue(dxf.contains("2\nGRID"))
    }

    @Test
    fun emptyModelStillProducesValidFile() {
        val dxf = FrameDxfBuilder.build(emptyList(), emptyList(), emptyList(), emptyList(), emptyList())

        assertTrue(dxf.startsWith("0\nSECTION\n2\nHEADER"))
        // Old assertion: the ENTITIES section was exactly "0\nSECTION\n2\nENTITIES\n0\nENDSEC" - empty, because a
        // model with no nodes drew nothing at all. It is not empty now, and that is the point: the sheet is drawn
        // whether or not there is a model on it, which is the difference between a blank file and a blank sheet that
        // says what it is. The model layers are still absent, asserted below.
        assertTrue(dxf.contains("0\nSECTION\n2\nENTITIES\n"))
        assertTrue(dxf.contains("0\nSECTION\n2\nOBJECTS"))
        assertTrue(dxf.endsWith("0\nEOF\n"))

        // An empty model still produces a sheet that names itself: a border, a title block, the paper's own name and
        // a stated scale. This is the assertion the fifth condition turns on - a reader must be able to say what the
        // sheet is without a drawing on it.
        assertTrue("the sheet carries a border", dxf.contains("8\nSHEET"))
        assertTrue("the sheet carries a title block", dxf.contains("8\nTITLE"))
        assertTrue("the sheet names its paper", dxf.contains("A3 LANDSCAPE"))
        assertTrue("the sheet states its scale", dxf.contains("SCALE: 1:50"))
        // A3 at 1:50 is 21000 x 14850 mm of border, centred on the origin.
        assertTrue("border left/bottom corner", dxf.contains("-10500.000") && dxf.contains("-7425.000"))
        assertTrue("border right/top corner", dxf.contains("10500.000") && dxf.contains("7425.000"))
        // Nothing is drawn on it: no model, so no member, joint or support entity.
        assertFalse("no member is drawn on an empty model", dxf.contains("8\nMEMBERS"))
        assertFalse("no joint is drawn on an empty model", dxf.contains("8\nJOINTS"))
        assertFalse("no support is drawn on an empty model", dxf.contains("8\nSUPPORTS"))
    }

    /**
     * A member is labelled by its type and id on the drawing, never by the name the engineer typed. A name typed
     * in Arabic has no glyph on the sheet, and a machine transliteration of a name is a guess printed on a drawing;
     * the typed name stays on the screen and in the report, where it is read whole.
     */
    @Test
    fun aMemberIsLabelledByTypeAndIdAndNeverByTheTypedName() {
        val typed = listOf(
            FrameMember(1, 1, 2, name = "كمرة السطح"),
            FrameMember(2, 2, 3, name = "B2"),
            FrameMember(3, 3, 4, name = "")
        )
        val dxf = FrameDxfBuilder.build(squareNodes, typed, emptyList(), emptyList(), emptyList())

        // Every member label is present, in the type-and-id form the report's "#" column agrees with.
        assertTrue(dxf.contains("BEAM #1"))
        assertTrue(dxf.contains("BEAM #2"))
        assertTrue(dxf.contains("BEAM #3"))
        // Neither the typed Arabic name nor the typed Latin name reaches the sheet.
        assertFalse("the typed Arabic name must not be drawn", dxf.contains("كمرة"))
        assertFalse("a typed name must not be drawn at all", dxf.contains("\nB2\n"))
        // And no label on the sheet carries Arabic script.
        assertFalse(dxf, Regex("[\u0600-\u06FF]").containsMatchIn(dxf))
    }

    private fun tags(dxf: String): List<Pair<Int, String>> {
        val lines = dxf.trimEnd('\n').split('\n')
        assertEquals("DXF group codes must pair with a value", 0, lines.size % 2)
        return (lines.indices step 2).map { index -> lines[index].toInt() to lines[index + 1] }
    }

    /** Returns the group-5 handle of the first record of [type], optionally matching a group-2 name. */
    private fun handleOf(tags: List<Pair<Int, String>>, type: String, name: String? = null): String {
        var index = 0
        while (index < tags.size) {
            if (tags[index] == (0 to type)) {
                var cursor = index + 1
                var handle = ""
                var recordName: String? = null
                while (cursor < tags.size && tags[cursor].first != 0) {
                    when (tags[cursor].first) {
                        5 -> handle = tags[cursor].second
                        2 -> recordName = tags[cursor].second
                    }
                    cursor++
                }
                if (name == null || recordName == name) return handle
                index = cursor
            } else {
                index++
            }
        }
        return ""
    }
}
