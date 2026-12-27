// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.takeoff

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The takeoff sheet model, pinned to the office's own conventions and to the two places the app diverges on purpose.
 *
 * The expected quantities are the arithmetic `takeoff_method.md` §3 records for each sheet (`project (1).xlsx`):
 * length x width x depth x number for footings, tie beams and beams; section area x height x number for columns and
 * necks; area x thickness x number for the slab; length x depth per position for excavation.
 */
class TakeoffSheetTest {

    private fun row(
        id: String,
        dims: TakeoffDims,
        kind: TakeoffRowKind = TakeoffRowKind.ADDITION,
        itemNo: String = "1",
        description: String = "بند"
    ) = TakeoffRow(id = id, itemNo = itemNo, description = description, dims = dims, kind = kind)

    private fun measured(result: TakeoffSheetResult, id: String): RowQuantity.Measured =
        result.rows.first { it.row.id == id }.quantity as RowQuantity.Measured

    // ── The three conventions ────────────────────────────────────────────────────────────────────────

    @Test
    fun aFootingIsLengthWidthDepthTimesNumber() {
        val footing = row(
            "f1",
            TakeoffDims.of(
                TakeoffField.LENGTH to 1.2,
                TakeoffField.WIDTH to 0.8,
                TakeoffField.HEIGHT to 0.5,
                TakeoffField.COUNT to 4.0
            )
        )
        val result = TakeoffSheetCalculator.compute(TakeoffSheet.REINFORCED_FOOTINGS, listOf(footing))
        assertEquals(1.92, measured(result, "f1").quantityM3, 1e-9)
        assertEquals("1.2 x 0.8 x 0.5 x 4 = 1.92 m3", measured(result, "f1").basis)
        assertEquals(SheetState.OK, result.state)
        assertEquals(1.92, result.netM3!!, 1e-9)
    }

    @Test
    fun aColumnNeckIsSectionAreaTimesNumberAndAColumnIsAreaTimesHeight() {
        val neck = row("n1", TakeoffDims.of(TakeoffField.AREA to 0.12, TakeoffField.COUNT to 4.0))
        val neckResult = TakeoffSheetCalculator.compute(TakeoffSheet.COLUMN_NECKS, listOf(neck))
        assertEquals(0.48, measured(neckResult, "n1").quantityM3, 1e-9)

        val column = row(
            "c1",
            TakeoffDims.of(TakeoffField.AREA to 0.12, TakeoffField.HEIGHT to 3.0, TakeoffField.COUNT to 4.0)
        )
        val columnResult = TakeoffSheetCalculator.compute(TakeoffSheet.GROUND_COLUMNS, listOf(column))
        assertEquals(1.44, measured(columnResult, "c1").quantityM3, 1e-9)
    }

    @Test
    fun theSlabIsAreaTimesThicknessTimesNumber() {
        // The office's own slab row: 143.69 m2 at 0.24 m.
        val slab = row(
            "s1",
            TakeoffDims.of(TakeoffField.AREA to 143.69, TakeoffField.THICKNESS to 0.24, TakeoffField.COUNT to 1.0)
        )
        val result = TakeoffSheetCalculator.compute(TakeoffSheet.SLAB, listOf(slab))
        assertEquals(34.4856, measured(result, "s1").quantityM3, 1e-9)
    }

    @Test
    fun excavationIsLengthTimesDepthPerPositionAndNeverAsksForACount() {
        val pit = row("e1", TakeoffDims.of(TakeoffField.LENGTH to 5.0, TakeoffField.HEIGHT to 1.5))
        val result = TakeoffSheetCalculator.compute(TakeoffSheet.EXCAVATION, listOf(pit))
        assertEquals(7.5, measured(result, "e1").quantityM3, 1e-9)
        assertEquals("the count is not in the office's excavation formula", false, TakeoffConventions.of(TakeoffSheet.EXCAVATION).counts)
    }

    @Test
    fun eachSheetPutsItsFieldsInTheOfficeColumnThatHoldsThem() {
        // The office writes a section area into the طول cell and a slab thickness into the ارتفاع cell, and the
        // grid renders whatever the sheet says rather than a fixed trio.
        val necks = TakeoffConventions.of(TakeoffSheet.COLUMN_NECKS)
        assertEquals(TakeoffField.AREA, necks.fieldIn(TakeoffColumn.LENGTH))
        assertEquals(null, necks.fieldIn(TakeoffColumn.WIDTH))
        // عدد is its own column, so no sheet hides a number in a dimension cell.
        assertEquals(TakeoffField.COUNT, necks.fieldIn(TakeoffColumn.COUNT))
        TakeoffSheet.entries.forEach { sheet ->
            val convention = TakeoffConventions.of(sheet)
            if (convention.counts) {
                assertEquals(sheet.name, TakeoffField.COUNT, convention.fieldIn(TakeoffColumn.COUNT))
            } else {
                // The per-position sheets take no number at all: the office's count there is 1 and is not in the formula.
                assertNull(sheet.name, convention.fieldIn(TakeoffColumn.COUNT))
            }
            assertTrue(sheet.name, convention.dimensionFields.none { it.field == TakeoffField.COUNT })
        }

        val slab = TakeoffConventions.of(TakeoffSheet.SLAB)
        assertEquals(TakeoffField.AREA, slab.fieldIn(TakeoffColumn.LENGTH))
        assertEquals(TakeoffField.THICKNESS, slab.fieldIn(TakeoffColumn.HEIGHT))

        val walls = TakeoffConventions.of(TakeoffSheet.WALLS)
        assertEquals(TakeoffField.THICKNESS, walls.fieldIn(TakeoffColumn.WIDTH))
    }

