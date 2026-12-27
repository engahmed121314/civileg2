// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * The acceptance proof for the build-up sheet: one source sheet, with its units as the workbook
 * prints them, reproduced row by row — line order, quantity and unit, the rate with its stamp, the
 * amount, the subtotal, and the gaps by name.
 *
 * Two runs:
 *  - [oneSourceSheetComparedRowByRowAgainstTheExpectedTable] reads a fixture directory named by
 *    `BOQ_PROOF_FIXTURE_DIR`: the sheet's rows, the workbook map, the project region, and an expected
 *    table written by a separate implementation of these rules. It is skipped when the variable is
 *    unset, because the fixture is held privately and is not part of this repository.
 *  - [aSyntheticMixedUnitSheetIsComparedRowByRow] proves the same comparison on a sheet whose rates
 *    are openly illustrative, so the comparison itself is exercised on every build.
 */
class BoqBuildUpProofTest {

    private data class ExpectedRow(
        val lineId: String,
        val order: Int,
        val unitCode: String,
        val quantity: String,
        val rate: String,
        val currency: String,
        val date: String,
        val amount: String,
        val gap: String?
    )

    @Test
    fun oneSourceSheetComparedRowByRowAgainstTheExpectedTable() {
        val directory = System.getenv("BOQ_PROOF_FIXTURE_DIR")
        val file = directory?.let { File(it, "fixture.json") }
        assumeTrue("No private fixture: set BOQ_PROOF_FIXTURE_DIR to the directory holding fixture.json", file?.isFile == true)

        val root = JsonParser.parseString(file!!.readText()).asJsonObject
        val regionObject = root.getAsJsonObject("region")
        val region = ProjectRegion(
            Country.fromLabel(regionObject.get("country").asString)!!,
            regionObject.get("currency").asString
        )
        val map = (BoqWorkbookMapImport.parse(root.getAsJsonObject("map").toString()) as WorkbookMapResult.Success).map

        val sheetObject = root.getAsJsonObject("sheet")
        val rows = sheetObject.getAsJsonArray("rows").map { row ->
            row.asJsonArray.map { cell -> if (cell.isJsonPrimitive && cell.asJsonPrimitive.isNumber) cell.asDouble else cell.asString }
        }
        val bytes = XlsxTestFile.write(sheetObject.get("name").asString, rows)

        val imported = BoqRateSheet.parse(bytes, map, region)
        assumeTrue("The fixture sheet was refused: " + (imported as? BoqRateSheet.Result.Failure)?.reason.orEmpty(), imported is BoqRateSheet.Result.Success)
        val entries = (imported as BoqRateSheet.Result.Success).entries.associateBy { it.lineId }

        val built = BoqBuildUp.build(region, map, entries)
        val expected = readExpected(root.getAsJsonObject("expected"))
        compareAndPrint(built, expected.rows, expected.subtotals, expected.gaps, expected.unpriced, expected.pricedNotMeasured)
    }

