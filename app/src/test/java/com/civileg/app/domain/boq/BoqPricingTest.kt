// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoqPricingTest {

    private val m2Item = CatalogueItem(
        id = "b005",
        sourceNo = "5",
        section = TradeSection.CONCRETE,
        unit = BoqUnit.M2,
        descriptionAr = "بالمتر المسطح توريد وعمل خرسانة عادية سمك 15 سم"
    )

    private val m3Item = CatalogueItem(
        id = "b002",
        sourceNo = "2",
        section = TradeSection.EARTHWORK,
        unit = BoqUnit.M3,
        descriptionAr = "بالمتر المكعب ردم برمال نظيفة"
    )

    private val egypt = Country.EGYPT

    private fun table(vararg rows: PriceRow) = PriceTable(
        name = "table.json",
        basis = "نوفمبر 2026",
        currencies = mapOf(Country.EGYPT to "EGP", Country.SAUDI to "SAR", Country.UAE to "AED"),
        rows = rows.toList()
    )

    /** A rate the user typed, with all four of its values. */
    private fun stamp(
        value: Double,
        date: String = "2026-10-01",
        country: Country = Country.EGYPT,
        currency: String = "EGP"
    ) = RateStamp(value = value, currency = currency, region = country, date = date, origin = RateOrigin.MANUAL)

    private fun row(
        no: Int,
        price: Double,
        unit: BoqUnit = BoqUnit.M3,
        desc: String = "row $no",
        country: Country = Country.EGYPT
    ) = PriceRow(country = country, no = no, description = desc, unit = unit, price = price, date = "2026-11-01")

    private fun recipe(kind: RecipeKind, vararg components: RecipeComponent) =
        Recipe(itemId = m3Item.id, country = egypt, kind = kind, components = components.toList())

    @Test
    fun nothingIsPricedWithoutAnImportedTable() {
        val out = BoqPricing.resolve(m2Item, egypt, null, null, PriceChoice.FromRecipe)
        assertFalse(out.priced)
        assertEquals(PriceSource.NONE, out.source)
        assertEquals(PriceWaiting.NoPriceTable, out.waiting)
    }

    @Test
    fun anItemWithNoChoiceStaysUnpricedEvenWithATable() {
        val out = BoqPricing.resolve(
            m3Item, egypt, table(row(483, 240.55)),
            Recipe(m3Item.id, egypt, RecipeKind.COMPOSITE, listOf(RecipeComponent(483, BoqUnit.M3))),
            PriceChoice.None
        )
        assertFalse(out.priced)
        assertEquals(PriceWaiting.NoPriceChosen, out.waiting)
    }

    @Test
    fun aRecipeWithNoEntryForTheItemSaysSo() {
        val out = BoqPricing.resolve(m3Item, egypt, table(row(483, 240.55)), null, PriceChoice.FromRecipe)
        assertFalse(out.priced)
        assertEquals(PriceWaiting.NotInRecipe, out.waiting)
    }

    @Test
    fun aRecipeForAnotherCountryIsNotApplied() {
        val saudiRecipe = Recipe(m3Item.id, Country.SAUDI, RecipeKind.DIRECT, listOf(RecipeComponent(483, BoqUnit.M3)))
        val out = BoqPricing.resolve(m3Item, egypt, table(row(483, 240.55)), saudiRecipe, PriceChoice.FromRecipe)
        assertEquals(PriceWaiting.NotInRecipe, out.waiting)
    }

    @Test
    fun aRecipeThatSaysThereIsNoPriceSaysSo() {
        val out = BoqPricing.resolve(
            m3Item, egypt, table(row(483, 240.55)),
            Recipe(m3Item.id, egypt, RecipeKind.NONE, note = "no matching row"),
            PriceChoice.FromRecipe
        )
        assertFalse(out.priced)
        assertEquals(PriceWaiting.NoPriceInSource, out.waiting)
        assertEquals("no matching row", out.note)
    }

    @Test
    fun aDirectRowPricesAtItsOwnRateAndRecordsItsSource() {
        val out = BoqPricing.resolve(
            m3Item, egypt, table(row(483, 240.55)),
            Recipe(m3Item.id, egypt, RecipeKind.DIRECT, listOf(RecipeComponent(483, BoqUnit.M3))),
            PriceChoice.FromRecipe
        )
        assertTrue(out.priced)
        assertEquals(PriceSource.DIRECT, out.source)
        assertEquals(240.55, out.unitRate!!, 1e-9)
        assertNull(out.waiting)
    }

    @Test
    fun aDirectRowInAnotherUnitIsRefusedNotConverted() {
        // A rate per m2 cannot price an item measured per m3 without a number nobody supplied.
        val out = BoqPricing.resolve(
            m3Item, egypt, table(row(483, 2.4, BoqUnit.M2)),
            Recipe(m3Item.id, egypt, RecipeKind.DIRECT, listOf(RecipeComponent(483, BoqUnit.M2))),
            PriceChoice.FromRecipe
        )
        assertFalse(out.priced)
        assertTrue(out.waiting is PriceWaiting.UnitNotConvertible)
    }

    @Test
    fun aCompositeWithComponentsInTheItemUnitIsTheSumOfTheirRates() {
        // Item 2, Egypt: clean sand 240.55 per m3 + backfill and replacement 79.48 per m3.
        val out = BoqPricing.resolve(
            m3Item, egypt, table(row(483, 240.55), row(477, 79.48)),
            Recipe(
                m3Item.id, egypt, RecipeKind.COMPOSITE,
                listOf(RecipeComponent(483, BoqUnit.M3), RecipeComponent(477, BoqUnit.M3))
            ),
            PriceChoice.FromRecipe
        )
        assertTrue(out.priced)
        assertEquals(PriceSource.COMPOSITE, out.source)
        assertEquals(320.03, out.unitRate!!, 1e-9)
        assertEquals(2, out.components.size)
    }

    @Test
    fun aCompositeConvertsAComponentWithTheParameterTheUserSupplied() {
        // Item priced per m2, plain concrete priced per m3 at 2000, layer 15 cm: 300 per m2.
        val out = BoqPricing.resolve(
            m2Item, egypt, table(row(71, 2000.0)),
            Recipe(
                m2Item.id, egypt, RecipeKind.COMPOSITE,
                listOf(RecipeComponent(71, BoqUnit.M3, parameterKind = ParameterKind.THICKNESS_CM, parameter = 15.0))
            ),
            PriceChoice.FromRecipe
        )
        assertTrue(out.priced)
        assertEquals(300.0, out.unitRate!!, 1e-9)
        assertEquals(0.15, out.components.single().unitsPerItemUnit, 1e-9)
        assertEquals(ParameterKind.THICKNESS_CM, out.components.single().parameterKind)
    }

    @Test
    fun aCompositeWaitingForAParameterIsUnpricedAndNamesIt() {
        val out = BoqPricing.resolve(
            m2Item, egypt, table(row(71, 2000.0)),
            Recipe(
                m2Item.id, egypt, RecipeKind.COMPOSITE,
                listOf(RecipeComponent(71, BoqUnit.M3, parameterKind = ParameterKind.THICKNESS_CM))
            ),
            PriceChoice.FromRecipe
        )
        assertFalse(out.priced)
        val waiting = out.waiting as PriceWaiting.NeedsParameter
        assertEquals(ParameterKind.THICKNESS_CM, waiting.kind)
    }

    @Test
    fun aZeroParameterIsTreatedAsMissingNotAsAValue() {
        val out = BoqPricing.resolve(
            m2Item, egypt, table(row(71, 2000.0)),
            Recipe(
                m2Item.id, egypt, RecipeKind.COMPOSITE,
                listOf(RecipeComponent(71, BoqUnit.M3, parameterKind = ParameterKind.THICKNESS_CM, parameter = 0.0))
            ),
            PriceChoice.FromRecipe
        )
        assertFalse(out.priced)
        assertTrue(out.waiting is PriceWaiting.NeedsParameter)
    }

    @Test
    fun aComponentMissingFromTheCurrentTableIsNamedAndNothingIsPriced() {
        val out = BoqPricing.resolve(
            m3Item, egypt, table(row(483, 240.55)),
            Recipe(
                m3Item.id, egypt, RecipeKind.COMPOSITE,
                listOf(RecipeComponent(483, BoqUnit.M3), RecipeComponent(477, BoqUnit.M3))
            ),
            PriceChoice.FromRecipe
        )
        assertFalse(out.priced)
        assertEquals(PriceWaiting.ComponentMissing(477), out.waiting)
        // The component that did resolve is kept so the screen can show what is missing.
        assertEquals(1, out.components.size)
    }

    @Test
    fun aRowPricedWithADashNeverBecomesAZero() {
        val out = BoqPricing.resolve(
            m3Item, egypt, table(row(483, 0.0)),
            Recipe(m3Item.id, egypt, RecipeKind.DIRECT, listOf(RecipeComponent(483, BoqUnit.M3))),
            PriceChoice.FromRecipe
        )
        assertFalse(out.priced)
        assertEquals(PriceWaiting.InvalidPrice(483), out.waiting)
    }

    @Test
    fun aUnitThatCannotConvertStopsTheItemAndSaysWhy() {
        val out = BoqPricing.resolve(
            m2Item, egypt, table(row(9, 50.0, BoqUnit.fromLabel("لف طوبة"))),
            Recipe(
                m2Item.id, egypt, RecipeKind.COMPOSITE,
                listOf(RecipeComponent(9, BoqUnit.fromLabel("لف طوبة")))
            ),
            PriceChoice.FromRecipe
        )
        assertFalse(out.priced)
        assertTrue(out.waiting is PriceWaiting.UnitNotConvertible)
    }

    @Test
    fun aParameterThatDoesNotFitThePairIsReportedNotIgnored() {
        val out = BoqPricing.resolve(
            m2Item, egypt, table(row(71, 2000.0)),
            Recipe(
                m2Item.id, egypt, RecipeKind.COMPOSITE,
                listOf(RecipeComponent(71, BoqUnit.M3, parameterKind = ParameterKind.PIECE_AREA_M2, parameter = 2.0))
            ),
            PriceChoice.FromRecipe
        )
        assertFalse(out.priced)
        assertTrue(out.waiting is PriceWaiting.ParameterNotApplicable)
    }

    @Test
    fun aRowWhoseUnitNoLongerMatchesTheRecipeIsReportedNotConverted() {
        // The recipe recorded row 71 as a cubic metre. In the new month's file row 71 is a square
        // metre, so the row number has moved. The item stops instead of pricing the wrong row.
        val out = BoqPricing.resolve(
            m2Item, egypt, table(row(71, 2000.0, BoqUnit.M2)),
            Recipe(
                m2Item.id, egypt, RecipeKind.COMPOSITE,
                listOf(RecipeComponent(71, BoqUnit.M3))
            ),
            PriceChoice.FromRecipe
        )
        assertFalse(out.priced)
        val waiting = out.waiting as PriceWaiting.UnitMismatch
        assertEquals(71, waiting.no)
        assertEquals("m³", waiting.recipeUnit)
        assertEquals("m²", waiting.tableUnit)
    }

    @Test
    fun theOldRateIsUsedOnlyWhenTheUserPicksIt() {
        val theTable = table(row(483, 240.55))
        val theRecipe = Recipe(m3Item.id, egypt, RecipeKind.DIRECT, listOf(RecipeComponent(483, BoqUnit.M3)))

        val unpicked = BoqPricing.resolve(m3Item, egypt, theTable, theRecipe, PriceChoice.None)
        assertEquals(PriceSource.NONE, unpicked.source)

        val picked = BoqPricing.resolve(m3Item, egypt, theTable, theRecipe, PriceChoice.OldRate(stamp(260.0)))
        assertTrue(picked.priced)
        assertEquals(PriceSource.OLD_RATE, picked.source)
        assertEquals(260.0, picked.unitRate!!, 1e-9)
    }

    @Test
    fun anOldRateOfZeroIsNotAPrice() {
        val out = BoqPricing.resolve(m3Item, egypt, table(row(483, 240.55)), null, PriceChoice.OldRate(stamp(0.0)))
        assertFalse(out.priced)
        assertEquals(PriceWaiting.IncompleteRate(RateProblem.NO_VALUE), out.waiting)
    }

    @Test
    fun aPricedRowCarriesItsValueCurrencyRegionAndDate() {
        val out = BoqPricing.resolve(m3Item, egypt, table(row(483, 240.55)), null, PriceChoice.DirectRow(483))
        val stamp = out.stamp!!
        assertEquals(240.55, stamp.value, 1e-9)
        assertEquals("EGP", stamp.currency)
        assertEquals(Country.EGYPT, stamp.region)
        assertEquals("2026-11-01", stamp.date)
        assertEquals(RateOrigin.IMPORTED, stamp.origin)
        assertEquals(240.55, out.unitRate!!, 1e-9)
    }

    @Test
    fun aFileThatStatesNoCurrencyForTheCountryPricesNothing() {
        val noCurrency = PriceTable(
            name = "table.json",
            basis = "نوفمبر 2026",
            currencies = emptyMap(),
            rows = listOf(row(483, 240.55))
        )
        val out = BoqPricing.resolve(m3Item, egypt, noCurrency, null, PriceChoice.DirectRow(483))
        assertFalse(out.priced)
        assertEquals(PriceWaiting.NoCurrency(Country.EGYPT), out.waiting)
    }

    @Test
    fun anOldRatePricedInAnotherRegionDoesNotPriceThisProject() {
        val out = BoqPricing.resolve(
            m3Item, egypt, table(row(483, 240.55)), null,
            PriceChoice.OldRate(stamp(260.0, country = Country.SAUDI, currency = "SAR"))
        )
        assertFalse(out.priced)
        assertEquals(PriceWaiting.RateRegionDiffers(Country.SAUDI, Country.EGYPT), out.waiting)
        assertNull(out.unitRate)
    }

    @Test
    fun aCompositeOfRowsDatedDifferentlyIsStampedWithTheLatestDayAndCarriesTheRange() {
        val twoDates = table(
            row(483, 240.55),
            PriceRow(Country.EGYPT, 484, "رمل", BoqUnit.M3, 10.0, "2026-11-15")
        )
        val out = BoqPricing.resolve(
            m3Item, egypt, twoDates,
            Recipe(
                m3Item.id, egypt, RecipeKind.COMPOSITE,
                listOf(RecipeComponent(483, BoqUnit.M3), RecipeComponent(484, BoqUnit.M3))
            ),
            PriceChoice.FromRecipe
        )
        assertTrue(out.priced)
        val stamp = out.stamp!!
        // The day is the newest evidence in the sum, and the range says how far back the rest reaches.
        assertEquals("2026-11-15", stamp.date)
        assertEquals("2026-11-01", stamp.pricedFrom)
        assertTrue(stamp.mixedDates)
        assertEquals(2, stamp.componentCount)
        assertEquals(
            "priced 2026-11-01 to 2026-11-15, composite of 2 rows, latest 2026-11-15",
            stamp.dateLabel(arabic = false)
        )
    }

    @Test
    fun aCompositeOfRowsPricedOnOneDayPrintsThatDayAndNoRange() {
        val oneDate = table(
            row(483, 240.55),
            PriceRow(Country.EGYPT, 484, "رمل", BoqUnit.M3, 10.0, "2026-11-01")
        )
        val out = BoqPricing.resolve(
            m3Item, egypt, oneDate,
            Recipe(
                m3Item.id, egypt, RecipeKind.COMPOSITE,
                listOf(RecipeComponent(483, BoqUnit.M3), RecipeComponent(484, BoqUnit.M3))
            ),
            PriceChoice.FromRecipe
        )
        val stamp = out.stamp!!
        assertFalse(stamp.mixedDates)
        assertEquals("2026-11-01", stamp.date)
        assertEquals("2026-11-01", stamp.dateLabel(arabic = false))
    }

    @Test
    fun aRowTheUserPickedHimselfPricesDirectly() {
        val out = BoqPricing.resolve(m3Item, egypt, table(row(483, 240.55)), null, PriceChoice.DirectRow(483))
        assertTrue(out.priced)
        assertEquals(PriceSource.DIRECT, out.source)
        assertEquals(240.55, out.unitRate!!, 1e-9)
    }

    @Test
    fun aPickedRowThatIsNotInTheTableIsNamed() {
        val out = BoqPricing.resolve(m3Item, egypt, table(row(483, 240.55)), null, PriceChoice.DirectRow(999))
        assertEquals(PriceWaiting.NoPriceRow(999), out.waiting)
    }

    @Test
    fun aRecipeIsOnlyAppliedToTheMonthItWasWrittenFor() {
        val theTable = table(row(483, 240.55))
        val same = RecipeSet("نوفمبر 2026", emptyList())
        val other = RecipeSet("ديسمبر 2026", emptyList())
        assertTrue(BoqPricing.recipeAppliesTo(theTable, same))
        assertFalse(BoqPricing.recipeAppliesTo(theTable, other))
        // Two spellings of one month are the same month once the whitespace is normalised.
        assertTrue(BoqPricing.recipeAppliesTo(theTable, RecipeSet("  نوفمبر   2026 ", emptyList())))
    }

    @Test
    fun anUnpricedLineHasNoAmountAtAllRatherThanZero() {
        val line = BoqLine(m3Item, 100.0, BoqPricing.resolve(m3Item, egypt, null, null, PriceChoice.None))
        assertNull(line.amount)
        assertFalse(line.priced)
    }

    @Test
    fun totalsAddPricedLinesOnlyAndCarryTheUnpricedCount() {
        val priced = BoqLine(
            m3Item, 10.0,
            BoqPricing.resolve(m3Item, egypt, table(row(483, 240.55)), null, PriceChoice.DirectRow(483))
        )
        val unpriced = BoqLine(m2Item, 20.0, BoqPricing.resolve(m2Item, egypt, null, null, PriceChoice.None))

        val totals = BoqBuildUp.totalsOf(
            listOf(
                TotalsInput(m3Item.id, priced.resolution.currency, priced.amount, null),
                TotalsInput(m2Item.id, null, null, BuildUpGapKind.NO_RATE)
            )
        )
        assertEquals(2405.5, totals.combined!!, 1e-9)
        assertEquals("EGP", totals.currency)
        assertEquals(1, totals.pricedCount)
        assertEquals(1, totals.unpricedCount)
        assertFalse(totals.complete)
    }

    @Test
    fun aFullyPricedSetIsCompleteAndAZeroQuantityStillCountsAsPriced() {
        val zeroQuantity = BoqLine(
            m3Item, 0.0,
            BoqPricing.resolve(m3Item, egypt, table(row(483, 240.55)), null, PriceChoice.DirectRow(483))
        )
        val totals = BoqBuildUp.totalsOf(
            listOf(TotalsInput(m3Item.id, zeroQuantity.resolution.currency, zeroQuantity.amount, null))
        )
        assertEquals(0.0, totals.combined!!, 1e-9)
        assertEquals(1, totals.pricedCount)
        assertEquals(0, totals.unpricedCount)
        assertTrue(totals.complete)
    }
    @Test
    fun aComponentUnitTheAppCannotConvertIsNotBlamedOnItsParameter() {
        // "لف طوبة" is a bundle of bricks with no stated count, so no rule exists for the pair at
        // all. The item says the unit cannot be converted, not that a parameter does not fit.
        val bundle = BoqUnit.fromLabel("لف طوبة")
        val out = BoqPricing.resolve(
            m2Item, egypt, table(row(94, 1200.0, bundle)),
            Recipe(
                m2Item.id, egypt, RecipeKind.COMPOSITE,
                listOf(RecipeComponent(94, bundle, parameterKind = ParameterKind.UNITS_PER_M2, parameter = 22.0))
            ),
            PriceChoice.FromRecipe
        )
        assertFalse(out.priced)
        assertTrue(out.waiting is PriceWaiting.UnitNotConvertible)
    }

    @Test
    fun aStairMeasuredByRunAsksForTheDevelopedWidthAndThenPricesItsGranite() {
        val stair = CatalogueItem(
            id = "b046",
            sourceNo = "46",
            section = TradeSection.CLADDING,
            unit = BoqUnit.LM,
            descriptionAr = "بالمتر الطولي توريد وتركيب درج جرانيت"
        )
        val granite = row(154, 679.79, BoqUnit.M2, desc = "احمر اسوان")

        val asked = BoqPricing.resolve(
            stair, egypt, table(granite),
            Recipe(
                stair.id, egypt, RecipeKind.COMPOSITE,
                listOf(RecipeComponent(154, BoqUnit.M2, parameterKind = ParameterKind.DEVELOPED_WIDTH_M))
            ),
            PriceChoice.FromRecipe
        )
        assertFalse(asked.priced)
        val waiting = asked.waiting as PriceWaiting.NeedsParameter
        assertEquals(ParameterKind.DEVELOPED_WIDTH_M, waiting.kind)

        val priced = BoqPricing.resolve(
            stair, egypt, table(granite),
            Recipe(
                stair.id, egypt, RecipeKind.COMPOSITE,
                listOf(
                    RecipeComponent(
                        154, BoqUnit.M2,
                        parameterKind = ParameterKind.DEVELOPED_WIDTH_M,
                        parameter = 0.35
                    )
                )
            ),
            PriceChoice.FromRecipe
        )
        assertTrue(priced.priced)
        assertEquals(237.93, priced.unitRate!!, 0.01)
    }

    @Test
    fun anItemWhoseUnitContradictsItsDescriptionIsNeverPriced() {
        // Item 34: the workbook prices it per cubic metre, its description and every component are
        // per square metre. No parameter is allowed to settle that, and no price is attached.
        val conflicted = CatalogueItem(
            id = "b034", sourceNo = "34", section = TradeSection.CLADDING,
            unit = BoqUnit.M3, descriptionAr = "بالمتر المسطح توريد و تركيب أرضيات سيراميك",
            dataIssue = DataIssue.UNIT_CONFLICT
        )
        val ceramic = PriceRow(egypt, 140, "سيراميك", BoqUnit.M2, 300.0, "2026-11-01")
        val fromRecipe = BoqPricing.resolve(
            conflicted, egypt, table(ceramic),
            Recipe(
                conflicted.id, egypt, RecipeKind.COMPOSITE,
                listOf(RecipeComponent(140, BoqUnit.M2, parameterKind = ParameterKind.THICKNESS_CM, parameter = 1.5))
            ),
            PriceChoice.FromRecipe
        )
        assertFalse(fromRecipe.priced)
        assertEquals(PriceWaiting.SourceUnitConflict, fromRecipe.waiting)

        // Not even a rate the user typed can attach to a quantity measured in a unit in doubt.
        val oldRate = BoqPricing.resolve(conflicted, egypt, table(ceramic), null, PriceChoice.OldRate(stamp(250.0)))
        assertFalse(oldRate.priced)
        assertEquals(PriceWaiting.SourceUnitConflict, oldRate.waiting)

        val direct = BoqPricing.resolve(conflicted, egypt, table(ceramic), null, PriceChoice.DirectRow(140))
        assertFalse(direct.priced)
        assertEquals(PriceWaiting.SourceUnitConflict, direct.waiting)
    }

}
