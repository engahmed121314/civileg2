package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.calculations.ecp.ECPFlatSlab
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.*
import org.junit.Test

/**
 * ECP 203-2025 Figure 7-4-b lengths. Hand calculation, default input 6000 x 7500, column 400 x 400:
 * X direction Ln = 6000 - 400 = 5600; d = 0.30 Ln = 1680, b = 0.20 Ln = 1120, c = 0.22 Ln = 1232.
 * column strip top: 400 + 2 x 1680 = 3760 (50%) and 400 + 2 x 1120 = 2640 (50%); middle strip top: 400 + 2 x 1232 = 2864.
 * bottom: 6000 + 2 x 75 = 6150. Y direction Ln = 7500 - 400 = 7100: 0.30 Ln = 2130 -> 4660; 0.20 Ln = 1420 -> 3240; 0.22 Ln = 1562 -> 3524; bottom 7650.
 */
class BbsGeneratorFlatSlabTest {
    private val input = FlatSlabInput()
    private val res = ECPFlatSlab().design(input)

    private fun rows(drop: Boolean = false) =
        BbsGenerator.generateFlatSlabBbs("FS1", res, 6000.0, 7500.0, 25.0, 400.0, 400.0, drop)

    @Test
    fun topBarLengths_followFigure74b() {
        val e = rows()
        for (len in listOf(3760.0, 2640.0, 2864.0, 4660.0, 3240.0, 3524.0)) {
            assertTrue("length $len", e.any { Math.abs(it.lengthA - len) < 0.5 })
        }
    }

    @Test
    fun bottomBars_areAllStraight_fullCount_panelPlus75EachEnd() {
        val e = rows()
        val r = res.columnStripBotRebar
        val full = (((res.columnStripWidthX - 50.0) / r.spacing.toDouble()).toInt() + 1)
        val row = e.first { it.diameter == r.diameter && Math.abs(it.lengthA - 6150.0) < 0.5 && it.count == full }
        assertEquals(full, row.count)
        assertTrue(e.any { Math.abs(it.lengthA - 7650.0) < 0.5 })
    }

    @Test
    fun columnStripTop_splitsHalfAtD_halfAtB_andCountsAddUp() {
        val r = res.columnStripTopRebar
        val full = (((res.columnStripWidthX - 50.0) / r.spacing.toDouble()).toInt() + 1)
        val d = rows().first { Math.abs(it.lengthA - 3760.0) < 0.5 }
        assertEquals(Math.ceil(full * 0.5).toInt(), d.count)
        val bCount = rows().filter { Math.abs(it.lengthA - 2640.0) < 0.5 }.sumOf { it.count }
        assertEquals(full - d.count, bCount)
    }

    @Test
    fun drop_usesSameFigureLengths_noRowsWithheld() {
        assertEquals(rows(false).map { it.lengthA }, rows(true).map { it.lengthA })
    }

    @Test
    fun weight_isCountTimesLengthTimesDiaSquaredOver162() {
        rows().forEach {
            assertEquals(it.count * it.lengthA / 1000.0 * it.diameter * it.diameter / 162.0, it.totalWeightKg, 1e-9)
            assertEquals(it.lengthA, it.totalLengthPerBar, 1e-9)
        }
    }

    @Test
    fun sbcAci_noScheduleIssued_becauseLengthsAreEcpFigure() {
        assertTrue(BbsGenerator.generateFlatSlabBbs("FS1", res, 6000.0, 7500.0, 25.0, 400.0, 400.0, false, sourceSupported = false).isEmpty())
        assertTrue(BbsGenerator.flatSlabBbsWithheld(false, true, false).single().contains("not implemented"))
    }

    @Test
    fun unknownColumn_issuesNoRows() {
        assertTrue(BbsGenerator.generateFlatSlabBbs("FS1", res, 6000.0, 7500.0, 25.0).isEmpty())
    }

    /** Input change: span 7000 (Ln = 6600): bottom 7000 + 150 = 7150; column strip top d: 400 + 2 x 0.30 x 6600 = 4360. Column 500: Ln = 5500, d: 500 + 2 x 1650 = 3800. */
    @Test
    fun inputChange_spanAndColumn_changeTheLengths() {
        val r2 = ECPFlatSlab().design(FlatSlabInput(lx = 7000.0))
        val e2 = BbsGenerator.generateFlatSlabBbs("FS1", r2, 7000.0, 7500.0, 25.0, 400.0, 400.0)
        assertTrue(e2.any { Math.abs(it.lengthA - 7150.0) < 0.5 })
        assertTrue(e2.any { Math.abs(it.lengthA - 4360.0) < 0.5 })
        assertTrue(e2.none { Math.abs(it.lengthA - 6150.0) < 0.5 })
        val r3 = ECPFlatSlab().design(FlatSlabInput(columnWidth = 500.0))
        val e3 = BbsGenerator.generateFlatSlabBbs("FS1", r3, 6000.0, 7500.0, 25.0, 500.0, 400.0)
        assertTrue(e3.any { Math.abs(it.lengthA - 3800.0) < 0.5 })
        assertTrue(e3.none { Math.abs(it.lengthA - 3760.0) < 0.5 })
    }

