package com.civileg.app.domain.boq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoqWorkspaceTest {

    private val egypt = Country.EGYPT

    private fun table(vararg rows: PriceRow) =
        PriceTable(name = "t", basis = "نوفمبر 2026", rows = rows.toList())

    private fun row(no: Int, price: Double, unit: BoqUnit = BoqUnit.M3) =
        PriceRow(country = egypt, no = no, description = "row $no", unit = unit, price = price)

    @Test
    fun everyCatalogueItemIsARowEvenWithNothingEntered() {
        val out = BoqWorkspace.build(egypt, null, null, emptyList())
        assertEquals(77, out.rows.size)
        assertFalse(out.rows.any { it.resolution.priced })
        assertEquals(77, out.unpriced)
        assertEquals(77, out.notMeasured)
        assertEquals(0, out.totals.pricedCount)
        assertEquals(0.0, out.totals.pricedSubtotal, 1e-9)
    }

    @Test
    fun anUnmeasuredRowIsNeverCountedAsAZero() {
        val out = BoqWorkspace.build(
            egypt,
            table(row(483, 240.55)),
            RecipeSet("نوفمبر 2026", listOf(Recipe("b002", egypt, RecipeKind.DIRECT, listOf(RecipeComponent(483, BoqUnit.M3))))),
            listOf(BoqLineInput("b002", quantity = null, choice = PriceChoice.FromRecipe))
        )
        val b002 = out.rows.first { it.item.id == "b002" }
        assertTrue(b002.resolution.priced)
        assertNull(b002.amount)
        assertEquals(1, out.pricedNotMeasured)
        assertEquals(0, out.totals.pricedCount)
        assertEquals(0.0, out.totals.pricedSubtotal, 1e-9)
    }

    @Test
    fun aMeasuredAndPricedRowReachesTheTotal() {
        val out = BoqWorkspace.build(
            egypt,
            table(row(483, 240.55)),
            RecipeSet("نوفمبر 2026", listOf(Recipe("b002", egypt, RecipeKind.DIRECT, listOf(RecipeComponent(483, BoqUnit.M3))))),
            listOf(BoqLineInput("b002", quantity = 10.0, choice = PriceChoice.FromRecipe))
        )
        val b002 = out.rows.first { it.item.id == "b002" }
        assertEquals(2405.5, b002.amount!!, 1e-9)
        assertEquals(1, out.totals.pricedCount)
        assertEquals(2405.5, out.totals.pricedSubtotal, 1e-9)
    }

    @Test
    fun aRecipeFromAnotherMonthIsNotApplied() {
        val out = BoqWorkspace.build(
            egypt,
            table(row(483, 240.55)),
            RecipeSet("ديسمبر 2026", listOf(Recipe("b002", egypt, RecipeKind.DIRECT, listOf(RecipeComponent(483, BoqUnit.M3))))),
            listOf(BoqLineInput("b002", quantity = 10.0, choice = PriceChoice.FromRecipe))
        )
        assertFalse(out.recipeApplies)
        assertFalse(out.rows.first { it.item.id == "b002" }.resolution.priced)
    }

    @Test
    fun aSuppliedParameterTurnsAWaitingRowIntoAPricedOne() {
        // Item 46 Egypt: granite by area inside a stair measured by run. The width is the only
        // number missing, and supplying it prices the row.
        val granite = PriceRow(egypt, 154, "احمر اسوان", BoqUnit.M2, 679.79)
        val recipes = RecipeSet(
            "نوفمبر 2026",
            listOf(
                Recipe(
                    "b046", egypt, RecipeKind.COMPOSITE,
                    listOf(
                        RecipeComponent(618, BoqUnit.LM),
                        RecipeComponent(154, BoqUnit.M2, parameterKind = ParameterKind.DEVELOPED_WIDTH_M)
                    )
                )
            )
        )
        val prices = table(granite, row(618, 120.0, BoqUnit.LM))

        val waiting = BoqWorkspace.build(
            egypt, prices, recipes,
            listOf(BoqLineInput("b046", quantity = 12.0, choice = PriceChoice.FromRecipe))
        ).rows.first { it.item.id == "b046" }
        assertFalse(waiting.resolution.priced)
        assertTrue(waiting.resolution.waiting is PriceWaiting.NeedsParameter)

        val priced = BoqWorkspace.build(
            egypt, prices, recipes,
            listOf(
                BoqLineInput(
                    "b046", quantity = 12.0, choice = PriceChoice.FromRecipe,
                    parameters = mapOf(154 to 0.35)
                )
            )
        ).rows.first { it.item.id == "b046" }
        assertTrue(priced.resolution.priced)
        // 120 per linear metre of fabrication plus 679.79 x 0.35 of granite, then twelve metres.
        assertEquals((120.0 + 679.79 * 0.35) * 12.0, priced.amount!!, 1e-6)
    }

    @Test
    fun anOldRateOnlyCountsWhenTheUserPickedIt() {
        val out = BoqWorkspace.build(
            egypt, null, null,
            listOf(
                BoqLineInput("b001", quantity = 10.0, choice = PriceChoice.OldRate(50.0)),
                BoqLineInput("b002", quantity = 10.0)
            )
        )
        val b001 = out.rows.first { it.item.id == "b001" }
        assertEquals(PriceSource.OLD_RATE, b001.resolution.source)
        assertEquals(500.0, b001.amount!!, 1e-9)
        assertFalse(out.rows.first { it.item.id == "b002" }.resolution.priced)
        assertEquals(1, out.totals.pricedCount)
        assertFalse(out.totals.complete)
    }
}