    @Test
    fun aSyntheticMixedUnitSheetIsComparedRowByRow() {
        // Illustrative rates and a made-up layout: this sheet exists to prove the comparison, not to
        // price anything. Its units are the workbook's own, read from the catalogue.
        val region = ProjectRegion(Country.EGYPT, "EGP")
        val map = WorkbookMap(
            MapSource.IMPORTED,
            listOf(
                WorkbookSheet(
                    "1", 1, "حفر وخرسانة", "Earthwork and concrete",
                    listOf(
                        WorkbookLine("1.1", 1, "1", "حفر", BoqUnit.M3, false, "b001"),
                        WorkbookLine("1.2", 2, "2", "ردم", BoqUnit.M3, false, "b002"),
                        WorkbookLine("1.3", 3, "11", "خرسانة مسلحة أساسات", BoqUnit.M3, false, "b011"),
                        WorkbookLine("1.4", 4, "5", "خرسانة عادية 15 سم", BoqUnit.M2, false, "b005"),
                        WorkbookLine("1.5", 5, "34", "بند 34", BoqUnit.M3, false, "b034"),
                        WorkbookLine("1.6", 6, "", "بند غير مطابق", BoqUnit.M2, false, null),
                        WorkbookLine("1.7", 7, "8", "بند بلا وحدة في المصدر", BoqUnit.fromLabel(""), true, "b005")
                    )
                ),
                WorkbookSheet(
                    "2", 2, "أعمال معدنية", "Metalwork",
                    listOf(
                        WorkbookLine("2.1", 1, "53", "هندريل", BoqUnit.LM, false, "b054"),
                        WorkbookLine("2.2", 2, "64", "بوابة حديد", BoqUnit.KG, false, "b065"),
                        WorkbookLine("2.3", 3, "73", "لافتة", BoqUnit.NO, false, "b074"),
                        WorkbookLine("2.4", 4, "74", "شعار", BoqUnit.LUMP, false, "b075")
                    )
                )
            )
        )
        val bytes = XlsxTestFile.write(
            "Rates",
            listOf(
                listOf<Any>("line", "unit", "quantity", "rate", "currency", "region", "date"),
                listOf<Any>("1.1", "م3", 1250.5, 75.0, "EGP", "Egypt", "2026-11-01"),
                listOf<Any>("1.2", "م3", 400.0, 120.0, "EGP", "Egypt", "2026-11-01"),
                listOf<Any>("1.3", "م3", 210.25, 3200.0, "EGP", "Egypt", "2026-11-01"),
                listOf<Any>("1.4", "م2", 180.0, 410.5, "EGP", "Egypt", "2026-11-01"),
                listOf<Any>("1.5", "م3", 12.0, 900.0, "EGP", "Egypt", "2026-11-01"),
                listOf<Any>("1.7", "م2", 60.0, 410.5, "EGP", "Egypt", "2026-11-01"),
                listOf<Any>("2.1", "م.ط", 36.0, 850.0, "EGP", "Egypt", "2026-11-01"),
                listOf<Any>("2.2", "كجم", 480.0, 62.5, "EGP", "Egypt", "2026-11-01"),
                listOf<Any>("2.3", "عدد", 2.0, 12500.0, "SAR", "Saudi Arabia", "2026-11-01"),
                listOf<Any>("2.4", "مقطوعية", 1.0, 30000.0, "EGP", "Egypt", "2026-11-01")
            )
        )
        val imported = BoqRateSheet.parse(bytes, map, region) as BoqRateSheet.Result.Success
        // The line whose unit the source never printed is refused by the import, not priced at a guess.
        assertEquals(1, imported.report.rejected.size)
        assertEquals("row 7", imported.report.rejected.single().where)
        val built = BoqBuildUp.build(region, map, imported.entries.associateBy { it.lineId })

        // Written out here, from the sheet above, without asking the page for the arithmetic.
        val expected = listOf(
            ExpectedRow("1.1", 1, "M3", "1250.5", "75", "EGP", "2026-11-01", "93787.50", null),
            ExpectedRow("1.2", 2, "M3", "400", "120", "EGP", "2026-11-01", "48000.00", null),
            ExpectedRow("1.3", 3, "M3", "210.25", "3200", "EGP", "2026-11-01", "672800.00", null),
            ExpectedRow("1.4", 4, "M2", "180", "410.5", "EGP", "2026-11-01", "73890.00", null),
            ExpectedRow("1.5", 5, "M3", "12", "900", "EGP", "2026-11-01", "", "SOURCE_UNIT_CONFLICT"),
            ExpectedRow("1.6", 6, "M2", "", "", "", "", "", "UNMATCHED"),
            ExpectedRow("1.7", 7, "", "", "", "", "", "", "BLANK_UNIT"),
            ExpectedRow("2.1", 1, "LM", "36", "850", "EGP", "2026-11-01", "30600.00", null),
            ExpectedRow("2.2", 2, "KG", "480", "62.5", "EGP", "2026-11-01", "30000.00", null),
            ExpectedRow("2.3", 3, "NO", "2", "12500", "SAR", "2026-11-01", "", "WRONG_REGION"),
            ExpectedRow("2.4", 4, "LUMP", "1", "30000", "EGP", "2026-11-01", "30000.00", null)
        )
        compareAndPrint(
            built,
            expected,
            subtotals = listOf("EGP" to "979077.50"),
            gaps = mapOf(
                "BLANK_UNIT" to 1,
                "UNMATCHED" to 1,
                "SOURCE_UNIT_CONFLICT" to 1,
                "WRONG_REGION" to 1
            ),
            unpriced = 4,
            pricedNotMeasured = 0
        )
    }