    // ── Divergence 1: every deduction row counts ─────────────────────────────────────────────────────

    @Test
    fun everyDeductionRowIsSubtractedAndTheTotalIsItsOwnLine() {
        // The office subtracts one hard-wired cell per sheet, so a second deduction row is silently ignored.
        val slab = row(
            "s1",
            TakeoffDims.of(TakeoffField.AREA to 10.0, TakeoffField.THICKNESS to 0.24, TakeoffField.COUNT to 1.0)
        )
        val void1 = row(
            "v1",
            TakeoffDims.of(TakeoffField.AREA to 2.0, TakeoffField.THICKNESS to 0.24, TakeoffField.COUNT to 1.0),
            kind = TakeoffRowKind.DEDUCTION
        )
        val void2 = row(
            "v2",
            TakeoffDims.of(TakeoffField.AREA to 1.0, TakeoffField.THICKNESS to 0.24, TakeoffField.COUNT to 1.0),
            kind = TakeoffRowKind.DEDUCTION
        )
        val result = TakeoffSheetCalculator.compute(TakeoffSheet.SLAB, listOf(slab, void1, void2))
        assertEquals(2.4, result.additionM3, 1e-9)
        assertEquals("both voids are subtracted, not just the last one", 0.72, result.deductionM3, 1e-9)
        assertEquals(1.68, result.netM3!!, 1e-9)
        assertEquals(SheetState.OK, result.state)
    }

    @Test
    fun aSheetWhoseDeductionsExceedItsAdditionsSaysSoAndCarriesNoNet() {
        val addition = row(
            "s1",
            TakeoffDims.of(TakeoffField.AREA to 1.0, TakeoffField.THICKNESS to 0.2, TakeoffField.COUNT to 1.0)
        )
        val deduction = row(
            "v1",
            TakeoffDims.of(TakeoffField.AREA to 5.0, TakeoffField.THICKNESS to 0.2, TakeoffField.COUNT to 1.0),
            kind = TakeoffRowKind.DEDUCTION
        )
        val result = TakeoffSheetCalculator.compute(TakeoffSheet.SLAB, listOf(addition, deduction))
        assertEquals(SheetState.DEDUCTIONS_EXCEED_ADDITIONS, result.state)
        assertNull("no negative quantity of concrete", result.netM3)
        // Both amounts are still reported, so the page can show what went wrong rather than just refusing.
        assertEquals(0.2, result.additionM3, 1e-9)
        assertEquals(1.0, result.deductionM3, 1e-9)
    }

    // ── Divergence 2: a missing dimension refuses the row and names the field ───────────────────────

    @Test
    fun aTieBeamWithNoWidthIsRefusedAndTheWidthIsNamed() {
        // 31 of the office's 71 tie-beam rows look exactly like this, and the office measures them length x height.
        val beam = row(
            "i1",
            TakeoffDims.of(
                TakeoffField.LENGTH to 6.0,
                TakeoffField.HEIGHT to 0.6,
                TakeoffField.COUNT to 2.0
            )
        )
        val result = TakeoffSheetCalculator.compute(TakeoffSheet.TIE_BEAMS, listOf(beam))
        val quantity = result.rows.single().quantity
        assertTrue(quantity is RowQuantity.Refused)
        quantity as RowQuantity.Refused
        assertEquals(listOf(TakeoffField.WIDTH), quantity.missing)
        assertTrue("the reason names the field", quantity.reason.contains("Width"))
        assertEquals("a refused row adds nothing", 0.0, result.additionM3, 1e-9)
        assertEquals(1, result.refusedCount)
        assertEquals(SheetState.HAS_REFUSED_ROWS, result.state)
    }

