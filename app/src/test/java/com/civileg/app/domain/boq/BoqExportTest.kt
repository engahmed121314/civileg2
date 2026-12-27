// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoqExportTest {

    private val egypt = Country.EGYPT

    private fun table(vararg rows: PriceRow) =
        PriceTable(
            name = "t",
            basis = "نوفمبر 2026",
            currencies = mapOf(Country.EGYPT to "EGP"),
            rows = rows.toList()
        )

    private fun item(id: String, no: String, description: String, unit: BoqUnit = BoqUnit.M3) =
        CatalogueItem(
            id = id, sourceNo = no, section = TradeSection.EARTHWORK,
            unit = unit, descriptionAr = description
        )

    private fun csvOf(vararg inputs: BoqLineInput, description: String = "بالمتر المكعب ردم"): Pair<String, List<String>> {
        val item = item("b002", "2", description)
        val result = BoqWorkspace.build(
            country = egypt,
            table = table(PriceRow(egypt, 483, "توريد رمال", BoqUnit.M3, 240.55, "2026-11-01")),
            recipes = RecipeSet(
                "نوفمبر 2026",
                listOf(Recipe("b002", egypt, RecipeKind.DIRECT, listOf(RecipeComponent(483, BoqUnit.M3))))
            ),
            inputs = inputs.toList(),
            items = listOf(item)
        )
        val csv = BoqExport.toCsv(result, projectName = "تجربة", currency = "EGP", arabic = false)
        return csv to csv.removePrefix("\uFEFF").trimEnd().split("\r\n")
    }

    @Test
    fun theFileOpensInExcelWithArabicInTheRightEncoding() {
        val (csv, lines) = csvOf(BoqLineInput("b002", quantity = 10.0, choice = PriceChoice.FromRecipe))
        assertTrue(csv.startsWith("\uFEFF"))
        assertTrue(csv.contains("\r\n"))
        assertEquals(3, lines.size) // header, the item, the totals
    }

    @Test
    fun theDescriptionColumnKeepsTheHeadingTheClientAskedFor() {
        assertEquals("Item description (source language)", BoqExport.header(arabic = false)[1])
        assertEquals("Item description (source language)", BoqExport.header(arabic = true)[1])
        assertEquals(8, BoqExport.header(arabic = false).size)
        assertEquals(BoqExport.header(arabic = false).size, BoqExport.header(arabic = true).size)
    }

    @Test
    fun aPricedMeasuredRowWritesItsRateAndAmount() {
        val (_, lines) = csvOf(BoqLineInput("b002", quantity = 12.5, choice = PriceChoice.FromRecipe))
        val row = lines[1]
        assertTrue(row.contains("240.55"))
        assertTrue(row.contains("3006.88"))
        assertTrue(row.contains("Price row"))
    }

    @Test
    fun anUnpricedRowLeavesTheRateAndAmountEmptyAndSaysWhy() {
        val (_, lines) = csvOf(BoqLineInput("b002", quantity = 12.5))
        val cells = lines[1].split(",")
        assertEquals("", cells[4]) // unit rate
        assertEquals("", cells[5]) // amount
        assertEquals("No price", cells[6])
        assertFalse(lines[1].contains("0.00"))
    }

    @Test
    fun anUnmeasuredRowLeavesTheQuantityEmptyAndIsNotCounted() {
        val (_, lines) = csvOf(BoqLineInput("b002", choice = PriceChoice.FromRecipe))
        val cells = lines[1].split(",")
        assertEquals("", cells[3])
        assertEquals("", cells[5])
        assertEquals("", lines[2].split(",")[5]) // subtotal is empty-free: it is a real 0.00 only when priced
    }

    @Test
    fun aDescriptionWithACommaAndAQuoteIsEscapedSoTheColumnsDoNotShift() {
        val (_, lines) = csvOf(
            BoqLineInput("b002", quantity = 1.0, choice = PriceChoice.FromRecipe),
            description = "ردم برمال نظيفة, سماكة \"15\" سم"
        )
        val row = lines[1]
        assertTrue(row.contains("\"ردم برمال نظيفة, سماكة \"\"15\"\" سم\""))
        // Eight columns still, after the quoting.
        assertEquals(8, countCells(row))
    }

    @Test
    fun theTotalsRowCarriesTheCurrencyAndSaysWhetherItIsComplete() {
        val (_, lines) = csvOf(BoqLineInput("b002", quantity = 10.0, choice = PriceChoice.FromRecipe))
        val totals = lines[2].split(",")
        assertEquals("Subtotal", totals[0])
        assertEquals("EGP", totals[2])
        assertEquals("2405.50", totals[5])
        // The only item in this estimate is measured and priced, so the total is complete.
        assertEquals("Complete", totals[6])
    }

    @Test
    fun anEstimateWithAnUnpricedItemSaysTheTotalIsIncomplete() {
        val priced = item("b002", "2", "بالمتر المكعب ردم")
        val unpriced = item("b003", "3", "بالمتر المكعب توريد سن")
        val result = BoqWorkspace.build(
            country = egypt,
            table = table(PriceRow(egypt, 483, "توريد رمال", BoqUnit.M3, 240.55, "2026-11-01")),
            recipes = RecipeSet(
                "نوفمبر 2026",
                listOf(Recipe("b002", egypt, RecipeKind.DIRECT, listOf(RecipeComponent(483, BoqUnit.M3))))
            ),
            inputs = listOf(BoqLineInput("b002", quantity = 10.0, choice = PriceChoice.FromRecipe)),
            items = listOf(priced, unpriced)
        )
        val totals = BoqExport.toCsv(result, "تجربة", "EGP", arabic = false)
            .removePrefix("\uFEFF").trimEnd().split("\r\n").last().split(",")
        assertEquals("2405.50", totals[5])
        assertEquals("Incomplete: 1 items", totals[6])
    }

    /** Counts CSV cells the way a reader does, respecting quoted fields. */
    private fun countCells(line: String): Int {
        var cells = 1
        var quoted = false
        for (ch in line) {
            when {
                ch == '"' -> quoted = !quoted
                ch == ',' && !quoted -> cells++
            }
        }
        return cells
    }
}
