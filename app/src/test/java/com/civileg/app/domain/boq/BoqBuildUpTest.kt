// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The build-up sheet's rules: the three layers, the four values of a rate, and the promise that a row
 * which cannot be priced is a named gap rather than a zero.
 */
class BoqBuildUpTest {

    private val egypt = ProjectRegion(Country.EGYPT, "EGP")

    private fun line(
        lineId: String,
        order: Int,
        item: String?,
        unit: BoqUnit = BoqUnit.M3,
        unitIsBlank: Boolean = false,
        description: String = "line $lineId"
    ) = WorkbookLine(
        lineId = lineId,
        order = order,
        sourceNo = order.toString(),
        description = description,
        unit = unit,
        unitIsBlank = unitIsBlank,
        catalogueKey = item
    )

    private fun map(vararg lines: WorkbookLine) = WorkbookMap(
        MapSource.IMPORTED,
        listOf(WorkbookSheet("1", 1, "خرسانات", "Concrete", lines.toList()))
    )

    private fun rate(
        value: Double,
        currency: String = "EGP",
        region: Country = Country.EGYPT,
        date: String = "2026-11-01"
    ) = RateStamp(value, currency, region, date, RateOrigin.MANUAL)

    @Test
    fun theWorkbookOrderAndItsOwnLineIdsAreWhatThePagePrints() {
        val built = BoqBuildUp.build(
            egypt,
            map(line("1.3", 1, "b011"), line("1.1", 2, "b002"), line("1.2", 3, "b004")),
            emptyMap()
        )
        val rows = built.rows
        assertEquals(listOf("1.3", "1.1", "1.2"), rows.map { it.line.lineId })
        assertEquals(listOf(1, 2, 3), rows.map { it.line.order })
        assertEquals(listOf("b011", "b002", "b004"), rows.map { it.line.catalogueKey })
    }

    @Test
    fun onePriceRowReachesBothPagesWithTheSameFourValues() {
        val table = PriceTable(
            name = "t",
            basis = "نوفمبر 2026",
            currencies = mapOf(Country.EGYPT to "EGP"),
            rows = listOf(PriceRow(Country.EGYPT, 483, "توريد رمال", BoqUnit.M3, 240.55, "2026-11-01"))
        )
        val theMap = map(line("1.1", 1, "b002"))
        val item = BoqCatalogue.byId.getValue("b002")

        // The estimate tab prices the catalogue item straight from the row.
        val estimate = BoqPricing.resolve(item, Country.EGYPT, table, null, PriceChoice.DirectRow(483))
        // The build-up sheet takes the same row for its own line.
        val entries = BoqBuildUp.fromPriceTable(theMap, table, egypt, mapOf("1.1" to 483))
        val builtUp = BoqBuildUp.build(egypt, theMap, entries).rows.single()

        assertNull(builtUp.gap)
        assertEquals(estimate.stamp, builtUp.rate)
        assertEquals(240.55, builtUp.rate!!.value, 1e-9)
        assertEquals("EGP", builtUp.rate!!.currency)
        assertEquals(Country.EGYPT, builtUp.rate!!.region)
        assertEquals("2026-11-01", builtUp.rate!!.date)
    }

    @Test
    fun aCompositeRangeIsStoredWithItsStampAndComesBackUnchanged() {
        val stamp = RateStamp(
            value = 300.0,
            currency = "EGP",
            region = Country.EGYPT,
            date = "2026-11-15",
            origin = RateOrigin.IMPORTED,
            source = "483+484",
            mixedDates = true,
            pricedFrom = "2026-11-01",
            componentCount = 2
        )
        val theMap = map(line("1.1", 1, "b002"))
        val json = BoqBuildUpStore.encode(
            BoqBuildUpStore.Snapshot(
                region = egypt,
                map = theMap,
                entries = mapOf("1.1" to BuildUpEntry("1.1", quantity = 10.0, rate = stamp))
            )
        )
        val reloaded = BoqBuildUpStore.decode(json)!!.entries.getValue("1.1").rate!!
        // The range is inside the stored stamp, so a reload prints the same range rather than working
        // one out again from rows that may have been edited since.
        assertEquals(stamp, reloaded)
        assertEquals(stamp.dateLabel(arabic = false), reloaded.dateLabel(arabic = false))
        assertEquals("2026-11-01", reloaded.pricedFrom)
        assertTrue(reloaded.mixedDates)
    }

