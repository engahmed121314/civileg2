// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rate file: an .xlsx the user already has, read column by column, with every row either taken
 * whole or refused with its reason. A row is never half-read into a rate.
 */
class BoqRateSheetTest {

    private val region = ProjectRegion(Country.EGYPT, "EGP")

    private fun line(lineId: String, item: String?, unit: BoqUnit, order: Int = 1) = WorkbookLine(
        lineId = lineId,
        order = order,
        sourceNo = order.toString(),
        description = "line $lineId",
        unit = unit,
        unitIsBlank = unit.code.isEmpty(),
        catalogueKey = item
    )

    private val map = WorkbookMap(
        MapSource.IMPORTED,
        listOf(
            WorkbookSheet(
                "1", 1, "خرسانات", "Concrete",
                listOf(
                    line("1.1", "b002", BoqUnit.M3, 1),
                    line("1.2", "b011", BoqUnit.M3, 2),
                    line("1.3", "b033", BoqUnit.M2, 3),
                    line("1.4", null, BoqUnit.KG, 4),
                    line("1.5", "b034", BoqUnit.M3, 5),
                    line("1.6", "b005", BoqUnit.M2, 6)
                )
            )
        )
    )

    private val header = listOf<Any>(
        "line", "description", "unit", "quantity", "rate", "currency", "region", "date"
    )

    private fun sheet(vararg rows: List<Any>) =
        XlsxTestFile.write("Rates", listOf(header) + rows.toList())

    @Test
    fun aMixedUnitSheetIsReadWithEveryRateStamped() {
        val bytes = sheet(
            listOf<Any>("1.1", "ردم", "م3", 120.5, 240.55, "EGP", "مصر", "2026-11-01"),
            listOf<Any>("1.3", "محارة", "م2", 40, 350, "EGP", "Egypt", "2026-11-01"),
            listOf<Any>("1.4", "حديد", "كجم", 800, 38.5, "EGP", "EGYPT", "2026-11-01")
        )
        val result = BoqRateSheet.parse(bytes, map, region)
        assertTrue(result is BoqRateSheet.Result.Success)
        val success = result as BoqRateSheet.Result.Success
        assertEquals(3, success.entries.size)
        assertEquals(3, success.report.accepted)
        assertEquals(3, success.report.read)
        assertTrue(success.report.rejected.isEmpty())

        val first = success.entries.first { it.lineId == "1.1" }
        assertEquals(120.5, first.quantity!!, 1e-9)
        assertEquals(240.55, first.rate!!.value, 1e-9)
        assertEquals("EGP", first.rate!!.currency)
        assertEquals(Country.EGYPT, first.rate!!.region)
        assertEquals("2026-11-01", first.rate!!.date)
        assertEquals(RateOrigin.IMPORTED, first.rate!!.origin)
        assertEquals("Rates!2", first.rate!!.source)
        assertEquals(BoqUnit.M3, first.rateUnit)
    }

    @Test
    fun aRowWithoutADateIsRefusedAndTheRestAreKept() {
        val bytes = sheet(
            listOf<Any>("1.1", "ردم", "م3", 120.5, 240.55, "EGP", "Egypt", "2026-11-01"),
            listOf<Any>("1.2", "خرسانة", "م3", 30, 1800, "EGP", "Egypt", "")
        )
        val success = BoqRateSheet.parse(bytes, map, region) as BoqRateSheet.Result.Success
        assertEquals(1, success.entries.size)
        assertEquals(1, success.report.rejected.size)
        assertTrue(success.report.rejected.single().reason.contains("no date"))
        assertEquals("row 3", success.report.rejected.single().where)
    }

    @Test
    fun aMissingRequiredColumnIsNamed() {
        val bytes = XlsxTestFile.write(
            "Rates",
            listOf(
                listOf<Any>("line", "rate", "currency", "region"),
                listOf<Any>("1.1", 240.55, "EGP", "Egypt")
            )
        )
        val result = BoqRateSheet.parse(bytes, map, region)
        assertTrue(result is BoqRateSheet.Result.Failure)
        val failure = result as BoqRateSheet.Result.Failure
        assertTrue(failure.reason.contains("date"))
    }

    @Test
    fun aRateInAnotherUnitThanTheLineIsRefused() {
        val bytes = sheet(listOf<Any>("1.1", "ردم", "م2", 10, 240.55, "EGP", "Egypt", "2026-11-01"))
        val failure = BoqRateSheet.parse(bytes, map, region) as BoqRateSheet.Result.Failure
        assertTrue(failure.report.rejected.single().reason.contains("is not line 1.1's unit"))
    }

    @Test
    fun aLineThatIsNotInTheProjectStructureIsRefused() {
        val bytes = sheet(listOf<Any>("9.9", "غير موجود", "م3", 10, 240.55, "EGP", "Egypt", "2026-11-01"))
        val failure = BoqRateSheet.parse(bytes, map, region) as BoqRateSheet.Result.Failure
        assertTrue(failure.report.rejected.single().reason.contains("no workbook line"))
    }

