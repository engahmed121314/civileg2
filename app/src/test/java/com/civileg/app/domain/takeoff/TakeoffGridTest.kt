package com.civileg.app.domain.takeoff

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The takeoff page's state: what a sheet does as rows are typed, cleared, switched to a deduction and removed, and
 * that the page survives a rotation with every cell it had.
 *
 * The arithmetic itself is pinned in [TakeoffSheetTest]; these are the edits a person makes on the page.
 */
class TakeoffGridTest {

    private fun TakeoffGrid.firstRow(sheet: TakeoffSheet): TakeoffRow = rows(sheet).first()

    @Test
    fun thePageOpensOnTheOfficesEightSheetsEachWithARowToTypeInto() {
        val grid = TakeoffGrid.start()
        assertEquals(8, grid.tabs().size)
        val alwaysPresent = TakeoffSheet.entries.filter { it.alwaysPresent }
        // A loop over an empty filter asserts nothing and passes, so the eight-office claim is proven to have
        // something to check before it is checked.
        assertTrue("no sheet is marked always present, so the loop below checks nothing", alwaysPresent.isNotEmpty())
        alwaysPresent.forEach { sheet ->
            assertEquals(sheet.name, 1, grid.rows(sheet).size)
            assertTrue(sheet.name, TakeoffGrid.isDraft(grid.rows(sheet).first()))
            // A draft is not a refused row: the sheet does not open in a state that reads as an error.
            assertEquals(sheet.name, SheetState.EMPTY, grid.result(sheet).state)
            assertEquals(sheet.name, 0, grid.result(sheet).refusedCount)
        }
        // None of the app's own element sheets is in the strip until one of them carries a row.
        assertFalse(grid.tabs().contains(TakeoffSheet.RAFT))
        assertTrue(grid.isEmpty)
    }

    @Test
    fun typingADimensionTurnsTheDraftIntoARowAndTheSheetSaysWhatItStillWants() {
        var grid = TakeoffGrid.start()
        val row = grid.firstRow(TakeoffSheet.TIE_BEAMS)
        grid = grid.update(row.id, TakeoffField.LENGTH, 6.0)

        // A tie beam with a length and nothing else is a real row, and it is refused naming what is missing.
        val refused = grid.result(TakeoffSheet.TIE_BEAMS)
        assertEquals(SheetState.HAS_REFUSED_ROWS, refused.state)
        assertEquals(1, refused.refusedCount)
        val missing = (refused.rows.single().quantity as RowQuantity.Refused).missing
        assertEquals(listOf(TakeoffField.WIDTH, TakeoffField.HEIGHT, TakeoffField.COUNT), missing)
        assertFalse(grid.isEmpty)

        grid = grid
            .update(row.id, TakeoffField.WIDTH, 0.25)
            .update(row.id, TakeoffField.HEIGHT, 0.5)
            .update(row.id, TakeoffField.COUNT, 4.0)
        val measured = grid.result(TakeoffSheet.TIE_BEAMS)
        assertEquals(SheetState.OK, measured.state)
        assertEquals(3.0, measured.netM3!!, 1e-9)
        assertEquals("6 x 0.25 x 0.5 x 4 = 3 m3", measured.rows.single().quantity.let { (it as RowQuantity.Measured).basis })
    }

    @Test
    fun clearingACellRefusesTheRowAgainAndNamesThatOneField() {
        var grid = TakeoffGrid.start()
        val row = grid.firstRow(TakeoffSheet.SLAB)
        grid = grid
            .update(row.id, TakeoffField.AREA, 40.0)
            .update(row.id, TakeoffField.THICKNESS, 0.2)
            .update(row.id, TakeoffField.COUNT, 1.0)
        assertEquals(8.0, grid.result(TakeoffSheet.SLAB).netM3!!, 1e-9)

        grid = grid.update(row.id, TakeoffField.THICKNESS, null)
        val refused = grid.result(TakeoffSheet.SLAB)
        assertEquals(SheetState.HAS_REFUSED_ROWS, refused.state)
        // The refused row is out of the total, and the sheet says a row is missing rather than presenting 0 as its quantity.
        assertEquals(0.0, refused.netM3!!, 1e-9)
        assertEquals(1, refused.refusedCount)
        assertEquals(
            listOf(TakeoffField.THICKNESS),
            (refused.rows.single().quantity as RowQuantity.Refused).missing
        )
    }