    @Test
    fun aPriceRowFromAnotherRegionRefusesOnItsLineAndIsNotDropped() {
        val table = PriceTable(
            name = "t",
            basis = "نوفمبر 2026",
            currencies = mapOf(Country.SAUDI to "SAR"),
            rows = listOf(PriceRow(Country.SAUDI, 483, "توريد رمال", BoqUnit.M3, 12500.0, "2026-11-01"))
        )
        val theMap = map(line("1.1", 1, "b002"))
        val entries = BoqBuildUp.fromPriceTable(theMap, table, egypt, mapOf("1.1" to 483))
        val built = BoqBuildUp.build(egypt, theMap, entries)

        // The line is still there, with the gap named: nothing was filtered out of the sheet.
        assertEquals(1, built.rows.size)
        val row = built.rows.single()
        assertEquals(BuildUpGapKind.WRONG_REGION, row.gap!!.kind)
        assertNull(row.amount)
        assertEquals(0, built.totals.pricedCount)
        assertEquals(1, built.totals.unpricedCount)
    }

    @Test
    fun aRateCarriesValueCurrencyRegionAndDateTogether() {
        val built = BoqBuildUp.build(
            egypt,
            map(line("1.1", 1, "b002")),
            mapOf("1.1" to BuildUpEntry("1.1", quantity = 40.0, rate = rate(240.55)))
        )
        val row = built.rows.single()
        assertNull(row.gap)
        assertEquals(240.55, row.rate!!.value, 1e-9)
        assertEquals("EGP", row.rate!!.currency)
        assertEquals(Country.EGYPT, row.rate!!.region)
        assertEquals("2026-11-01", row.rate!!.date)
        assertEquals(240.55 * 40.0, row.amount!!, 1e-9)
    }

    @Test
    fun aRateWithNoDateIsRefusedRatherThanStampedWithToday() {
        val refused = RateStamp.of(240.55, "EGP", Country.EGYPT, null)
        assertTrue(refused is RateStampResult.Refused)
        assertEquals(RateProblem.NO_DATE, (refused as RateStampResult.Refused).problem)

        val noCurrency = RateStamp.of(240.55, "", Country.EGYPT, "2026-11-01")
        assertEquals(RateProblem.NO_CURRENCY, (noCurrency as RateStampResult.Refused).problem)

        val badDate = RateStamp.of(240.55, "EGP", Country.EGYPT, "31/11/2026")
        assertEquals(RateProblem.BAD_DATE, (badDate as RateStampResult.Refused).problem)
    }

    @Test
    fun aMissingRateIsANamedGapAndNeverAZero() {
        val built = BoqBuildUp.build(
            egypt,
            map(line("1.1", 1, "b002"), line("1.2", 2, "b011")),
            mapOf("1.1" to BuildUpEntry("1.1", quantity = 40.0, rate = rate(240.55)))
        )
        val unpriced = built.rows[1]
        assertEquals(BuildUpGapKind.NO_RATE, unpriced.gap!!.kind)
        assertNull(unpriced.amount)
        assertFalse(unpriced.priced)
        assertEquals(1, built.totals.unpricedCount)
        assertEquals(240.55 * 40.0, built.totals.combined!!, 1e-9)
        assertEquals(listOf("1.2"), built.totals.gaps.single().lineIds)
    }

    @Test
    fun aRateFromAnotherRegionDoesNotPriceTheProjectRow() {
        val entries = mapOf(
            "1.1" to BuildUpEntry("1.1", quantity = 10.0, rate = rate(240.55, "SAR", Country.SAUDI))
        )
        val egyptProject = BoqBuildUp.build(egypt, map(line("1.1", 1, "b002")), entries)
        val row = egyptProject.rows.single()
        assertEquals(BuildUpGapKind.WRONG_REGION, row.gap!!.kind)
        assertNull(row.amount)
        assertNull(egyptProject.totals.combined)

        // The same rate prices the same line once the project says it is priced in Saudi Arabia:
        // the region is one decision for the project, and it is the decision that was wrong.
        val saudi = ProjectRegion(Country.SAUDI, "SAR")
        val saudiProject = BoqBuildUp.build(saudi, map(line("1.1", 1, "b002")), entries)
        assertNull(saudiProject.rows.single().gap)
        assertEquals(2405.5, saudiProject.totals.combined!!, 1e-9)
        assertEquals("SAR", saudiProject.totals.currency)
    }