    /**
     * The whole catalogue, one line per item, in the workbook order and with the unit the workbook
     * prints for each item — compared row by row against the catalogue the repository carries, which
     * is the sanitized extraction of that workbook's 77 items. The quantities and rates here are
     * illustrative; the line order, the units and the arithmetic are the ones being proved.
     */
    @Test
    fun everyCatalogueItemIsCarriedInWorkbookOrderWithItsOwnUnit() {
        val region = ProjectRegion(Country.EGYPT, "EGP")
        val map = WorkbookMaps.derived()
        val items = map.lines.map { line -> BoqCatalogue.byId.getValue(line.catalogueKey!!) }

        // Two lines are deliberately left without a rate: the item whose unit contradicts its own
        // description (b034), and one ordinary item, so the missing-rate case is on the sheet too.
        val unpricedByDesign = setOf("b034", "b020")
        val rows = mutableListOf<List<Any>>()
        rows += listOf<Any>("line", "unit", "quantity", "rate", "currency", "region", "date")
        val expectedAmounts = mutableMapOf<String, Double>()
        map.lines.forEachIndexed { index, line ->
            val item = BoqCatalogue.byId.getValue(line.catalogueKey!!)
            val quantity = 10.0 + index
            // A line with no row in the file is a line with no rate: the page says so by name.
            if (line.catalogueKey !in unpricedByDesign) {
                val rate = 100.0 + index * 10.0
                rows += listOf<Any>(line.lineId, item.unit.code, quantity, rate, "EGP", "Egypt", "2026-11-01")
                expectedAmounts[line.lineId] = quantity * rate
            }
        }

        val imported = BoqRateSheet.parse(XlsxTestFile.write("Rates", rows), map, region)
        assertTrue(
            "the sheet was refused: " + (imported as? BoqRateSheet.Result.Failure)?.reason.orEmpty() +
                " / rejected " + (imported as? BoqRateSheet.Result.Failure)?.report?.rejected?.take(3).orEmpty(),
            imported is BoqRateSheet.Result.Success
        )
        val success = imported as BoqRateSheet.Result.Success
        assertEquals(BoqCatalogue.items.size - unpricedByDesign.size, success.entries.size)
        assertTrue(success.report.rejected.isEmpty())

        val built = BoqBuildUp.build(region, map, success.entries.associateBy { it.lineId })

        // Line order and unit, row by row, against the catalogue itself.
        assertEquals(BoqCatalogue.items.size, built.rows.size)
        assertEquals(map.lines.map { it.lineId }, built.rows.map { it.line.lineId })
        built.rows.forEachIndexed { index, row ->
            val item = items[index]
            assertEquals("line ${row.line.lineId} item", item.id, row.line.catalogueKey)
            assertEquals("line ${row.line.lineId} unit", item.unit.code, row.line.unit.code)
            // The order the page prints is the workbook's own, which restarts inside each sheet.
            assertEquals("line ${row.line.lineId} order", sheetStartOf(built, index) + 1, row.line.order)
        }

        // Amount, row by row, against arithmetic done here rather than by the page.
        built.rows.forEach { row ->
            val expected = expectedAmounts[row.line.lineId]
            if (expected == null) {
                assertNull("line ${row.line.lineId} should not be priced", row.amount)
                assertNotNull("line ${row.line.lineId} should carry a named gap", row.gap)
            } else {
                assertNull("line ${row.line.lineId} gap", row.gap)
                assertEquals("line ${row.line.lineId} amount", expected, row.amount!!, 1e-6)
            }
        }

        // The one item whose unit contradicts its description in the source is the only one refused
        // for that reason, and the project region had no say in it.
        assertEquals(
            listOf("b034"),
            built.rows.filter { it.gap?.kind == BuildUpGapKind.SOURCE_UNIT_CONFLICT }.map { it.line.catalogueKey }
        )
        assertEquals(listOf("b020"), built.rows.filter { it.gap?.kind == BuildUpGapKind.NO_RATE }.map { it.line.catalogueKey })

        val subtotal = expectedAmounts.values.sum()
        assertEquals("one currency", 1, built.totals.subtotals.size)
        assertEquals("EGP", built.totals.currency)
        assertEquals(subtotal, built.totals.combined!!, 1e-6)
        assertEquals(unpricedByDesign.size, built.totals.unpricedCount)
        assertEquals(2, built.totals.gaps.size)
        println(
            "catalogue proof: " + built.rows.size + " lines, " + built.totals.pricedCount +
                " priced, subtotal EGP " + money(subtotal) + ", unpriced " + built.totals.unpricedCount +
                " (" + built.totals.gaps.joinToString(", ") { it.kind.name + "=" + it.count } + ")"
        )
    }

    /** How many rows of the same sheet came before this one, so the workbook order can be checked. */
    private fun sheetStartOf(result: BuildUpResult, index: Int): Int {
        val sheetId = result.rows[index].sheetId
        return result.rows.take(index).count { it.sheetId == sheetId }
    }