    @Test
    fun aDeductionRowMovesItsQuantityOutOfTheAdditions() {
        var grid = TakeoffGrid.start()
        val addition = grid.firstRow(TakeoffSheet.REINFORCED_FOOTINGS)
        grid = grid
            .update(addition.id, TakeoffField.LENGTH, 1.2)
            .update(addition.id, TakeoffField.WIDTH, 0.8)
            .update(addition.id, TakeoffField.HEIGHT, 0.5)
            .update(addition.id, TakeoffField.COUNT, 4.0)
        grid = grid.addRow(TakeoffSheet.REINFORCED_FOOTINGS)
        val second = grid.rows(TakeoffSheet.REINFORCED_FOOTINGS).last()
        grid = grid
            .update(second.id, TakeoffField.LENGTH, 1.2)
            .update(second.id, TakeoffField.WIDTH, 0.8)
            .update(second.id, TakeoffField.HEIGHT, 0.5)
            .update(second.id, TakeoffField.COUNT, 1.0)
            .setKind(second.id, TakeoffRowKind.DEDUCTION)

        val result = grid.result(TakeoffSheet.REINFORCED_FOOTINGS)
        assertEquals(1.92, result.additionM3, 1e-9)
        assertEquals(0.48, result.deductionM3, 1e-9)
        assertEquals(1.44, result.netM3!!, 1e-9)
        assertEquals(SheetState.OK, result.state)
        assertEquals(2, grid.rows(TakeoffSheet.REINFORCED_FOOTINGS).size)
    }

    @Test
    fun deductionsLargerThanTheAdditionsLeaveTheSheetWithoutANet() {
        var grid = TakeoffGrid.start()
        val row = grid.firstRow(TakeoffSheet.BEAMS)
        grid = grid
            .update(row.id, TakeoffField.LENGTH, 4.0)
            .update(row.id, TakeoffField.WIDTH, 0.3)
            .update(row.id, TakeoffField.HEIGHT, 0.6)
            .update(row.id, TakeoffField.COUNT, 1.0)
            .setKind(row.id, TakeoffRowKind.DEDUCTION)

        val result = grid.result(TakeoffSheet.BEAMS)
        assertEquals(SheetState.DEDUCTIONS_EXCEED_ADDITIONS, result.state)
        assertNull(result.netM3)
        assertEquals(0.0, result.additionM3, 1e-9)
        assertEquals(0.72, result.deductionM3, 1e-9)
    }

    @Test
    fun removingTheLastRowTakesAnAppSheetOutOfTheStripAndKeepsTheOfficesSheets() {
        var grid = TakeoffGrid.start()
        grid = grid.addRow(TakeoffSheet.RAFT)
        assertTrue(grid.tabs().contains(TakeoffSheet.RAFT))

        val raftRow = grid.firstRow(TakeoffSheet.RAFT)
        grid = grid.removeRow(raftRow.id)
        assertFalse(grid.tabs().contains(TakeoffSheet.RAFT))
        assertEquals(8, grid.tabs().size)

        // The office's eight stay in the strip even with no row at all: an empty sheet there is a page that did not load.
        val alwaysPresentHere = TakeoffSheet.entries.filter { it.alwaysPresent }
        assertTrue("no sheet is marked always present, so the loop below checks nothing", alwaysPresentHere.isNotEmpty())
        alwaysPresentHere.forEach { sheet ->
            val only = grid.rows(sheet).firstOrNull()
            if (only != null) grid = grid.removeRow(only.id)
            assertTrue(sheet.name, grid.rows(sheet).isEmpty())
        }
        assertEquals(8, grid.tabs().size)
    }

    @Test
    fun everyAppElementSheetCanBeStartedAndThenStaysInTheStrip() {
        var grid = TakeoffGrid.start()
        val appSheets = TakeoffSheet.entries.filter { !it.alwaysPresent }
        assertEquals(6, appSheets.size)
        appSheets.forEach { sheet ->
            grid = grid.addRow(sheet)
            assertTrue(sheet.name, grid.tabs().contains(sheet))
        }
        assertEquals(14, grid.tabs().size)
        // The office's order is kept and the app's sheets follow it.
        assertEquals(appSheets, grid.tabs().drop(8))
    }