    @Test
    fun anItemKeyThatTwoLinesCarryCannotChooseALine() {
        val twice = WorkbookMap(
            MapSource.IMPORTED,
            listOf(
                WorkbookSheet(
                    "1", 1, "خرسانات", "Concrete",
                    listOf(line("1.1", "b011", BoqUnit.M3, 1), line("1.2", "b011", BoqUnit.M3, 2))
                )
            )
        )
        val bytes = XlsxTestFile.write(
            "Rates",
            listOf(
                listOf<Any>("item", "rate", "currency", "region", "date"),
                listOf<Any>("b011", 1800, "EGP", "Egypt", "2026-11-01")
            )
        )
        val failure = BoqRateSheet.parse(bytes, twice, region) as BoqRateSheet.Result.Failure
        assertTrue(failure.report.rejected.single().reason.contains("carried by 2 workbook lines"))
    }

    @Test
    fun anItemKeyThatOneLineCarriesIsResolved() {
        val bytes = XlsxTestFile.write(
            "Rates",
            listOf(
                listOf<Any>("item", "rate", "currency", "region", "date"),
                listOf<Any>("b002", 240.55, "EGP", "Egypt", "2026-11-01")
            )
        )
        val success = BoqRateSheet.parse(bytes, map, region) as BoqRateSheet.Result.Success
        assertEquals("1.1", success.entries.single().lineId)
    }

    @Test
    fun aSpreadsheetDateCellIsReadAsItsDate() {
        // 46327 is 2026-11-01 in the day count an .xlsx date cell holds.
        val bytes = sheet(listOf<Any>("1.1", "ردم", "م3", 120.5, 240.55, "EGP", "Egypt", 46327))
        val success = BoqRateSheet.parse(bytes, map, region) as BoqRateSheet.Result.Success
        assertEquals("2026-11-01", success.entries.single().rate!!.date)
    }

    @Test
    fun aSecondRowForTheSameLineIsRefused() {
        val bytes = sheet(
            listOf<Any>("1.1", "ردم", "م3", 10, 240.55, "EGP", "Egypt", "2026-11-01"),
            listOf<Any>("1.1", "ردم", "م3", 10, 250.0, "EGP", "Egypt", "2026-11-01")
        )
        val success = BoqRateSheet.parse(bytes, map, region) as BoqRateSheet.Result.Success
        assertEquals(1, success.entries.size)
        assertTrue(success.report.rejected.single().reason.contains("already priced by row 2"))
    }

    @Test
    fun aRowPricedInAnotherRegionIsReadAndWarnedAboutAndNotPricedByTheBuildUp() {
        val bytes = sheet(
            listOf<Any>("1.1", "ردم", "م3", 10, 240.55, "EGP", "Egypt", "2026-11-01"),
            listOf<Any>("1.2", "خرسانة", "م3", 30, 700, "SAR", "Saudi Arabia", "2026-11-01")
        )
        val success = BoqRateSheet.parse(bytes, map, region) as BoqRateSheet.Result.Success
        assertEquals(2, success.entries.size)
        assertTrue(success.report.warnings.any { it.contains("another region") })

        val built = BoqBuildUp.build(region, map, success.entries.associateBy { it.lineId })
        assertEquals(BuildUpGapKind.WRONG_REGION, built.rows.first { it.line.lineId == "1.2" }.gap!!.kind)
        assertNull(built.rows.first { it.line.lineId == "1.2" }.amount)
    }

    @Test
    fun theItemWhoseUnitContradictsItsDescriptionIsReadAndStillNotPriced() {
        val bytes = sheet(listOf<Any>("1.5", "بند 34", "م3", 12, 900, "EGP", "Egypt", "2026-11-01"))
        val success = BoqRateSheet.parse(bytes, map, region) as BoqRateSheet.Result.Success
        val built = BoqBuildUp.build(region, map, success.entries.associateBy { it.lineId })
        val row = built.rows.first { it.line.lineId == "1.5" }
        assertEquals(BuildUpGapKind.SOURCE_UNIT_CONFLICT, row.gap!!.kind)
        assertNull(row.amount)
    }

    @Test
    fun arabicIndicDigitsAndGroupedNumbersAreReadAsNumbers() {
        assertEquals(1234.5, BoqRateSheet.number("١٬٢٣٤.٥")!!, 1e-9)
        assertEquals(1234.5, BoqRateSheet.number("1,234.50")!!, 1e-9)
        assertNull(BoqRateSheet.number("abc"))
        assertNull(BoqRateSheet.number(""))
    }

    @Test
    fun theSheetCanBeNamedWhenTheFileHoldsMoreThanOne() {
        val bytes = sheet(listOf<Any>("1.1", "ردم", "م3", 10, 240.55, "EGP", "Egypt", "2026-11-01"))
        val byWrongName = BoqRateSheet.parse(bytes, map, region, "NotThere")
        assertTrue(byWrongName is BoqRateSheet.Result.Failure)
        val byName = BoqRateSheet.parse(bytes, map, region, "rates")
        assertTrue(byName is BoqRateSheet.Result.Success)
    }

    @Test
    fun aFileThatIsNotAPackageIsRefused() {
        val result = BoqRateSheet.parse("not a zip".toByteArray(), map, region)
        assertTrue(result is BoqRateSheet.Result.Failure)
    }
}