    @Test
    fun aZeroOrNegativeDimensionIsRefusedRatherThanMeasured() {
        listOf(0.0, -0.5).forEach { bad ->
            val beam = row(
                "i1",
                TakeoffDims.of(
                    TakeoffField.LENGTH to 6.0,
                    TakeoffField.WIDTH to bad,
                    TakeoffField.HEIGHT to 0.6,
                    TakeoffField.COUNT to 2.0
                )
            )
            val quantity = TakeoffSheetCalculator.compute(TakeoffSheet.TIE_BEAMS, listOf(beam)).rows.single().quantity
            assertTrue("a width of $bad is not a width", quantity is RowQuantity.Refused)
            assertEquals(listOf(TakeoffField.WIDTH), (quantity as RowQuantity.Refused).missing)
        }
    }

    @Test
    fun aCountingSheetRefusesARowWithNoNumber() {
        val footing = row(
            "f1",
            TakeoffDims.of(TakeoffField.LENGTH to 1.2, TakeoffField.WIDTH to 0.8, TakeoffField.HEIGHT to 0.5)
        )
        val quantity = TakeoffSheetCalculator.compute(TakeoffSheet.REINFORCED_FOOTINGS, listOf(footing)).rows.single().quantity
        assertEquals(listOf(TakeoffField.COUNT), (quantity as RowQuantity.Refused).missing)
    }

    @Test
    fun everyMissingFieldIsNamedAtOnce() {
        val beam = row("i1", TakeoffDims.of(TakeoffField.LENGTH to 6.0))
        val quantity = TakeoffSheetCalculator.compute(TakeoffSheet.TIE_BEAMS, listOf(beam)).rows.single().quantity
        assertEquals(
            listOf(TakeoffField.WIDTH, TakeoffField.HEIGHT, TakeoffField.COUNT),
            (quantity as RowQuantity.Refused).missing
        )
    }

    // ── The tab strip ───────────────────────────────────────────────────────────────────────────────

    @Test
    fun theOfficesEightSheetsAreAlwaysShownAndTheAppsOwnOnlyWhenTheyCarryRows() {
        val only = mapOf(
            TakeoffSheet.SLAB to listOf(
                row("s1", TakeoffDims.of(TakeoffField.AREA to 10.0, TakeoffField.THICKNESS to 0.2, TakeoffField.COUNT to 1.0))
            ),
            TakeoffSheet.RAFT to listOf(
                row("r1", TakeoffDims.of(TakeoffField.AREA to 10.0, TakeoffField.THICKNESS to 0.6, TakeoffField.COUNT to 1.0))
            )
        )
        val tabs = TakeoffBook.tabs(only)
        // The office's eight, in its order, then the raft because it has a row - and nothing else.
        assertEquals(
            listOf(
                TakeoffSheet.EXCAVATION, TakeoffSheet.PLAIN_CONCRETE, TakeoffSheet.REINFORCED_FOOTINGS,
                TakeoffSheet.TIE_BEAMS, TakeoffSheet.COLUMN_NECKS, TakeoffSheet.GROUND_COLUMNS,
                TakeoffSheet.SLAB, TakeoffSheet.BEAMS, TakeoffSheet.RAFT
            ),
            tabs
        )
        assertTrue("flat slab has no rows, so it is not a tab", !tabs.contains(TakeoffSheet.FLAT_SLAB))
    }

    @Test
    fun aSheetWithNoRowsIsEmptyRatherThanZero() {
        val result = TakeoffSheetCalculator.compute(TakeoffSheet.BEAMS, emptyList())
        assertEquals(SheetState.EMPTY, result.state)
        assertTrue(result.isEmpty)
        assertEquals(0.0, result.additionM3, 1e-9)
    }

    @Test
    fun theBasisLinePrintsTheOfficeConventionWithItsOwnNumbers() {
        val column = row(
            "c1",
            TakeoffDims.of(TakeoffField.AREA to 0.12, TakeoffField.HEIGHT to 3.0, TakeoffField.COUNT to 4.0)
        )
        val result = TakeoffSheetCalculator.compute(TakeoffSheet.GROUND_COLUMNS, listOf(column))
        assertEquals("0.12 x 3 x 4 = 1.44 m3", measured(result, "c1").basis)

        val wall = row(
            "w1",
            TakeoffDims.of(
                TakeoffField.LENGTH to 12.5,
                TakeoffField.THICKNESS to 0.25,
                TakeoffField.HEIGHT to 3.0,
                TakeoffField.COUNT to 2.0
            )
        )
        val wallResult = TakeoffSheetCalculator.compute(TakeoffSheet.WALLS, listOf(wall))
        assertEquals("12.5 x 0.25 x 3 x 2 = 18.75 m3", measured(wallResult, "w1").basis)

        // The number as the page prints it: three places at most, no trailing zeros.
        assertEquals("1.5", TakeoffSheetCalculator.number(1.5))
        assertEquals("34.486", TakeoffSheetCalculator.number(34.4856))
        assertEquals("0", TakeoffSheetCalculator.number(0.0))
        assertEquals("0.617", TakeoffSheetCalculator.number(0.6165))
    }
}