    @Test
    fun aRowThatIsOnlyADescriptionIsRefusedRatherThanIgnored() {
        var grid = TakeoffGrid.start()
        val row = grid.firstRow(TakeoffSheet.GROUND_COLUMNS)
        grid = grid.setDescription(row.id, "C1")
        val refused = grid.result(TakeoffSheet.GROUND_COLUMNS)
        assertEquals(SheetState.HAS_REFUSED_ROWS, refused.state)
        assertEquals(
            listOf(TakeoffField.AREA, TakeoffField.HEIGHT, TakeoffField.COUNT),
            (refused.rows.single().quantity as RowQuantity.Refused).missing
        )
    }

    @Test
    fun thePageComesBackFromASaveWithEveryCellItHad() {
        var grid = TakeoffGrid.start()
        val footing = grid.firstRow(TakeoffSheet.REINFORCED_FOOTINGS)
        grid = grid
            .update(footing.id, TakeoffField.LENGTH, 1.2)
            .update(footing.id, TakeoffField.WIDTH, 0.8)
            .update(footing.id, TakeoffField.HEIGHT, 0.5)
            .update(footing.id, TakeoffField.COUNT, 4.0)
            .setItemNo(footing.id, "1")
            .setDescription(footing.id, "F1 | F2 مشترك")
            .setNote(footing.id, "على محور A\nبجوار الجار")
        grid = grid.addRow(TakeoffSheet.TANKS)
        val tank = grid.firstRow(TakeoffSheet.TANKS)
        grid = grid
            .update(tank.id, TakeoffField.LENGTH, 12.5)
            .update(tank.id, TakeoffField.THICKNESS, 0.25)
            .update(tank.id, TakeoffField.HEIGHT, 3.0)
            .update(tank.id, TakeoffField.COUNT, 2.0)
            .setKind(tank.id, TakeoffRowKind.DEDUCTION)

        val restored = TakeoffGrid.decode(grid.encode())
        assertEquals(grid, restored)
        assertEquals("F1 | F2 مشترك", restored.firstRow(TakeoffSheet.REINFORCED_FOOTINGS).description)
        assertEquals("على محور A\nبجوار الجار", restored.firstRow(TakeoffSheet.REINFORCED_FOOTINGS).note)
        assertEquals(18.75, restored.result(TakeoffSheet.TANKS).deductionM3, 1e-9)
        assertEquals(grid.result(TakeoffSheet.REINFORCED_FOOTINGS).netM3, restored.result(TakeoffSheet.REINFORCED_FOOTINGS).netM3)
        // A row added after a restore gets an id nothing in the restored page already holds.
        val more = restored.addRow(TakeoffSheet.TANKS)
        assertEquals(more.rows(TakeoffSheet.TANKS).map { it.id }.toSet().size, more.rows(TakeoffSheet.TANKS).size)
    }

    @Test
    fun aSaveFromAnotherBuildDoesNotBreakTheRestore() {
        val encoded = """
            takeoff-grid-1
            next=9
            TIE_BEAMS|r1|1|ADDITION|||
            NOSUCHSHEET|r2|1|ADDITION|||
            SLAB|r3|1|ADDITION|||AREA=40,THICKNESS=0.2,COUNT=1,NOSUCHFIELD=3
        """.trimIndent()
        val grid = TakeoffGrid.decode(encoded)
        // The office's eight are in the strip whatever a save holds; the sheet named by a build that no longer has it is dropped.
        assertEquals(8, grid.tabs().size)
        assertTrue(grid.tabs().contains(TakeoffSheet.SLAB))
        assertEquals(8.0, grid.result(TakeoffSheet.SLAB).netM3!!, 1e-9)
        // The unknown field is dropped, not carried as a zero.
        assertEquals(null, grid.firstRow(TakeoffSheet.SLAB).dims[TakeoffField.HEIGHT])
        assertEquals(9, grid.addRow(TakeoffSheet.SLAB).rows(TakeoffSheet.SLAB).last().id.removePrefix("r").toInt())
    }

    @Test
    fun aStringThatIsNotThisPagesSaveGivesAnEmptyPageRatherThanThrowing() {
        assertEquals(TakeoffGrid(), TakeoffGrid.decode(""))
        assertEquals(TakeoffGrid(), TakeoffGrid.decode("something else entirely"))
    }
}