    @Test
    fun exclusions_stateBentBarOptionNotIssued() {
        assertTrue(BbsGenerator.flatSlabBbsWithheld(false, true).any { it.contains("Bent-up") })
    }

    /**
     * Span 13000 (Ln = 12600): the bottom bar is 13000 + 150 = 13150 mm, longer than the 12 m stock bar.
     * Hand calc (see SlabBarDetailingTest): lb = 583.32 mm and the splice takes 1.3 lb = 758.32 mm, so the
     * bar is two pieces of (13150 + 758.32) / 2 = 6954.16 mm and the mark weighs count x 13908.32 mm.
     */
    @Test
    fun bottomBarOverStock_isCutInTwoWithLap() {
        val ctx = FlatSlabDetailing.codeContext(DesignCode.ECP, 30.0, 400.0, 250.0)!!
        val longRes = ECPFlatSlab().design(FlatSlabInput(lx = 13000.0))
        val layout = FlatSlabDetailing.layout(longRes, 13000.0, 7500.0, 25.0, 400.0, 400.0, ctx)
        val marks = layout.bars.filter { !it.top && Math.abs(it.lengthMm - 13150.0) < 0.5 }.map { it.mark }
        assertTrue(marks.isNotEmpty())
        val rows = BbsGenerator.generateFlatSlabBbs(
            "FS1", longRes, 13000.0, 7500.0, 25.0, 400.0, 400.0, lapContext = ctx
        )
        marks.forEach { m ->
            val markRows = rows.filter { it.barMark == m }
            assertEquals(2, markRows.size)
            // The lap is 1.3 lb of THIS bar's diameter (ECP 203-2025 4-2-5-4-4-1). lb is linear in the
            // diameter (Eq. 4-66), and lb(phi 12) = 583.32 mm at fcu 30 / fy 400, so lb(d) = 48.61 d and
            // the 13 m span's bottom bar (phi 20) laps 1.3 x 972.20 = 1263.86 mm: 13150 + 1263.86 = 14413.86.
            // The earlier 758.32 was the phi 12 lap and understated a phi 20 bar by 505.54 mm.
            val dia = layout.bars.first { it.mark == m }.rebar.diameter.toDouble()
            val expectedLap = 1.3 * 583.32 / 12.0 * dia
            assertEquals(13150.0 + expectedLap, markRows.sumOf { it.lengthA }, 0.2)
            assertEquals(markRows[0].count, markRows[1].count)
        }
        assertTrue("no row may exceed one stock bar", rows.all { it.lengthA <= 12000.0 })
        val kg = FlatSlabDetailing.scheduleSteelKg(longRes, 13000.0, 7500.0, 25.0, 400.0, 400.0, ctx)!!
        assertEquals(rows.sumOf { it.totalWeightKg }, kg, 1e-6)
    }

    @Test
    fun withoutLapContext_noSpliceIssued_andTheWithheldListSaysSo() {
        assertTrue(rows().all { it.lengthA <= 12000.0 })
        assertTrue(BbsGenerator.flatSlabBbsWithheld(false, true).any { it.contains("12 m") })
        assertTrue(BbsGenerator.flatSlabBbsWithheld(false, true, lapsApplied = true).any { it.contains("1.3 lb") })
    }

    @Test
    fun flatSlabWithheld_saysNoFieldCranks() {
        assertTrue(BbsGenerator.flatSlabBbsWithheld(false, true).any { it.contains("No field cranks") })
    }
}

class FlatSlabBoqGateTest {
    @Test
    fun steelRow_withSchedule_isTheScheduleTotal_notTheEngineUpperBound() {
        val res = ECPFlatSlab().design(FlatSlabInput())
        val kg = FlatSlabDetailing.scheduleSteelKg(res, 6000.0, 7500.0, 25.0, 400.0, 400.0)!!
        val sum = BbsGenerator.generateFlatSlabBbs("FS1", res, 6000.0, 7500.0, 25.0, 400.0, 400.0).sumOf { it.totalWeightKg }
        assertEquals(sum, kg, 1e-9)
        val steel = BoqEstimator.flatSlabRows(res, 6.0, 7.5, "FS1", kg).first { it.description.contains("Reinforcement steel") }
        assertEquals(kg, steel.quantity, 1e-9)
        assertFalse(steel.description.contains("NOT AVAILABLE"))
    }

