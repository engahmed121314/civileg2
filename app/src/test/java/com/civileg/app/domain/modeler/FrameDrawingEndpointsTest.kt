// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.modeler

import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameMemberType
import com.civileg.app.domain.entities.FrameMaterialType
import com.civileg.app.domain.entities.FrameNode
import com.civileg.app.domain.entities.ConcreteSectionProps
import com.civileg.app.domain.entities.SupportType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The elevation drawing and the DXF are the two things a user takes off this page, and both must place a member at the node
 * coordinates it was modelled at. An inclined member is where a drawing built from member type, a storey height or a
 * horizontal span would drift from the model, so it is the case pinned here: a column from (0,0) to (1,3) must be drawn
 * from (0,0) to (1,3), in millimetres, with no snap to a vertical.
 */
class FrameDrawingEndpointsTest {

    private fun node(id: Int, x: Double, y: Double, support: SupportType = SupportType.Free) =
        FrameNode(id, x, y, support)

    /** Every LINE on the MEMBERS layer as (x1, y1, x2, y2), read straight out of the DXF pair stream. */
    private fun memberLines(dxf: String): List<List<Double>> {
        val rows = dxf.lines()
        val out = mutableListOf<List<Double>>()
        var i = 0
        var type: String? = null
        var layer: String? = null
        var x1: Double? = null
        var y1: Double? = null
        var x2: Double? = null
        var y2: Double? = null
        fun flush() {
            if (type == "LINE" && layer == "MEMBERS" && x1 != null && y1 != null && x2 != null && y2 != null) {
                out += listOf(x1!!, y1!!, x2!!, y2!!)
            }
            type = null; layer = null; x1 = null; y1 = null; x2 = null; y2 = null
        }
        while (i + 1 < rows.size) {
            val code = rows[i].trim()
            val value = rows[i + 1]
            if (code == "0") {
                flush()
                type = value.trim()
            } else when (code) {
                "8" -> layer = value.trim()
                "10" -> x1 = value.trim().toDoubleOrNull()
                "20" -> y1 = value.trim().toDoubleOrNull()
                "11" -> x2 = value.trim().toDoubleOrNull()
                "21" -> y2 = value.trim().toDoubleOrNull()
            }
            i += 2
        }
        flush()
        return out
    }

    @Test
    fun `inclined column is drawn from its node coordinates`() {
        val nodes = listOf(node(1, 0.0, 0.0, SupportType.Fixed), node(2, 1.0, 3.0))
        val members = listOf(
            FrameMember(
                id = 1, nodeI = 1, nodeJ = 2,
                materialType = FrameMaterialType.Concrete,
                memberType = FrameMemberType.Column,
                concreteSection = ConcreteSectionProps(300.0, 300.0, 30.0, 420.0, 50.0),
                name = "C1"
            )
        )
        val dxf = FrameDxfBuilder.build(nodes, members, emptyList(), emptyList(), emptyList())
        val lines = memberLines(dxf)
        assertEquals("one member, one LINE", 1, lines.size)
        val l = lines.single()
        // Nodes are in metres, the drawing is in millimetres: (0,0) to (1000,3000).
        assertEquals(0.0, l[0], 1e-6)
        assertEquals(0.0, l[1], 1e-6)
        assertEquals(1000.0, l[2], 1e-6)
        assertEquals(3000.0, l[3], 1e-6)
    }

    @Test
    fun `a member drawn as a column type is still drawn between its nodes`() {
        // Same geometry declared Beam: the drawing must follow the nodes, not the member type.
        val nodes = listOf(node(1, 0.0, 0.0), node(2, 2.5, 1.5))
        val members = listOf(
            FrameMember(
                id = 7, nodeI = 1, nodeJ = 2,
                materialType = FrameMaterialType.Concrete,
                memberType = FrameMemberType.Beam,
                concreteSection = ConcreteSectionProps(250.0, 500.0, 30.0, 420.0, 50.0),
                name = "B1"
            )
        )
        val dxf = FrameDxfBuilder.build(nodes, members, emptyList(), emptyList(), emptyList())
        val l = memberLines(dxf).single()
        assertEquals(0.0, l[0], 1e-6)
        assertEquals(0.0, l[1], 1e-6)
        assertEquals(2500.0, l[2], 1e-6)
        assertEquals(1500.0, l[3], 1e-6)
        assertTrue("the DXF must be a well-formed file", dxf.contains("SECTION") && dxf.contains("EOF"))
    }
}
