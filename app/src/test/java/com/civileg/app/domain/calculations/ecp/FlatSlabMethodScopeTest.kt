package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.DesignMethod
import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.PanelType
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.calculations.FlatSlabMethodScope
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.DxfExporter
import com.civileg.app.utils.FlatSlabDxfSheet
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ECP flat slab page designs by the empirical coefficient method of 6-2-5-5 and applies none of 6-8-2-2-1's seven
 * frame-detailing requirements. That is a scope the page owes its reader, and the row's complaint was that the
 * disclosure existed once and never reached an artefact.
 *
 * Two assertions, because one surface is not the row: the report's basis notes must carry it, and so must the sheet's
 * DESIGN NOTES block. Each fails on its own if the disclosure is dropped from that surface alone.
 */
class FlatSlabMethodScopeTest {

    private fun input() = FlatSlabInput(
        panelType = PanelType.INTERIOR, designMethod = DesignMethod.DDM,
        lx = 6000.0, ly = 7500.0, slabThickness = 250.0,
        dropThickness = 0.0, dropSizeX = 0.0, dropSizeY = 0.0,
        columnWidth = 400.0, columnDepth = 400.0, fcu = 30.0, fy = 400.0,
        liveLoad = 3.0, floorFinish = 2.0, numberOfFloors = 10, clearCover = 25.0, storyHeight = 3.0
    )

    @Test
    fun `the report's basis notes say what the method is and what it does not apply`() {
        val res = CalculationFactory.getFlatSlabDesign(DesignCode.ECP).design(input())
        assertTrue(
            "the basis notes must carry the scope sentence: " + res.codeNotes.joinToString("; "),
            res.codeNotes.any { it == FlatSlabMethodScope.EN }
        )
        assertTrue(
            "and it must name the clause it does not apply: " + res.codeNotes.joinToString("; "),
            res.codeNotes.any { it.contains("6-8-2-2-1") && it.contains("6-2-5-5") }
        )
    }

    @Test
    fun `the sheet's design notes carry the same sentence`() {
        val i = input()
        val res = CalculationFactory.getFlatSlabDesign(DesignCode.ECP).design(i)
        val dxf = DxfExporter().renderToString(
            FlatSlabDxfSheet.typicalPanelSheet(i, res, "ECP 203-2025", "fcu = 30.0 MPa (cube)")
        )
        // The note is wrapped to the sheet's notes width, so the assertion reads the fragments that cannot be split
        // and cannot come from any other note on the sheet.
        assertTrue(
            "the sheet's notes must name the clause it does not apply",
            dxf.contains("6-8-2-2-1")
        )
        assertTrue(
            "and must name the method it does apply",
            dxf.contains("empirical coefficient method of ECP 203 6-2-5-5")
        )
    }
}