    @Test
    fun scheduleSteel_isNullWithoutColumnSize() {
        val res = ECPFlatSlab().design(FlatSlabInput())
        assertNull(FlatSlabDetailing.scheduleSteelKg(res, 6000.0, 7500.0, 25.0, 0.0, 0.0))
    }

    @Test
    fun steelRow_isUnavailable_notTheEngineUpperBound() {
        val res = ECPFlatSlab().design(FlatSlabInput())
        val rows = BoqEstimator.flatSlabRows(res, 6.0, 7.5, "FS1")
        val steel = rows.first { it.description.contains("Reinforcement steel") }
        assertEquals(0.0, steel.quantity, 0.0)
        assertTrue(steel.description.contains("NOT AVAILABLE"))
        assertTrue(res.steelWeightPerPanel > 0.0)
    }

    @Test
    fun bbsRows_areStraightLengths_noHooks() {
        val res = ECPFlatSlab().design(FlatSlabInput())
        val e = BbsGenerator.generateFlatSlabBbs("FS1", res, 6000.0, 7500.0, 25.0, 400.0, 400.0, false)
        assertTrue(e.all { Math.abs(it.totalLengthPerBar - it.lengthA) < 1e-6 })
        assertTrue(BbsGenerator.flatSlabBbsWithheld(false, true).any { it.contains("hook") })
    }

    private fun r(price: Double) = ComprehensiveCostManager.UserRate(price, "2026-12-03")

    private val fullPrices = ComprehensiveCostManager.MaterialPrices(
        steelPricePerTon = r(30000.0), concretePricePerM3 = r(1300.0), sandPricePerM3 = r(280.0),
        gravelPricePerM3 = r(380.0), cementPricePerBag = r(120.0), laborCostPerM3 = r(350.0),
        formworkPricePerM2 = r(300.0), excavationPerM3 = r(100.0), waterproofingPerM2 = r(150.0),
        projectLaborPerM2 = r(500.0)
    )

    @Test
    fun flatSlabBoq_isMarkedIncomplete_andSteelIsNotAFreeItem() {
        val rep = ComprehensiveCostManager.calculateFlatSlabBOQ(10.0, 900.0, fullPrices, "FS1")
        assertFalse(rep.isCostComplete)
        assertEquals(0.0, rep.steelKg, 0.0)
        assertTrue(rep.items.none { it.name.contains("Steel", ignoreCase = true) })
        assertTrue(rep.missingCostItems.single().contains("Reinforcement steel"))
    }

    @Test
    fun projectBoq_partialSubtotal_keepsOtherElementsAndPropagates() {
        val prices = fullPrices
        val withFs = ComprehensiveCostManager.calculateProjectBOQ(listOf(
            ComprehensiveCostManager.ElementBOQInput("B1", "BEAM", 2.0, 200.0),
            ComprehensiveCostManager.ElementBOQInput("FS1", "FLAT_SLAB", 10.0, 900.0)), prices)
        val beamOnly = ComprehensiveCostManager.calculateProjectBOQ(listOf(
            ComprehensiveCostManager.ElementBOQInput("B1", "BEAM", 2.0, 200.0)), prices)
        assertFalse(withFs.isCostComplete)
        assertTrue(beamOnly.isCostComplete)
        // the beam's steel is still priced and counted
        assertEquals(200.0, withFs.steelKg, 1e-9)
        val cmp = ComprehensiveCostManager.compareCosts(beamOnly, withFs)
        assertFalse(cmp.isComparable)
        val full = ComprehensiveCostManager.calculateComprehensiveProjectCost(withFs, emptyList())
        assertFalse(full.isCostComplete)
        val converted = ComprehensiveCostManager.convertReport(withFs, com.civileg.app.pricing.Currency.USD, 0.02)
        assertFalse(converted.isCostComplete)
    }

    @Test
    fun priceSensitivity_isGatedWhenCostIncomplete() {
        val partial = ComprehensiveCostManager.calculateFlatSlabBOQ(10.0, 900.0, fullPrices, "FS1")
        assertTrue(ComprehensiveCostManager.analyzePriceSensitivity(partial, steelPriceChangePercent = 10.0, concretePriceChangePercent = 10.0).isEmpty())
        val complete = ComprehensiveCostManager.calculateBeamBOQ(2.0, 200.0, fullPrices, "B1")
        assertTrue(ComprehensiveCostManager.analyzePriceSensitivity(complete, concretePriceChangePercent = 10.0).isNotEmpty())
    }

    @Test
    fun emptyPrices_makeEveryReportANotPricedPartial() {
        val prices = ComprehensiveCostManager.MaterialPrices()
        val rep = ComprehensiveCostManager.calculateBeamBOQ(2.0, 200.0, prices, "B1")
        assertFalse(rep.isCostComplete)
        assertTrue(rep.items.none { it.priced })
        assertEquals(0.0, rep.totalCost, 0.0)
    }
}
