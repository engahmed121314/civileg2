// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.DesignMethod
import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.PanelType
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.DxfExporter
import com.civileg.app.utils.FlatSlabDxfSheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The punching studs are steel the sheet draws, so they belong in the report row, the schedule and the weight - and
 * all three must read one text and one length, or the page carries two versions of the same bar.
 *
 * The engine designs a count, a diameter and a spacing and no length, so the length is the slab thickness between
 * covers. That derivation is the part a reader has to be able to check, which is why the note is asserted here.
 */
class FlatSlabStudsTest {

    private fun input() = FlatSlabInput(
        panelType = PanelType.INTERIOR, designMethod = DesignMethod.DDM,
        lx = 6000.0, ly = 7500.0, slabThickness = 250.0,
        dropThickness = 0.0, dropSizeX = 0.0, dropSizeY = 0.0,
        columnWidth = 400.0, columnDepth = 400.0, fcu = 30.0, fy = 400.0,
        liveLoad = 3.0, floorFinish = 2.0, numberOfFloors = 10, clearCover = 25.0, storyHeight = 3.0
    )

    private fun result() = CalculationFactory.getFlatSlabDesign(DesignCode.ECP).design(input())

    @Test
    fun theSheetAndTheReportReadOneText() {
        val i = input()
        val r = result()
        // The same count, diameter and spacing FlatSlabDxfSheetTest pins on the sheet.
        assertEquals("240φ8@105", FlatSlabStuds.text(r))
        assertEquals("PUNCHING STUDS: 240φ8@105 (SCHEMATIC)", FlatSlabStuds.callout(r))
        // The sheet prints the helper's line, with the diameter in the DXF's own code.
        val dxf = DxfExporter().renderToString(
            FlatSlabDxfSheet.typicalPanelSheet(i, r, "ECP 203-2025", "fcu = 30.0 MPa (cube)")
        )
        assertTrue(
            "the sheet must print the helper's own callout",
            dxf.contains("PUNCHING STUDS: 240%%c8@105 (SCHEMATIC)")
        )
    }

    @Test
    fun theScheduleCarriesTheStudsAndTheTotalCarriesTheirWeight() {
        val i = input()
        val r = result()
        val ctx = FlatSlabDetailing.codeContext(DesignCode.ECP, i.fcu, i.fy, i.slabThickness)

        // 250 mm slab, one clear cover input of 25 mm on each face.
        assertEquals(200.0, FlatSlabStuds.lengthMm(r, i.slabThickness, i.clearCover)!!, 1e-9)

        val rows = BbsGenerator.generateFlatSlabBbs(
            "FS1", r, i.lx, i.ly, i.clearCover, i.columnWidth, i.columnDepth,
            false, sourceSupported = true, lapContext = ctx, slabThicknessMm = i.slabThickness
        )
        val studRow = rows.last()
        assertEquals("the stud row is the schedule's own row", "S1", studRow.barMark)
        assertEquals(240, studRow.count)
        assertEquals(8, studRow.diameter)
        assertEquals(200.0, studRow.lengthA, 1e-9)
        assertTrue("the stud row carries its weight: ${studRow.totalWeightKg}", studRow.totalWeightKg > 0.0)

        // Without a thickness there is no stud length, so no stud row: a default length would be a number nobody chose.
        val withoutThickness = BbsGenerator.generateFlatSlabBbs(
            "FS1", r, i.lx, i.ly, i.clearCover, i.columnWidth, i.columnDepth,
            false, sourceSupported = true, lapContext = ctx
        )
        assertEquals(rows.size - 1, withoutThickness.size)

        // The figure the report prints and the BOQ prices moves by exactly the stud weight, or stays unissued with it.
        val withoutStuds = FlatSlabDetailing.scheduleSteelKg(r, i.lx, i.ly, i.clearCover, i.columnWidth, i.columnDepth, ctx)
        val withStuds = FlatSlabDetailing.scheduleSteelKg(
            r, i.lx, i.ly, i.clearCover, i.columnWidth, i.columnDepth, ctx, slabThicknessMm = i.slabThickness
        )
        if (withoutStuds == null) {
            assertNull("a schedule that is not issued cannot be issued with studs either", withStuds)
        } else {
            assertNotNull(withStuds)
            assertEquals(withoutStuds + studRow.totalWeightKg, withStuds!!, 1e-6)
        }
    }

    @Test
    fun theNoteStatesTheFormulaAndWhatItLeavesOut() {
        val i = input()
        val note = FlatSlabStuds.noteEn(result(), i.slabThickness, i.clearCover)
        assertNotNull(note)
        // The three values substituted, so a reader can check the arithmetic rather than take a result.
        assertTrue("the formula and its values: $note", note!!.contains("slab thickness 250 mm - cover 25 mm - cover 25 mm"))
        assertTrue("the length it produced: $note", note.contains("= 200 mm each"))
        // And what the length does not include.
        assertTrue("the stud head: $note", note.contains("stud head"))
        assertTrue("the anchor plate: $note", note.contains("anchor plate"))
        assertTrue("the exclusion stated: $note", note.contains("are not included"))
    }

    @Test
    fun noStudsNoTextAndNoLength() {
        val i = input()
        val r = result()
        val without = r.copy(punchingReinforcement = null)
        assertNull(FlatSlabStuds.text(without))
        assertNull(FlatSlabStuds.callout(without))
        assertNull(FlatSlabStuds.lengthMm(without, i.slabThickness, i.clearCover))
        assertNull(FlatSlabStuds.noteEn(without, i.slabThickness, i.clearCover))
    }
}
