// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoqImportTest {

    private val priceFile = """
    {
      "kind": "price-table",
      "name": "price-table-2026-11",
      "basis": "نوفمبر 2026",
      "currencies": { "مصر": "EGP", "السعودية": "SAR", "الإمارات": "AED" },
      "rows": [
        { "country": "مصر", "no": 483, "date": "2026-11-01", "section": "حفر وردم", "kind": "مصنعية",
          "description": "توريد رمال نظيفة", "unit": "م3", "price": 240.55 },
        { "country": "مصر", "no": 477, "date": "2026-11-01", "section": "حفر وردم", "kind": "مصنعية",
          "description": "ردم وإحلال على طبقات 25 سم", "unit": "م3", "price": 79.48 },
        { "country": "السعودية", "no": 103, "date": "2026-11-01", "section": "حفر وردم", "kind": "مصنعية",
          "description": "توريد رمال نظيفة", "unit": "م3", "price": 30.23 }
      ]
    }
    """.trimIndent()

    private val recipeFile = """
    {
      "kind": "boq-recipe",
      "basis": "نوفمبر 2026",
      "items": [
        { "item": "b002", "country": "مصر", "kind": "COMPOSITE", "note": "توريد رمال + ردم",
          "components": [ { "no": 483, "date": "2026-11-01", "unit": "م3" }, { "no": 477, "date": "2026-11-01", "unit": "م3" } ] },
        { "item": "b001", "country": "مصر", "kind": "DIRECT",
          "components": [ { "no": 473, "date": "2026-11-01", "unit": "م3" } ] },
        { "item": "b004", "country": "الإمارات", "kind": "NONE" }
      ]
    }
    """.trimIndent()

    private fun priceSuccess(json: String = priceFile): PriceImportResult.Success =
        BoqImport.parsePriceTable(json, "fallback") as PriceImportResult.Success

    private fun recipeSuccess(json: String = recipeFile): RecipeImportResult.Success =
        BoqImport.parseRecipes(json) as RecipeImportResult.Success

    // ── price file ────────────────────────────────────────────────────────────────────────────

    @Test
    fun aGoodPriceFileIsReadWhole() {
        val out = priceSuccess()
        assertEquals("price-table-2026-11", out.table.name)
        assertEquals("نوفمبر 2026", out.table.basis)
        assertEquals(3, out.table.rows.size)
        assertEquals(3, out.report.accepted)
        assertTrue(out.report.clean)
        assertEquals("EGP", out.table.currencies[Country.EGYPT])
        assertEquals(240.55, out.table.row(Country.EGYPT, 483)!!.price, 1e-9)
    }

    @Test
    fun aRowWithADashIsRefusedWithItsPositionAndNeverBecomesAZero() {
        val json = """
        { "kind": "price-table", "name": "t", "basis": "نوفمبر 2026",
          "currencies": { "مصر": "EGP", "السعودية": "SAR", "الإمارات": "AED" },
          "rows": [
            { "country": "مصر", "no": 1, "date": "2026-11-01", "description": "حديد", "unit": "طن", "price": 39507 },
            { "country": "الإمارات", "no": 10, "date": "2026-11-01", "description": "الرمل", "unit": "م3", "price": "-" }
          ] }
        """.trimIndent()
        val out = priceSuccess(json)
        assertEquals(1, out.table.rows.size)
        assertEquals(2, out.report.read)
        assertEquals(1, out.report.accepted)
        assertEquals(1, out.report.rejected.size)
        assertEquals("row 2", out.report.rejected.single().where)
        assertEquals("no price", out.report.rejected.single().reason)
        assertEquals(null, out.table.row(Country.UAE, 10))
    }

    @Test
    fun aTextPriceIsRefusedToo() {
        val json = """
        { "kind": "price-table", "name": "t", "basis": "نوفمبر 2026",
          "currencies": { "مصر": "EGP", "السعودية": "SAR", "الإمارات": "AED" },
          "rows": [ { "country": "السعودية", "no": 328, "date": "2026-11-01", "description": "اكسوارات", "unit": "عدد",
                      "price": "من 25:30 % من إجمالي السعر" } ] }
        """.trimIndent()
        val result = BoqImport.parsePriceTable(json, "t")
        assertTrue(result is PriceImportResult.Failure)
        val report = (result as PriceImportResult.Failure).report
        assertEquals("no price", report.rejected.single().reason)
    }

    @Test
    fun aRowInACountryTheFileGivesNoCurrencyIsRefusedByItsReason() {
        val json = """
        { "kind": "price-table", "name": "t", "basis": "نوفمبر 2026",
          "currencies": { "مصر": "EGP" },
          "rows": [
            { "country": "مصر", "no": 1, "date": "2026-11-01", "description": "حديد", "unit": "طن", "price": 39507 },
            { "country": "السعودية", "no": 2, "date": "2026-11-01", "description": "رمل", "unit": "م3", "price": 60 }
          ] }
        """.trimIndent()
        val out = priceSuccess(json)
        // The row that has a currency is kept; the row that has none is refused with the reason.
        assertEquals(1, out.table.rows.size)
        assertEquals(Country.EGYPT, out.table.rows.single().country)
        assertTrue(out.report.rejected.single().reason.contains("no currency"))
    }

    @Test
    fun anUnknownCountryIsRefused() {
        val json = """
        { "kind": "price-table", "name": "t", "basis": "نوفمبر 2026",
          "currencies": { "مصر": "EGP", "السعودية": "SAR", "الإمارات": "AED" },
          "rows": [ { "country": "الكويت", "no": 1, "date": "2026-11-01", "description": "x", "unit": "م3", "price": 10 } ] }
        """.trimIndent()
        val result = BoqImport.parsePriceTable(json, "t") as PriceImportResult.Failure
        assertTrue(result.report.rejected.single().reason.contains("الكويت"))
    }

    @Test
    fun aRepeatedRowNumberInOneCountryIsRefused() {
        val json = """
        { "kind": "price-table", "name": "t", "basis": "نوفمبر 2026",
          "currencies": { "مصر": "EGP", "السعودية": "SAR", "الإمارات": "AED" },
          "rows": [
            { "country": "مصر", "no": 5, "date": "2026-11-01", "description": "a", "unit": "م3", "price": 10 },
            { "country": "مصر", "no": 5, "date": "2026-11-01", "description": "b", "unit": "م3", "price": 20 }
          ] }
        """.trimIndent()
        val out = priceSuccess(json)
        assertEquals(1, out.table.rows.size)
        assertTrue(out.report.rejected.single().reason.contains("duplicate"))
    }

    @Test
    fun theSameRowNumberInTwoCountriesIsFine() {
        val json = """
        { "kind": "price-table", "name": "t", "basis": "نوفمبر 2026",
          "currencies": { "مصر": "EGP", "السعودية": "SAR", "الإمارات": "AED" },
          "rows": [
            { "country": "مصر", "no": 5, "date": "2026-11-01", "description": "a", "unit": "م3", "price": 10 },
            { "country": "السعودية", "no": 5, "date": "2026-11-01", "description": "b", "unit": "م3", "price": 20 }
          ] }
        """.trimIndent()
        val out = priceSuccess(json)
        assertEquals(2, out.table.rows.size)
        assertTrue(out.report.clean)
    }

    @Test
    fun aUnitTheAppDoesNotKnowIsKeptAsWrittenWithAWarning() {
        val json = """
        { "kind": "price-table", "name": "t", "basis": "نوفمبر 2026",
          "currencies": { "مصر": "EGP", "السعودية": "SAR", "الإمارات": "AED" },
          "rows": [ { "country": "مصر", "no": 7, "date": "2026-11-01", "description": "لف طوبة", "unit": "لف طوبة", "price": 900 } ] }
        """.trimIndent()
        val out = priceSuccess(json)
        assertEquals(1, out.table.rows.size)
        assertEquals("لف طوبة", out.table.rows.single().unit.symbolAr)
        assertFalse(out.table.rows.single().unit.convertible)
        assertEquals(1, out.report.warnings.size)
    }

    @Test
    fun aFileWithoutAMonthIsRefused() {
        val json = """{ "kind": "price-table", "name": "t", "rows": [] }"""
        val result = BoqImport.parsePriceTable(json, "t")
        assertTrue(result is PriceImportResult.Failure)
        assertTrue((result as PriceImportResult.Failure).reason.contains("month"))
    }

    @Test
    fun aFileOfTheWrongKindIsRefused() {
        assertTrue(BoqImport.parsePriceTable("""{ "kind": "boq-recipe" }""", "t") is PriceImportResult.Failure)
        assertTrue(BoqImport.parseRecipes("""{ "kind": "price-table" }""") is RecipeImportResult.Failure)
    }

    @Test
    fun somethingThatIsNotJsonIsRefusedWithoutCrashing() {
        assertTrue(BoqImport.parsePriceTable("not json at all", "t") is PriceImportResult.Failure)
        assertTrue(BoqImport.parseRecipes("") is RecipeImportResult.Failure)
        assertTrue(BoqImport.parsePriceTable("[]", "t") is PriceImportResult.Failure)
    }

    @Test
    fun aFileWhereNothingCouldBeReadIsAFailureNotAnEmptyTable() {
        val json = """
        { "kind": "price-table", "name": "t", "basis": "نوفمبر 2026",
          "currencies": { "مصر": "EGP", "السعودية": "SAR", "الإمارات": "AED" },
          "rows": [ { "country": "مصر", "no": 1, "date": "2026-11-01", "description": "", "unit": "م3", "price": 0 } ] }
        """.trimIndent()
        val result = BoqImport.parsePriceTable(json, "t")
        assertTrue(result is PriceImportResult.Failure)
        assertEquals(1, (result as PriceImportResult.Failure).report.rejected.size)
    }

    // ── recipe file ───────────────────────────────────────────────────────────────────────────

    @Test
    fun aGoodRecipeFileKeepsItsMonthAndItsItems() {
        val out = recipeSuccess()
        assertEquals("نوفمبر 2026", out.set.basis)
        assertEquals(3, out.set.recipes.size)
        assertTrue(out.report.clean)
        val composite = out.set.recipeFor("b002", Country.EGYPT)!!
        assertEquals(RecipeKind.COMPOSITE, composite.kind)
        assertEquals(2, composite.components.size)
        assertEquals("توريد رمال + ردم", composite.note)
        assertEquals(RecipeKind.NONE, out.set.recipeFor("b004", Country.UAE)!!.kind)
    }

    @Test
    fun anUnknownItemIsRefusedAndTheRestIsKept() {
        val json = """
        { "kind": "boq-recipe", "basis": "نوفمبر 2026",
          "items": [ { "item": "b999", "country": "مصر", "kind": "NONE" },
                     { "item": "b001", "country": "مصر", "kind": "DIRECT",
                       "components": [ { "no": 473, "date": "2026-11-01", "unit": "م3" } ] } ] }
        """.trimIndent()
        val out = recipeSuccess(json)
        assertEquals(1, out.set.recipes.size)
        assertEquals(1, out.report.rejected.size)
        assertTrue(out.report.rejected.single().reason.contains("b999"))
    }

    @Test
    fun aDirectRecipeNeedsExactlyOneComponent() {
        val json = """
        { "kind": "boq-recipe", "basis": "نوفمبر 2026",
          "items": [ { "item": "b001", "country": "مصر", "kind": "DIRECT",
                       "components": [ { "no": 1, "date": "2026-11-01", "unit": "م3" }, { "no": 2, "date": "2026-11-01", "unit": "م3" } ] } ] }
        """.trimIndent()
        val result = BoqImport.parseRecipes(json)
        assertTrue(result is RecipeImportResult.Failure)
    }

    @Test
    fun aCompositeRecipeNeedsAComponent() {
        val json = """
        { "kind": "boq-recipe", "basis": "نوفمبر 2026",
          "items": [ { "item": "b002", "country": "مصر", "kind": "COMPOSITE", "components": [] } ] }
        """.trimIndent()
        assertTrue(BoqImport.parseRecipes(json) is RecipeImportResult.Failure)
    }

    @Test
    fun aNoPriceRecipeCannotCarryComponents() {
        val json = """
        { "kind": "boq-recipe", "basis": "نوفمبر 2026",
          "items": [ { "item": "b002", "country": "مصر", "kind": "NONE",
                       "components": [ { "no": 483, "date": "2026-11-01", "unit": "م3" } ] } ] }
        """.trimIndent()
        assertTrue(BoqImport.parseRecipes(json) is RecipeImportResult.Failure)
    }

    @Test
    fun aParameterNameTheAppDoesNotKnowIsRefused() {
        val json = """
        { "kind": "boq-recipe", "basis": "نوفمبر 2026",
          "items": [ { "item": "b005", "country": "مصر", "kind": "COMPOSITE",
                       "components": [ { "no": 71, "date": "2026-11-01", "unit": "م3", "parameter": "WALL_THICKNESS" } ] } ] }
        """.trimIndent()
        val result = BoqImport.parseRecipes(json) as RecipeImportResult.Failure
        assertTrue(result.report.rejected.single().reason.contains("WALL_THICKNESS"))
    }

    @Test
    fun aParameterIsReadAsAKindAndNeverAsAValue() {
        val json = """
        { "kind": "boq-recipe", "basis": "نوفمبر 2026",
          "items": [ { "item": "b005", "country": "مصر", "kind": "COMPOSITE",
                       "components": [ { "no": 71, "date": "2026-11-01", "unit": "م3", "parameter": "THICKNESS_CM" } ] } ] }
        """.trimIndent()
        val out = recipeSuccess(json)
        val component = out.set.recipes.single().components.single()
        assertEquals(ParameterKind.THICKNESS_CM, component.parameterKind)
        assertEquals(null, component.parameter)
    }

    @Test
    fun aRepeatedItemAndCountryIsRefused() {
        val json = """
        { "kind": "boq-recipe", "basis": "نوفمبر 2026",
          "items": [ { "item": "b001", "country": "مصر", "kind": "NONE" },
                     { "item": "b001", "country": "مصر", "kind": "NONE" } ] }
        """.trimIndent()
        val out = recipeSuccess(json)
        assertEquals(1, out.set.recipes.size)
        assertEquals(1, out.report.rejected.size)
        assertTrue(out.report.rejected.single().reason.contains("repeated"))
    }

    @Test
    fun aRecipeFileWithoutAMonthIsRefused() {
        val json = """{ "kind": "boq-recipe", "items": [] }"""
        val result = BoqImport.parseRecipes(json)
        assertTrue(result is RecipeImportResult.Failure)
        assertTrue((result as RecipeImportResult.Failure).reason.contains("month"))
    }

    // ── the two files together ───────────────────────────────────────────────────────────────

    @Test
    fun theTwoFilesPriceAnItemEndToEnd() {
        val price = priceSuccess()
        val recipes = recipeSuccess()
        assertTrue(BoqPricing.recipeAppliesTo(price.table, recipes.set))

        val item = BoqCatalogue.byId.getValue("b002")
        val out = BoqPricing.resolve(
            item, Country.EGYPT, price.table,
            recipes.set.recipeFor(item.id, Country.EGYPT),
            PriceChoice.FromRecipe
        )
        assertTrue(out.priced)
        assertEquals(PriceSource.COMPOSITE, out.source)
        assertEquals(320.03, out.unitRate!!, 1e-9)
        assertEquals(2, out.components.size)
        assertNotNull(out.components.first().description)
    }

    @Test
    fun aRecipeForOneMonthAgainstAnotherMonthsPricesIsNotApplied() {
        val price = priceSuccess()
        val recipes = recipeSuccess(
            """
            { "kind": "boq-recipe", "basis": "ديسمبر 2026",
              "items": [ { "item": "b002", "country": "مصر", "kind": "NONE" } ] }
            """.trimIndent()
        )
        assertFalse(BoqPricing.recipeAppliesTo(price.table, recipes.set))
    }
    @Test
    fun aRowWithNoDescriptionIsKeptAndWarnedAboutRatherThanDropped() {
        val json = """
        { "kind": "price-table", "name": "t", "basis": "نوفمبر 2026",
          "currencies": { "مصر": "EGP", "السعودية": "SAR", "الإمارات": "AED" },
          "rows": [
            { "country": "مصر", "no": 5, "date": "2026-11-01", "description": "", "unit": "طن", "price": 40852 },
            { "country": "مصر", "no": 6, "date": "2026-11-01", "description": "حديد", "unit": "طن", "price": 39507 }
          ] }
        """.trimIndent()
        val out = priceSuccess(json)
        assertEquals(2, out.table.rows.size)
        assertEquals(2, out.report.accepted)
        assertEquals(0, out.report.rejected.size)
        assertTrue(out.report.warnings.any { it.contains("no description") })
        assertEquals("", out.table.row(Country.EGYPT, 5)!!.description)
    }

}
