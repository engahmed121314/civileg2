// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.domain.entities.SteelGrade
import com.civileg.app.domain.entities.SteelSectionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The steel sheet as a file: a channel and a tube, drawn and written to build/reports/sheets.
 *
 * The shape each member is drawn as is decided by steelSheetShapeOf and asserted in SteelSheetShapeTest; what no test
 * has produced is the drawing itself, as a file a person can open and look at. The lane that would export it from a
 * phone (the Page Device Artifacts workflow) is dispatch-only and has failed every run of the day, including on
 * master, so these sheets are written here instead: the unit-test lane uploads build/reports/sheets as the `sheets`
 * artifact, and the two files below travel with it.
 *
 * What is asserted is what makes the file the member's own drawing rather than a shape that merely exists: the tube
 * carries exactly the two circles of a hollow round, the channel carries none, and a channel of the same envelope as an
 * I-section is not the same file.
 */
class SteelSheetDxfTest {

    private fun dxfOf(name: String, section: SteelSectionType): String {
        val drawing = ElementDxfDrawings.steelSheet(title = name, section = section)
        assertTrue("the sheet must draw $name", drawing != null)
        val dxf = DxfExporter().renderToString(drawing!!)
        val out = java.io.File("build/reports/sheets/$name.dxf")
        out.parentFile?.mkdirs()
        out.writeText(dxf)
        return dxf
    }

    /** How many entities of [type] the file carries: the writer puts an entity's type on its own group-0 line. */
    private fun entities(dxf: String, type: String): Int = dxf.lines().count { it.trim() == type }

    private val channel = SteelSectionType.CSection(
        h = 200.0, bf = 75.0, tf = 11.5, tw = 8.5, grade = SteelGrade.ST37, customName = "UPN 200"
    )

    private val tube = SteelSectionType.CHS(
        outerDiameter = 168.3, thickness = 6.3, grade = SteelGrade.ST37, customName = "CHS 168.3x6.3"
    )

    private val iSection = SteelSectionType.ISection(
        h = 200.0, bf = 75.0, tf = 11.5, tw = 8.5, grade = SteelGrade.ST37, customName = "I 200x75"
    )

    @Test
    fun aTubeIsDrawnAsTwoCirclesAndAChannelAsItsThreePlates() {
        val tubeDxf = dxfOf("SteelTubeCHS168", tube)
        val channelDxf = dxfOf("SteelChannelUPN200", channel)

        assertEquals("a hollow round is the outside circle and the wall inside it: " +
            tubeDxf.lines().filter { it.trim() == "CIRCLE" }.size + " circles in the tube sheet", 2, entities(tubeDxf, "CIRCLE"))
        assertEquals("a channel has no circle in it: " + entities(channelDxf, "CIRCLE") + " in the channel sheet",
            0, entities(channelDxf, "CIRCLE"))
        // The sheet draws every rectangle as four LINE entities, so the channel's three plates are twelve lines before
        // the frame and the dimensions are counted.
        assertTrue("the channel is its web and two flanges: " + entities(channelDxf, "LINE") + " lines",
            entities(channelDxf, "LINE") >= 12)
        assertTrue("the channel sheet must be a DXF document", channelDxf.contains("ENTITIES"))
        assertTrue("the tube sheet must be a DXF document", tubeDxf.contains("ENTITIES"))
    }

    @Test
    fun aChannelOfTheSameEnvelopeIsNotAnISection() {
        val channelDxf = dxfOf("SteelChannelUPN200", channel)
        val iDxf = dxfOf("SteelISection200x75", iSection)
        assertNotEquals(
            "the defect this sheet is fixed for: a channel exported as an I of the same depth and width",
            iDxf, channelDxf
        )
    }
}