    @Test
    fun theProjectRegionNeverResolvesTheItemWhoseUnitContradictsItsDescription() {
        // b034 is priced per m3 in the workbook while its description and every component are per m2.
        val item = BoqCatalogue.byId.getValue("b034")
        assertEquals(DataIssue.UNIT_CONFLICT, item.dataIssue)
        val built = BoqBuildUp.build(
            egypt,
            map(line("9.1", 1, "b034", unit = item.unit)),
            mapOf("9.1" to BuildUpEntry("9.1", quantity = 25.0, rate = rate(900.0)))
        )
        val row = built.rows.single()
        assertEquals(BuildUpGapKind.SOURCE_UNIT_CONFLICT, row.gap!!.kind)
        assertNull(row.amount)
        assertEquals(1, built.totals.unpricedCount)
        assertNull(built.totals.combined)
    }

    @Test
    fun aLineWithNoUnitInTheSourceIsNotPricedByAnyRegionChoice() {
        val entries = mapOf("2.1" to BuildUpEntry("2.1", quantity = 5.0, rate = rate(300.0)))
        for (region in listOf(egypt, ProjectRegion(Country.SAUDI, "SAR"), ProjectRegion(Country.UAE, "AED"))) {
            val built = BoqBuildUp.build(region, map(line("2.1", 1, "b002", unitIsBlank = true)), entries)
            val row = built.rows.single()
            assertEquals(BuildUpGapKind.BLANK_UNIT, row.gap!!.kind)
            assertNull(row.amount)
        }
    }

    @Test
    fun twoCurrenciesGiveTwoSubtotalsAndNoCombinedTotal() {
        val built = BoqBuildUp.build(
            egypt,
            map(line("1.1", 1, "b002"), line("1.2", 2, "b011"), line("1.3", 3, "b004")),
            mapOf(
                "1.1" to BuildUpEntry("1.1", quantity = 10.0, rate = rate(100.0)),
                "1.2" to BuildUpEntry("1.2", quantity = 2.0, rate = rate(50.0)),
                "1.3" to BuildUpEntry("1.3", quantity = 3.0, rate = rate(70.0, "USD", Country.EGYPT))
            )
        )
        assertEquals(2, built.totals.subtotals.size)
        assertEquals(listOf("EGP", "USD"), built.totals.subtotals.map { it.currency })
        assertEquals(1100.0, built.totals.subtotals[0].amount, 1e-9)
        assertEquals(210.0, built.totals.subtotals[1].amount, 1e-9)
        assertNull(built.totals.combined)
        assertEquals(TotalBlock.MIXED_CURRENCY, built.totals.block)
        // The row priced in a currency that is not the project's is still priced, and says so.
        assertEquals(listOf(BuildUpWarning.CURRENCY_DIFFERS), built.rows[2].warnings)
    }

    @Test
    fun oneCurrencyGivesOneCombinedTotal() {
        val built = BoqBuildUp.build(
            egypt,
            map(line("1.1", 1, "b002"), line("1.2", 2, "b011")),
            mapOf(
                "1.1" to BuildUpEntry("1.1", quantity = 10.0, rate = rate(100.0)),
                "1.2" to BuildUpEntry("1.2", quantity = 2.0, rate = rate(50.0))
            )
        )
        assertEquals(1100.0, built.totals.combined!!, 1e-9)
        assertNull(built.totals.block)
        assertTrue(built.totals.complete)
    }

    @Test
    fun anUnmatchedLineIsShownAndNotPriced() {
        val built = BoqBuildUp.build(
            egypt,
            map(line("1.1", 1, null, description = "بند مش موجود في الكتالوج")),
            mapOf("1.1" to BuildUpEntry("1.1", quantity = 4.0, rate = rate(100.0)))
        )
        val row = built.rows.single()
        assertEquals(BuildUpGapKind.UNMATCHED, row.gap!!.kind)
        assertNull(row.amount)
        assertEquals("بند مش موجود في الكتالوج", row.line.description)
    }

    @Test
    fun aLineWhoseUnitIsNotItsItemsUnitIsNotPriced() {
        val built = BoqBuildUp.build(
            egypt,
            map(line("1.1", 1, "b005", unit = BoqUnit.M3)),
            mapOf("1.1" to BuildUpEntry("1.1", quantity = 4.0, rate = rate(100.0)))
        )
        val row = built.rows.single()
        assertEquals(BuildUpGapKind.ELEMENT_UNIT_CONFLICT, row.gap!!.kind)
        assertNull(row.amount)
    }

    @Test
    fun aRateMeasuredInAnotherUnitIsNotPriced() {
        val built = BoqBuildUp.build(
            egypt,
            map(line("1.1", 1, "b002", unit = BoqUnit.M3)),
            mapOf(
                "1.1" to BuildUpEntry(
                    "1.1",
                    quantity = 4.0,
                    rate = rate(100.0),
                    rateUnit = BoqUnit.M2
                )
            )
        )
        val row = built.rows.single()
        assertEquals(BuildUpGapKind.UNIT_MISMATCH, row.gap!!.kind)
        assertNull(row.amount)
    }

