package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.calculations.ecp.ECPFlatSlab
import com.civileg.app.domain.calculations.utils.BoqEstimator
import org.junit.Assert.*
import org.junit.Test

/** the design reference Flat Slabs (no drop): top 0.30 Ln (column strip) / 0.22 Ln (field strip) each side of the column face. */
class BbsGeneratorFlatSlabTest {
    private val input = FlatSlabInput()   // 6 x 7.5 m, 400 x 400 column
    private val res = ECPFlatSlab().design(input)

    @Test
    fun noDrop_topBarLengthsFollowBookExtensions() {
        val e = BbsGenerator.generateFlatSlabBbs("FS1", res, 6000.0, 7500.0, 25.0, 400.0, 400.0, false)
        val colTopX = 400.0 + 2 * 0.30 * (6000.0 - 400.0)   // 400 + 3360 = 3760
        val midTopX = 400.0 + 2 * 0.22 * (6000.0 - 400.0)   // 400 + 2464 = 2864
        assertTrue(e.any { Math.abs(it.lengthA - colTopX) < 0.5 })
        assertTrue(e.any { Math.abs(it.lengthA - midTopX) < 0.5 })
    }

    @Test
    fun bottomContinuousHalf_isHalfTheBarCount() {
        val e = BbsGenerator.generateFlatSlabBbs("FS1", res, 6000.0, 7500.0, 25.0, 400.0, 400.0, false)
        val dia = res.columnStripBotRebar.diameter
        val spacing = res.columnStripBotRebar.spacing.toDouble()
        val full = (((res.columnStripWidthX - 50.0) / spacing).toInt() + 1)
        val half = Math.ceil(full * 0.5).toInt()
        val bottomX = e.first { it.diameter == dia && Math.abs(it.lengthA - 5950.0) < 0.5 }
        assertEquals(half, bottomX.count)
    }

    @Test
    fun withDrop_columnStripRowsWithheld_andStatusListsThem() {
        val e = BbsGenerator.generateFlatSlabBbs("FS1", res, 6000.0, 7500.0, 25.0, 400.0, 400.0, true)
        val colTopX = 400.0 + 2 * 0.30 * (6000.0 - 400.0)
        assertTrue(e.none { Math.abs(it.lengthA - colTopX) < 0.5 })
        val noDrop = BbsGenerator.generateFlatSlabBbs("FS1", res, 6000.0, 7500.0, 25.0, 400.0, 400.0, false)
        assertTrue(e.size < noDrop.size)
        val w = BbsGenerator.flatSlabBbsWithheld(true, true)
        assertTrue(w.any { it.contains("U-bars") })
        assertTrue(w.any { it.contains("Bent-up") })
    }

    @Test
    fun sbcAci_noScheduleIssued_becauseLengthsAreEcpDetailing() {
        assertTrue(BbsGenerator.generateFlatSlabBbs("FS1", res, 6000.0, 7500.0, 25.0, 400.0, 400.0, false, sourceSupported = false).isEmpty())
        assertTrue(BbsGenerator.flatSlabBbsWithheld(false, true, false).single().contains("not implemented"))
        // steel stays unissued in the BOQ for every code
        assertTrue(BoqEstimator.flatSlabRows(res, 6.0, 7.5, "FS1").any { it.description.contains("NOT AVAILABLE") })
    }

    @Test
    fun unknownColumn_withholdsAllTopRows() {
        val e = BbsGenerator.generateFlatSlabBbs("FS1", res, 6000.0, 7500.0, 25.0)
        val noDrop = BbsGenerator.generateFlatSlabBbs("FS1", res, 6000.0, 7500.0, 25.0, 400.0, 400.0, false)
        assertEquals(4, e.size)
        assertTrue(noDrop.size > e.size)
    }
}

class FlatSlabBoqGateTest {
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

    @Test
    fun flatSlabBoq_isMarkedIncomplete_andSteelIsNotAFreeItem() {
        val rep = ComprehensiveCostManager.calculateFlatSlabBOQ(10.0, 900.0, ComprehensiveCostManager.MaterialPrices(), "FS1")
        assertFalse(rep.isCostComplete)
        assertEquals(0.0, rep.steelKg, 0.0)
        assertTrue(rep.items.none { it.name.contains("Steel", ignoreCase = true) })
        assertTrue(rep.missingCostItems.single().contains("Reinforcement steel"))
    }

    @Test
    fun projectBoq_partialSubtotal_keepsOtherElementsAndPropagates() {
        val prices = ComprehensiveCostManager.MaterialPrices()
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
        val prices = ComprehensiveCostManager.MaterialPrices()
        val partial = ComprehensiveCostManager.calculateFlatSlabBOQ(10.0, 900.0, prices, "FS1")
        assertTrue(ComprehensiveCostManager.analyzePriceSensitivity(partial, steelPriceChangePercent = 10.0, concretePriceChangePercent = 10.0).isEmpty())
        val complete = ComprehensiveCostManager.calculateBeamBOQ(2.0, 200.0, prices, "B1")
        assertTrue(ComprehensiveCostManager.analyzePriceSensitivity(complete, concretePriceChangePercent = 10.0).isNotEmpty())
    }
}
