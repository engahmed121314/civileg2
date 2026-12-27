// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.domain.entities.BoltConnectionType
import com.civileg.app.domain.entities.BoltGrade
import com.civileg.app.domain.entities.BoltPattern
import com.civileg.app.domain.entities.ConnectionType
import com.civileg.app.domain.entities.SteelGrade
import com.civileg.app.domain.entities.SteelSectionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The steel sheet draws the member it is given, and refuses the ones it cannot draw instead of drawing an I.
 *
 * Every steel export used to call `steelISection`, so a channel, an angle, a tube or a tee was drawn as an I-section on
 * a file carrying that member's real name and capacities. The drawing was the wrong member and nothing on the sheet
 * said so - worse than no file, because a file that looks authoritative gets used. This test pins the mapping shape by
 * shape, and pins the refusal for the one type the sheet cannot draw honestly.
 */
class SteelSheetShapeTest {

    private fun source(path: String): String {
        val candidates = listOf(
            File("src/main/java/com/civileg/app/$path"),
            File("app/src/main/java/com/civileg/app/$path"),
            File("src/main/java/com/civileg/app/$path")
        )
        return (candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("not found from " + File(".").absolutePath + ": $path")).readText()
    }

    private val g = SteelGrade.ST37

    @Test
    fun `every section type maps to its own geometry`() {
        assertEquals(SteelSheetShape.I, steelSheetShapeOf(SteelSectionType.ISection(h = 400.0, bf = 180.0, tf = 12.0, tw = 8.0, grade = g)))
        assertEquals(SteelSheetShape.CHANNEL, steelSheetShapeOf(SteelSectionType.CSection(h = 200.0, bf = 75.0, tf = 10.0, tw = 6.0, grade = g)))
        assertEquals(SteelSheetShape.ANGLE, steelSheetShapeOf(SteelSectionType.LSection(legA = 75.0, legB = 75.0, thickness = 8.0, grade = g)))
        assertEquals(SteelSheetShape.TUBE_ROUND, steelSheetShapeOf(SteelSectionType.CHS(outerDiameter = 168.3, thickness = 6.0, grade = g)))
        assertEquals(SteelSheetShape.TUBE_ROUND, steelSheetShapeOf(SteelSectionType.Pipe(outerDiameter = 168.3, wallThickness = 7.1, grade = g)))
        assertEquals(SteelSheetShape.TUBE_RECT, steelSheetShapeOf(SteelSectionType.RHS(width = 100.0, height = 50.0, thickness = 4.0, grade = g)))
        assertEquals(SteelSheetShape.TEE, steelSheetShapeOf(SteelSectionType.TSection(flangeWidth = 150.0, flangeThickness = 10.0, webDepth = 150.0, webThickness = 8.0, grade = g)))
        assertEquals(
            SteelSheetShape.PLATE_GIRDER,
            steelSheetShapeOf(
                SteelSectionType.PlateGirder(
                    h = 1200.0, bfTop = 300.0, bfBot = 400.0, tfTop = 16.0, tfBot = 20.0, tw = 10.0, grade = g
                )
            )
        )
    }

    @Test
    fun `a shape the sheet cannot draw is refused, and the refusal names the member`() {
        val builtUp = SteelSectionType.BuiltUp(
            sections = listOf(SteelSectionType.ISection(h = 400.0, bf = 180.0, tf = 12.0, tw = 8.0, grade = g)),
            connectionType = ConnectionType.Bolted(
                boltDiameter = 20.0,
                boltGrade = BoltGrade.GRADE_8_8,
                numberOfBolts = 6,
                boltPattern = BoltPattern.DOUBLE_ROW,
                connectionType = BoltConnectionType.BEARING
            )
        )
        assertNull("a built-up member is a composite, not one rolled shape", steelSheetShapeOf(builtUp))
        val refusal = steelSheetRefusal(builtUp)
        assertTrue("a refused shape must say why", refusal != null)
        assertTrue(
            "the refusal must name the member: $refusal",
            refusal!!.contains(builtUp.sectionName) || refusal.contains(builtUp.displayName)
        )
    }

    @Test
    fun `a drawable shape has no refusal`() {
        assertNull(steelSheetRefusal(SteelSectionType.CSection(h = 200.0, bf = 75.0, tf = 10.0, tw = 6.0, grade = g)))
    }

    @Test
    fun `the export path has no I-section fallback`() {
        val vm = source("viewmodel/SteelViewModel.kt")
        assertTrue(
            "the steel export calls steelISection directly again: that is the fallback that drew a channel as an I",
            !vm.contains("ElementDxfDrawings.steelISection(")
        )
        assertTrue("the export must go through the shape-aware builder", vm.contains("ElementDxfDrawings.steelSheet("))
        assertTrue("the export must be able to say why it refused", vm.contains("fun dxfUnavailableReason()"))
    }

    @Test
    fun `there is a builder for every shape the mapping can return`() {
        val sheet = source("utils/ElementDxfDrawings.kt")
        listOf(
            "steelISection", "steelChannel", "steelAngle", "steelTubeRound",
            "steelTubeRect", "steelTee", "steelPlateGirder"
        ).forEach { builder ->
            assertTrue("no builder for $builder: a shape the mapping returns must have geometry", sheet.contains("fun $builder("))
        }
    }
}