    @Test
    fun aPricedLineWithNoQuantityIsOutstandingAndNotInTheTotal() {
        val built = BoqBuildUp.build(
            egypt,
            map(line("1.1", 1, "b002")),
            mapOf("1.1" to BuildUpEntry("1.1", rate = rate(100.0)))
        )
        val row = built.rows.single()
        assertNull(row.gap)
        assertTrue(row.pricedNotMeasured)
        assertNull(row.amount)
        assertEquals(1, built.totals.pricedNotMeasuredCount)
        assertEquals(0, built.totals.pricedCount)
        assertNull(built.totals.combined)
        assertFalse(built.totals.complete)
    }

    @Test
    fun aZeroQuantityIsNotAMeasurement() {
        val built = BoqBuildUp.build(
            egypt,
            map(line("1.1", 1, "b002")),
            mapOf("1.1" to BuildUpEntry("1.1", quantity = 0.0, rate = rate(100.0)))
        )
        val row = built.rows.single()
        assertNull(row.quantity)
        assertNull(row.amount)
    }

    @Test
    fun aManualRateTakesTheProjectsRegionAndCurrencyAndAsksForTheDate() {
        val refused = BoqBuildUp.withManualRate(emptyMap(), "1.1", 250.0, null, egypt)
        assertEquals(RateProblem.NO_DATE, (refused as ManualRateResult.Refused).problem)

        val accepted = BoqBuildUp.withManualRate(emptyMap(), "1.1", 250.0, "2026-11-15", egypt)
        val entry = (accepted as ManualRateResult.Accepted).entries.getValue("1.1")
        assertEquals(250.0, entry.rate!!.value, 1e-9)
        assertEquals(Country.EGYPT, entry.rate!!.region)
        assertEquals("EGP", entry.rate!!.currency)
        assertEquals(RateOrigin.MANUAL, entry.rate!!.origin)
        assertNull(entry.rateUnit)
    }

    @Test
    fun removingARateKeepsTheQuantity() {
        val entries = BoqBuildUp.withQuantity(emptyMap(), "1.1", 12.0)
        val withRate = (BoqBuildUp.withManualRate(entries, "1.1", 100.0, "2026-11-15", egypt) as ManualRateResult.Accepted).entries
        val cleared = BoqBuildUp.withoutRate(withRate, "1.1")
        assertEquals(12.0, cleared.getValue("1.1").quantity!!, 1e-9)
        assertNull(cleared.getValue("1.1").rate)
    }

    @Test
    fun theGapListNamesEveryLineItCounts() {
        val built = BoqBuildUp.build(
            egypt,
            map(
                line("1.1", 1, "b002"),
                line("1.2", 2, "b011"),
                line("1.3", 3, "b004"),
                line("1.4", 4, null)
            ),
            mapOf("1.1" to BuildUpEntry("1.1", quantity = 1.0, rate = rate(10.0)))
        )
        val gaps = built.totals.gaps.associateBy { it.kind }
        assertEquals(listOf("1.2", "1.3"), gaps.getValue(BuildUpGapKind.NO_RATE).lineIds)
        assertEquals(listOf("1.4"), gaps.getValue(BuildUpGapKind.UNMATCHED).lineIds)
        assertEquals(3, built.totals.unpricedCount)
    }

    @Test
    fun aSheetCarriesItsOwnTotalsBesideTheProjects() {
        val map = WorkbookMap(
            MapSource.IMPORTED,
            listOf(
                WorkbookSheet("1", 1, "خرسانات", "Concrete", listOf(line("1.1", 1, "b002"))),
                WorkbookSheet("2", 2, "محارة", "Plaster", listOf(line("2.1", 1, "b033", unit = BoqUnit.M2)))
            )
        )
        val built = BoqBuildUp.build(
            egypt,
            map,
            mapOf(
                "1.1" to BuildUpEntry("1.1", quantity = 2.0, rate = rate(100.0)),
                "2.1" to BuildUpEntry("2.1", quantity = 3.0, rate = rate(50.0))
            )
        )
        assertEquals(2, built.sheets.size)
        assertEquals(200.0, built.sheets[0].totals.combined!!, 1e-9)
        assertEquals(150.0, built.sheets[1].totals.combined!!, 1e-9)
        assertEquals(350.0, built.totals.combined!!, 1e-9)
        assertNotNull(built.sheet("2"))
    }
}