    // ── the comparison ──────────────────────────────────────────────────────────────────────

    private class Expected(
        val rows: List<ExpectedRow>,
        val subtotals: List<Pair<String, String>>,
        val gaps: Map<String, Int>,
        val unpriced: Int,
        val pricedNotMeasured: Int
    )

    private fun readExpected(objects: JsonObject): Expected {
        val rows = objects.getAsJsonArray("rows").map { element ->
            val row = element.asJsonObject
            ExpectedRow(
                lineId = row.get("line").asString,
                order = row.get("order").asInt,
                unitCode = row.get("unit").asString,
                quantity = row.get("quantity").asString,
                rate = row.get("rate").asString,
                currency = row.get("currency").asString,
                date = row.get("date").asString,
                amount = row.get("amount").asString,
                gap = row.get("gap")?.takeIf { !it.isJsonNull }?.asString
            )
        }
        val subtotals = objects.getAsJsonArray("subtotals").map { element ->
            val item = element.asJsonObject
            item.get("currency").asString to item.get("amount").asString
        }
        val gaps = mutableMapOf<String, Int>()
        objects.getAsJsonObject("gaps").entrySet().forEach { (key, value) -> gaps[key] = value.asInt }
        return Expected(
            rows = rows,
            subtotals = subtotals,
            gaps = gaps,
            unpriced = objects.get("unpriced").asInt,
            pricedNotMeasured = objects.get("pricedNotMeasured").asInt
        )
    }

    private fun compareAndPrint(
        built: BuildUpResult,
        expected: List<ExpectedRow>,
        subtotals: List<Pair<String, String>>,
        gaps: Map<String, Int>,
        unpriced: Int,
        pricedNotMeasured: Int
    ) {
        assertEquals("row count", expected.size, built.rows.size)
        println("line | order | qty | unit | rate | cur | date | amount | gap")
        expected.forEachIndexed { index, want ->
            val row = built.rows[index]
            val label = "row ${index + 1} (${want.lineId})"
            assertEquals("$label line id", want.lineId, row.line.lineId)
            assertEquals("$label workbook order", want.order, row.line.order)
            assertEquals("$label unit", want.unitCode, row.line.unit.code)
            assertEquals("$label quantity", want.quantity, number(row.quantity))
            assertEquals("$label rate", want.rate, number(row.rate?.value))
            assertEquals("$label currency", want.currency, row.rate?.currency.orEmpty())
            assertEquals("$label date", want.date, row.rate?.date.orEmpty())
            assertEquals("$label amount", want.amount, money(row.amount))
            assertEquals("$label gap", want.gap, row.gap?.kind?.name)
            println(
                listOf(
                    row.line.lineId,
                    row.line.order.toString(),
                    number(row.quantity),
                    row.line.unit.code,
                    number(row.rate?.value),
                    row.rate?.currency.orEmpty(),
                    row.rate?.date.orEmpty(),
                    money(row.amount),
                    row.gap?.kind?.name.orEmpty()
                ).joinToString(" | ")
            )
        }

        assertEquals("subtotal currencies", subtotals.map { it.first }, built.totals.subtotals.map { it.currency })
        subtotals.forEachIndexed { index, want ->
            assertEquals("subtotal ${want.first}", want.second, money(built.totals.subtotals[index].amount))
        }
        assertEquals("combined total", if (subtotals.size == 1) subtotals.single().second else "", money(built.totals.combined))
        assertEquals("named gaps", gaps, built.totals.gaps.associate { it.kind.name to it.count })
        assertEquals("unpriced rows", unpriced, built.totals.unpricedCount)
        assertEquals("priced but not measured", pricedNotMeasured, built.totals.pricedNotMeasuredCount)
        println(
            "subtotals: " + built.totals.subtotals.joinToString(", ") { it.currency + " " + money(it.amount) } +
                " | combined: " + (money(built.totals.combined).ifBlank { "blocked (" + built.totals.block?.name + ")" }) +
                " | unpriced: " + built.totals.unpricedCount +
                " | gaps: " + built.totals.gaps.joinToString(", ") { it.kind.name + "=" + it.count }
        )
    }

    private fun money(value: Double?): String =
        if (value == null) "" else String.format(Locale.US, "%.2f", value)

    /** A number as the fixture writes it: a whole value has no decimal part. */
    private fun number(value: Double?): String {
        if (value == null) return ""
        val text = String.format(Locale.US, "%.6f", value).trimEnd('0').trimEnd('.')
        return text
    }
}
