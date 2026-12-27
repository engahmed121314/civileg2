// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.ShearWallResult
import com.civileg.app.domain.WallType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Cross ties are a requirement this page does not schedule, so it reports them as a note and never as a row.
 *
 * The row that used to stand here, "Cross ties not required", could only pass, and it was emitted on exactly the
 * wall that needed no ties; the wall that needed them got a note and no row at all. A reader took that passing row
 * for evidence that the page checks cross ties, on the one wall where it does not. These tests pin both directions:
 * no row either way, and a note that states the comparison for this wall instead of the rule in general.
 *
 * The provided percentage each test looks for is computed from the result's own vertical layout, so the tests do
 * not carry a number of their own and do not break when the layout changes.
 */
class ECPWallCrossTieNoteTest {
    private val engine = ECPShearWall()

    private fun rows(r: ShearWallResult) = r.safetyChecks.filter { it.name.startsWith("Cross ties") }
    private fun notes(r: ShearWallResult) = r.codeNotes.filter { it.startsWith("Cross ties") }

    /** The percentage of the section the vertical layout provides, as the note prints it. */
    private fun provided(input: ShearWallInput, r: ShearWallResult): String =
        "%.2f %%".format(r.verticalReinforcement.providedArea / (input.wallThickness * input.wallLength) * 100.0)

    @Test
    fun aWallUnderTheTriggerHasNoRowAndSaysNoTiesAreRequired() {
        val input = ShearWallInput(wallType = WallType.ORDINARY)
        val r = engine.designWall(input)
        assertEquals("no cross-tie row on a wall that needs no ties: ${rows(r).map { it.name }}", 0, rows(r).size)
        val note = notes(r).singleOrNull()
        assertTrue("one cross-tie note, found ${notes(r).size}", note != null)
        assertTrue(note!!, note.contains(provided(input, r)))
        assertTrue(note, note.contains("not above the 1.00 %"))
        assertTrue(note, note.contains("no cross ties are required for this wall"))
        assertTrue(note, note.contains("this page does not schedule them"))
    }

    @Test
    fun aWallOverTheOnePerCentLimbHasNoRowAndSaysTiesAreRequired() {
        // The engine's distributed vertical steel is the code minimum on every wall, so the 1 % limb is reached
        // only by the rounding of a very short wall: on an ordinary wall the layout provides 0.40 % and the
        // compression limb is what fires. A short wall makes the provided ratio exceed 1 % honestly, which is
        // what lets this test reach the limb at all.
        val input = ShearWallInput(
            wallType = WallType.ORDINARY, wallLength = 120.0, wallThickness = 120.0,
            axialLoad = 100.0, bendingMoment = 0.0, shearForce = 5.0)
        val r = engine.designWall(input)
        assertTrue("the provided ratio must exceed 1 % for this test to reach the limb, it is ${provided(input, r)}",
            r.verticalReinforcement.providedArea / (input.wallThickness * input.wallLength) > 0.01)
        assertEquals("no cross-tie row on a wall that needs ties: ${rows(r).map { it.name }}", 0, rows(r).size)
        val note = notes(r).singleOrNull()
        assertTrue("one cross-tie note, found ${notes(r).size}", note != null)
        assertTrue(note!!, note.contains(provided(input, r)))
        assertTrue(note, note.contains("above the 1.00 %"))
        assertTrue(note, note.contains("they are required for this wall"))
    }

    @Test
    fun aWallWhollyInCompressionHasNoRowAndSaysTiesAreRequired() {
        val input = ShearWallInput(wallType = WallType.ORDINARY, axialLoad = 16000.0, bendingMoment = 0.0)
        val r = engine.designWall(input)
        assertTrue("the axial load must put the section wholly in compression, c = ${r.neutralAxisDepth}",
            r.neutralAxisDepth >= input.wallLength)
        assertEquals("no cross-tie row on a wall that needs ties: ${rows(r).map { it.name }}", 0, rows(r).size)
        val note = notes(r).singleOrNull()
        assertTrue("one cross-tie note, found ${notes(r).size}", note != null)
        assertTrue(note!!, note.contains("wholly in compression"))
        assertTrue(note, note.contains("c = %.0f mm".format(r.neutralAxisDepth)))
        assertTrue(note, note.contains("Lw = %.0f mm".format(input.wallLength)))
        assertTrue(note, note.contains(provided(input, r)))
        assertTrue(note, note.contains("they are required for this wall"))
    }

    @Test
    fun aDuctileWallStatesTheOnePerCentLimbAndNoRow() {
        val input = ShearWallInput(
            wallType = WallType.SPECIAL, endBarCount = 4, endBarDiameter = 16.0, endZoneLength = 600.0)
        val r = engine.designWall(input)
        assertEquals("no cross-tie row on a ductile wall: ${rows(r).map { it.name }}", 0, rows(r).size)
        val note = notes(r).singleOrNull()
        assertTrue("one cross-tie note, found ${notes(r).size}", note != null)
        assertTrue(note!!, note.startsWith("Cross ties (6-8-3-3-2"))
        assertTrue(note, note.contains(provided(input, r)))
        assertTrue(note, note.contains("not above the 1.00 %"))
        assertTrue(note, note.contains("no cross ties are required for this wall"))
    }

    @Test
    fun aWallWhoseFlexureDidNotRunSaysTheStateIsNotEstablished() {
        val input = ShearWallInput(wallType = WallType.ORDINARY, axialLoad = 60000.0, bendingMoment = 0.0)
        val r = engine.designWall(input)
        assertTrue("flexure must not have run for this test to mean anything", r.neutralAxisDepth.isNaN())
        assertEquals("no cross-tie row when the state is unknown: ${rows(r).map { it.name }}", 0, rows(r).size)
        val note = notes(r).singleOrNull()
        assertTrue("one cross-tie note, found ${notes(r).size}", note != null)
        assertTrue(note!!, note.contains("flexure did not run"))
        assertTrue(note, note.contains("this page does not schedule cross ties"))
    }
}
